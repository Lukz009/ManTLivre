package mantlivre.feature.documents

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.core.net.toUri
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.manga.interactor.UpdateManga
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mantlivre.data.DocumentFile
import mantlivre.data.DocumentFileRepository
import mantlivre.data.DocumentFingerprint
import mihon.core.metro.AppCoroutineScope
import mihon.domain.source.interactor.UpdateMangaFromRemote
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.category.interactor.CreateCategoryWithName
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.interactor.SetMangaCategories
import tachiyomi.domain.manga.interactor.GetMangaByUrlAndSourceId
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.source.local.io.Format
import java.nio.ByteBuffer
import kotlin.time.Clock

/**
 * Finds the files in the document folders and adds new ones to the library. A file the user removed from the
 * library stays out, and one that disappeared is marked missing rather than removed (TD-006).
 */
@Inject
@SingleIn(AppScope::class)
class DocumentScanner(
    private val context: Context,
    @AppCoroutineScope private val scope: CoroutineScope,
    private val documentFolders: DocumentFolders,
    private val documentFileRepository: DocumentFileRepository,
    private val getMangaByUrlAndSourceId: GetMangaByUrlAndSourceId,
    private val networkToLocalManga: NetworkToLocalManga,
    private val updateMangaFromRemote: UpdateMangaFromRemote,
    private val updateManga: UpdateManga,
    private val getCategories: GetCategories,
    private val createCategoryWithName: CreateCategoryWithName,
    private val setMangaCategories: SetMangaCategories,
) {

    private val mutex = Mutex()

    private var scannedThisLaunch = false

    val isScanning: StateFlow<Boolean>
        field = MutableStateFlow(false)

    /** Scans once per app launch, so files added while the app was closed show up. */
    fun scanOnLaunch() {
        if (scannedThisLaunch) return
        scannedThisLaunch = true
        scanInBackground()
    }

    fun scanInBackground() {
        scope.launch { scan() }
    }

    suspend fun scan() = mutex.withLock {
        val folders = documentFolders.get()
        if (folders.isEmpty()) return@withLock

        isScanning.value = true
        try {
            withContext(Dispatchers.IO) {
                val scanStart = Clock.System.now().toEpochMilliseconds()
                folders.forEach { folder ->
                    val root = UniFile.fromUri(context, folder.toUri())
                    if (root == null || !root.exists()) {
                        logcat(LogPriority.WARN) { "Document folder $folder can't be read" }
                        return@forEach
                    }
                    walk(root) { file -> scanFile(file, scanStart) }
                }
                documentFileRepository.markMissingNotSeenSince(scanStart)
            }
        } finally {
            isScanning.value = false
        }
    }

    private suspend fun walk(directory: UniFile, onFile: suspend (UniFile) -> Unit) {
        directory.listFiles().orEmpty().forEach { child ->
            currentCoroutineContext().ensureActive()
            val name = child.name ?: return@forEach
            when {
                name.startsWith('.') -> Unit
                child.isDirectory -> walk(child, onFile)
                Format.isSupportedFileName(name) -> onFile(child)
            }
        }
    }

    private suspend fun scanFile(file: UniFile, scanStart: Long) {
        try {
            val uri = file.uri.toString()
            val size = file.length()
            val lastModified = file.lastModified()
            val fingerprint = documentFileRepository.getUnchanged(uri, size, lastModified)?.fingerprint
                ?: fingerprintOf(file, size)
            val documentFile = DocumentFile(fingerprint, uri, file.name.orEmpty(), size, lastModified)
            documentFileRepository.recordSeen(documentFile, scanStart)
            addIfNew(documentFile)
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Error scanning ${file.uri}" }
        }
    }

    private fun fingerprintOf(file: UniFile, size: Long): String {
        val descriptor = context.contentResolver.openFileDescriptor(file.uri, "r") ?: error("Can't open ${file.uri}")
        return ParcelFileDescriptor.AutoCloseInputStream(descriptor).channel.use { channel ->
            DocumentFingerprint.of(size) { offset, length ->
                val buffer = ByteBuffer.allocate(length)
                channel.position(offset)
                var endReached = false
                while (buffer.hasRemaining() && !endReached) {
                    endReached = channel.read(buffer) < 0
                }
                buffer.array()
            }
        }
    }

    /** A work already in the database was either added before or removed by the user; both are left alone. */
    private suspend fun addIfNew(file: DocumentFile) {
        if (getMangaByUrlAndSourceId.await(file.fingerprint, DocumentSource.ID) != null) return

        val manga = networkToLocalManga(
            Manga.create().copy(
                source = DocumentSource.ID,
                url = file.fingerprint,
                title = file.name.substringBeforeLast('.'),
            ),
        )
        val _ = updateMangaFromRemote(manga, updateDetails = true, updateChapters = true, manualFetch = true)
        val _ = updateManga.awaitUpdateFavorite(manga.id, true)
        documentsCategoryId()?.let { setMangaCategories.await(manga.id, listOf(it)) }
    }

    private suspend fun documentsCategoryId(): Long? {
        val stored = documentFolders.categoryId.get()
        val categories = getCategories.await()
        if (stored != DocumentFolders.NO_CATEGORY) {
            // Deleted by the user: new documents then go to the default category
            return categories.find { it.id == stored }?.id
        }

        val name = context.stringResource(MR.strings.documents)
        val category = categories.find { it.name == name } ?: run {
            val _ = createCategoryWithName.await(name)
            getCategories.await().find { it.name == name }
        }
        category?.let { documentFolders.categoryId.set(it.id) }
        return category?.id
    }
}
