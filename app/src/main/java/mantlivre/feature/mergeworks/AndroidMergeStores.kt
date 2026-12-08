package mantlivre.feature.mergeworks

import android.content.Context
import android.provider.DocumentsContract
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.util.storage.DiskUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import mantlivre.data.AnnotatedDocument
import mantlivre.data.AnnotationRepository
import mantlivre.data.DocumentFingerprint
import mantlivre.data.PageNoteKey
import mantlivre.data.PageNotePlace
import mantlivre.data.ReadingStatus
import mantlivre.data.WorkKey
import mantlivre.data.WorkMergeRepository
import mantlivre.data.WorkState
import mantlivre.data.WorkStateRepository
import mihon.domain.source.interactor.UpdateMangaFromRemote
import tachiyomi.data.manga.LibraryMergeDatabase
import tachiyomi.data.manga.LibraryMergeWriter
import tachiyomi.data.manga.StoredChapter
import tachiyomi.data.manga.StoredHistory
import tachiyomi.data.manga.StoredWork
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.io.Archive
import java.io.File
import java.io.InputStream
import kotlin.time.Clock

/** The engine wired to the device's storage and databases. */
@Inject
@SingleIn(AppScope::class)
class MergeWorks(
    files: AndroidLocalWorkFiles,
    library: AndroidLibraryMergeStore,
    fork: AndroidForkMergeStore,
    journal: AndroidMergeJournal,
) {
    val engine = MergeLocalWorks(
        files = files,
        library = library,
        fork = fork,
        journal = journal,
        localSourceId = LocalSource.ID,
        folderNameOf = DiskUtil::buildValidFilename,
        now = { Clock.System.now().toEpochMilliseconds() },
    )

    private val undoable = MutableStateFlow<String?>(null)

    /** The title of the join "Undo last join" would undo, or null when there is none. */
    val undoableTitle: StateFlow<String?> = undoable.asStateFlow()

    suspend fun merge(request: MergeRequest): MergeResult = engine.merge(request).also { refreshUndoable() }

    suspend fun undoLast(): UndoResult = engine.undoLast().also { refreshUndoable() }

    suspend fun recover() {
        engine.recover()
        refreshUndoable()
    }

    suspend fun refreshUndoable() {
        undoable.value = engine.undoableTitle()
    }
}

@Inject
class AndroidLocalWorkFiles(
    private val context: Context,
    private val storageManager: StorageManager,
) : LocalWorkFiles {

    private fun root(): UniFile =
        storageManager.getLocalSourceDirectory() ?: error("The local source folder is missing")

    private fun find(path: LocalPath): UniFile? {
        return path.fold(root() as UniFile?) { folder, name -> folder?.findFile(name) }
    }

    private fun folderAt(path: LocalPath): UniFile {
        return path.fold(root()) { folder, name ->
            folder.findFile(name)?.takeIf { it.isDirectory }
                ?: folder.createDirectory(name)
                ?: error("Could not create $name")
        }
    }

    override suspend fun listChapters(folder: String): List<MergeFile>? = withContext(Dispatchers.IO) {
        val directory = find(listOf(folder))?.takeIf { it.isDirectory } ?: return@withContext null
        // The same files the local source lists as chapters
        directory.listFiles().orEmpty()
            .filterNot { it.name.orEmpty().startsWith('.') }
            .filter {
                it.isDirectory ||
                    Archive.isSupported(it) ||
                    it.name.orEmpty().endsWith(".epub", ignoreCase = true) ||
                    it.name.orEmpty().endsWith(".pdf", ignoreCase = true)
            }
            .mapNotNull { file ->
                val name = file.name ?: return@mapNotNull null
                MergeFile(name, if (file.isDirectory) 0 else file.length(), chapterId = null)
            }
    }

    override suspend fun coverName(folder: String): String? = withContext(Dispatchers.IO) {
        find(listOf(folder))?.listFiles().orEmpty()
            .firstOrNull { it.isFile && it.name.orEmpty().substringBeforeLast('.').equals("cover", ignoreCase = true) }
            ?.name
    }

    override suspend fun exists(path: LocalPath): Boolean = withContext(Dispatchers.IO) { find(path) != null }

    override suspend fun sameContent(a: LocalPath, b: LocalPath): Boolean = withContext(Dispatchers.IO) {
        val first = find(a)?.takeIf { it.isFile } ?: return@withContext false
        val second = find(b)?.takeIf { it.isFile } ?: return@withContext false
        first.length() == second.length() && fingerprintOf(first) == fingerprintOf(second)
    }

    private fun fingerprintOf(file: UniFile): String {
        return DocumentFingerprint.of(file.length()) { offset, length ->
            file.openInputStream().use { input ->
                input.skipFully(offset)
                input.readNBytesCompat(length)
            }
        }
    }

    override suspend fun move(from: LocalPath, to: LocalPath): Boolean = withContext(Dispatchers.IO) {
        val source = find(from) ?: error("${from.joinToString("/")} is missing")
        val parent = folderAt(to.dropLast(1))
        val name = to.last()
        check(parent.findFile(name) == null) { "${to.joinToString("/")} already exists" }
        val sourceParent = source.parentFile

        if (sourceParent?.uri == parent.uri && source.renameTo(name)) return@withContext false
        val sourcePath = source.filePath
        val parentPath = parent.filePath
        if (sourcePath != null && parentPath != null && File(sourcePath).renameTo(File(parentPath, name))) {
            return@withContext false
        }
        if (sourceParent != null && moveDocument(source, sourceParent, parent, name)) return@withContext false

        // Storage that can't move: copy, check, then remove the original
        check(source.isFile) { "This storage can't move the folder ${from.joinToString("/")}" }
        val copy = parent.createFile(name) ?: error("Could not create ${to.joinToString("/")}")
        try {
            source.openInputStream().use { input -> copy.openOutputStream().use { input.copyTo(it) } }
            check(copy.length() == source.length()) { "The copy of ${from.joinToString("/")} is incomplete" }
        } catch (e: Exception) {
            val _ = copy.delete()
            throw e
        }
        check(source.delete()) { "Could not remove ${from.joinToString("/")} after copying it" }
        true
    }

    private fun moveDocument(source: UniFile, sourceParent: UniFile, parent: UniFile, name: String): Boolean {
        if (!DocumentsContract.isDocumentUri(context, source.uri)) return false
        val resolver = context.contentResolver
        val moved = try {
            DocumentsContract.moveDocument(resolver, source.uri, sourceParent.uri, parent.uri)
        } catch (_: Exception) {
            null
        } ?: return false
        if (source.name == name) return true
        val renamed = try {
            DocumentsContract.renameDocument(resolver, moved, name)
        } catch (_: Exception) {
            null
        }
        if (renamed == null) {
            // Put it back where the journal expects it, then let the caller fail
            val _ = DocumentsContract.moveDocument(resolver, moved, parent.uri, sourceParent.uri)
            error("Could not rename the moved file to $name")
        }
        return true
    }
}

private fun InputStream.skipFully(count: Long) {
    var left = count
    while (left > 0) {
        val skipped = skip(left)
        if (skipped <= 0) {
            if (read() == -1) return
            left--
        } else {
            left -= skipped
        }
    }
}

private fun InputStream.readNBytesCompat(length: Int): ByteArray {
    val buffer = ByteArray(length)
    var offset = 0
    while (offset < length) {
        val read = read(buffer, offset, length - offset)
        if (read == -1) break
        offset += read
    }
    return if (offset == length) buffer else buffer.copyOf(offset)
}

@Inject
class AndroidLibraryMergeStore(
    private val database: LibraryMergeDatabase,
    private val networkToLocalManga: NetworkToLocalManga,
    private val getManga: GetManga,
    private val updateMangaFromRemote: UpdateMangaFromRemote,
) : LibraryMergeStore {

    override suspend fun getWork(mangaId: Long): StoredWork? = database.getWork(mangaId)

    override suspend fun getChapter(chapterId: Long): StoredChapter? = database.getChapter(chapterId)

    override suspend fun getHistory(chapterId: Long): StoredHistory? = database.getHistory(chapterId)

    override suspend fun findWorkId(sourceId: Long, url: String): Long? = database.findWorkId(sourceId, url)

    override suspend fun recreateWork(sourceId: Long, url: String, title: String): Long {
        return networkToLocalManga(Manga.create().copy(source = sourceId, url = url, title = title)).id
    }

    override suspend fun transaction(block: suspend LibraryMergeWriter.() -> Unit) {
        database.transaction(block)
    }

    override suspend fun refreshChapters(mangaId: Long) {
        val manga = getManga.await(mangaId) ?: return
        val _ = updateMangaFromRemote(manga, updateDetails = true, updateChapters = true, manualFetch = true)
            .getOrThrow()
    }
}

@Inject
class AndroidForkMergeStore(
    private val workStateRepository: WorkStateRepository,
    private val workMergeRepository: WorkMergeRepository,
    private val annotationRepository: AnnotationRepository,
) : ForkMergeStore {

    override suspend fun workStates(sourceId: Long, urls: Collection<String>): Map<String, StateSnapshot?> {
        val states = workStateRepository.getAll()
        return urls.associateWith { url ->
            states[WorkKey(sourceId, url)]?.let { StateSnapshot(it.readingStatus?.id, it.favorite) }
        }
    }

    override suspend fun putWorkStates(sourceId: Long, states: Map<String, StateSnapshot?>) {
        workStateRepository.putAll(
            states.entries.associate { (url, state) ->
                val workState = state?.let { WorkState(ReadingStatus.fromId(it.readingStatus), it.favorite) }
                WorkKey(sourceId, url) to (workState ?: WorkState())
            },
        )
    }

    override suspend fun relocatePageNotes(
        sourceId: Long,
        fromMangaUrls: Collection<String>,
        placeOf: (chapterUrl: String) -> PageNotePlace?,
    ): Int {
        return workMergeRepository.relocatePageNotes(sourceId, fromMangaUrls, placeOf, now())
    }

    override suspend fun putAnnotatedWork(sourceId: Long, url: String, title: String, author: String?, mangaId: Long) {
        annotationRepository.putDocument(
            AnnotatedDocument(PageNoteKey.workFingerprint(sourceId, url), title, author, mangaId, chapterId = null),
            updatedAt = now(),
        )
    }

    private fun now() = Clock.System.now().toEpochMilliseconds()
}

@Inject
class AndroidMergeJournal(
    private val repository: WorkMergeRepository,
) : MergeJournal {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun create(state: Int, record: MergeRecord): Long {
        return repository.create(state, json.encodeToString(record), now())
    }

    override suspend fun update(id: Long, state: Int, record: MergeRecord) {
        repository.update(id, state, json.encodeToString(record), now())
    }

    override suspend fun inStates(states: Collection<Int>): List<JournalEntry> {
        return repository.getInStates(states).map { JournalEntry(it.id, it.state, json.decodeFromString(it.record)) }
    }

    override suspend fun latest(): JournalEntry? {
        return repository.getLatest()?.let { JournalEntry(it.id, it.state, json.decodeFromString(it.record)) }
    }

    private fun now() = Clock.System.now().toEpochMilliseconds()
}
