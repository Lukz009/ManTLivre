package mantlivre.feature.openfile

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.OpenableColumns
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.Inject
import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.tachiyomi.util.storage.DiskUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mantlivre.feature.detection.IdentifiedFormat
import mantlivre.feature.detection.extension
import mantlivre.feature.detection.identifyFile
import mihon.domain.source.interactor.UpdateMangaFromRemote
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChapterByUrlAndMangaId
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.io.Archive
import tachiyomi.source.local.io.Format

/**
 * Copies a file the user picked, or opened with the app from elsewhere, into the local source, adds its work to the
 * library and returns the chapter to read. Volumes and chapters of one series share a work, found from the series the
 * file names inside it ([readEmbeddedSeries]) or else from its name ([parseFileName]); other files get a work of
 * their own. Picking the same file again reuses the earlier copy.
 */
@Inject
class ImportLocalFile(
    private val context: Context,
    private val storageManager: StorageManager,
    private val networkToLocalManga: NetworkToLocalManga,
    private val updateMangaFromRemote: UpdateMangaFromRemote,
    private val getChapterByUrlAndMangaId: GetChapterByUrlAndMangaId,
    private val updateManga: UpdateManga,
) {

    suspend operator fun invoke(uri: Uri): Result = withContext(Dispatchers.IO) {
        try {
            import(uri)
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to open $uri" }
            Result.Failed(e)
        }
    }

    private suspend fun import(uri: Uri): Result {
        // Files opened from other apps are often plain content URIs that UniFile can't wrap, so read them directly
        val described = describe(uri) ?: return Result.Unsupported()
        val identified = context.identifyFile(uri)
        val extension = identified.extension ?: return Result.Unsupported(identified)
        // The local source goes by extensions, so the copy is named after what the file really is
        val picked = described.withExtension(extension, identified)

        val localDirectory = storageManager.getLocalSourceDirectory() ?: return Result.NoStorage
        val baseName = picked.name.substringBeforeLast('.')
        val fileWorkName = DiskUtil.buildValidFilename(baseName)
        // Files imported before series were grouped have a work named after the whole file; reuse that copy
        val earlierWork = localDirectory.findFile(fileWorkName)
            ?.takeIf { it.isDirectory && findCopy(it, picked) != null }

        // The series written inside the file is the publisher's or the user's own tagging, so it beats the name
        val embeddedSeries = context.readEmbeddedSeries(uri, identified)?.let(DiskUtil::buildValidFilename)
        val parts = parseFileName(baseName)
        val nameSeries = parts?.series?.let(DiskUtil::buildValidFilename)
        val seriesName = embeddedSeries ?: nameSeries
        val seriesWork = seriesName?.let { name ->
            localDirectory.listFiles().orEmpty().firstOrNull { it.isDirectory && sameSeries(it.name.orEmpty(), name) }
        }
        // A bare number or "#" may belong to the title, as in `Mob Psycho 100`, so such a file only joins a
        // series already there
        val newWorkName = embeddedSeries
            ?: nameSeries?.takeIf { parts.kind != NumberKind.UNKNOWN }
            ?: fileWorkName
        val workDirectory = earlierWork
            ?: seriesWork
            ?: localDirectory.createDirectory(newWorkName)
            ?: error("Could not create $newWorkName in the local source")
        val workName = workDirectory.name ?: error("The work folder has no name")
        val joinedSeries = earlierWork == null && seriesWork != null

        val chapterFile = findCopy(workDirectory, picked) ?: copy(uri, picked, workDirectory)

        val manga = networkToLocalManga(
            Manga.create().copy(source = LocalSource.ID, url = workName, title = workName),
        )
        val _ = updateMangaFromRemote(manga, updateDetails = true, updateChapters = true, manualFetch = true)
            .getOrThrow()
        if (!manga.favorite) {
            val _ = updateManga.awaitUpdateFavorite(manga.id, true)
        }

        val chapterUrl = "$workName/${chapterFile.name}"
        val chapter = getChapterByUrlAndMangaId.await(chapterUrl, manga.id)
            ?: error("Chapter $chapterUrl not found after importing")
        return Result.Opened(manga.id, chapter.id, addedTo = manga.title.takeIf { joinedSeries })
    }

    private fun describe(uri: Uri): PickedFile? {
        val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val queried = context.contentResolver.query(uri, columns, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            val name = cursor.getStringOrNull(nameIndex)
            val size = if (sizeIndex != -1 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else null
            name?.let { PickedFile(it, size) }
        }
        return queried ?: uri.lastPathSegment?.substringAfterLast('/')?.let { PickedFile(it, null) }
    }

    private fun Cursor.getStringOrNull(index: Int): String? {
        return if (index != -1 && !isNull(index)) getString(index) else null
    }

    /** A file already in the work's folder with the same name and size is taken to be an earlier copy. */
    private fun findCopy(workDirectory: UniFile, picked: PickedFile): UniFile? {
        val size = picked.size ?: return null
        return workDirectory.findFile(picked.name)?.takeIf { it.isFile && it.length() == size }
    }

    private fun copy(uri: Uri, picked: PickedFile, workDirectory: UniFile): UniFile {
        val targetName = freeName(workDirectory, picked.name)
        val target = workDirectory.createFile(targetName) ?: error("Could not create $targetName")
        try {
            val input = context.contentResolver.openInputStream(uri) ?: error("Could not read $uri")
            input.use { target.openOutputStream().use { output -> it.copyTo(output) } }
        } catch (e: Exception) {
            val _ = target.delete()
            throw e
        }
        return target
    }

    /** Keeps a different file that happens to share the name, adding " (2)", " (3)"... before the extension. */
    private fun freeName(workDirectory: UniFile, name: String): String {
        if (workDirectory.findFile(name) == null) return name

        val baseName = name.substringBeforeLast('.')
        val extension = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        return generateSequence(2) { it + 1 }
            .map { "$baseName ($it)$extension" }
            .first { workDirectory.findFile(it) == null }
    }

    private data class PickedFile(val name: String, val size: Long?) {

        /** Keeps the name when its extension already opens [identified] in the same reader. */
        fun withExtension(extension: String, identified: IdentifiedFormat): PickedFile {
            val currentExtension = name.substringAfterLast('.', "").lowercase()
            val keepsName = when (identified) {
                is IdentifiedFormat.Archive -> Archive.isSupportedExtension(currentExtension)
                else -> currentExtension == extension
            }
            if (keepsName) return this

            val baseName = if (Format.isSupportedFileName(name)) name.substringBeforeLast('.') else name
            return copy(name = "$baseName.$extension")
        }
    }

    sealed interface Result {
        /** [addedTo] names the work when the file joined one that already held other volumes. */
        data class Opened(val mangaId: Long, val chapterId: Long, val addedTo: String? = null) : Result

        /** [identified] names the format when it's recognised but not read. */
        data class Unsupported(val identified: IdentifiedFormat = IdentifiedFormat.Unknown) : Result
        data object NoStorage : Result
        data class Failed(val error: Exception) : Result
    }
}
