package mantlivre.feature.documents

import android.content.Context
import androidx.core.net.toUri
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.UnmeteredSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.source.model.UpdateStrategy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mantlivre.data.DocumentFile
import mantlivre.data.DocumentFileRepository
import mantlivre.feature.documentreader.TextDocumentException
import mihon.core.archive.epubReader
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import tachiyomi.source.local.io.Format

/**
 * The files of the document folders, one work per file with that file as its only chapter. Both URLs are the
 * file's fingerprint, so a file keeps its work when it moves (TD-006).
 */
@Inject
@SingleIn(AppScope::class)
class DocumentSource(
    private val context: Context,
    private val documentFileRepository: DocumentFileRepository,
    private val documentCovers: DocumentCovers,
) : Source, UnmeteredSource {

    override val id: Long = ID

    override val name: String = context.stringResource(MR.strings.documents)

    override val lang: String = "other"

    override val supportsLatest: Boolean = false

    override fun toString() = name

    override suspend fun getPopularManga(page: Int): MangasPage = getSearchManga(page, "", FilterList())

    override suspend fun getLatestUpdates(page: Int): MangasPage = getPopularManga(page)

    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage {
        val mangas = documentFileRepository.getAll()
            .filter { !it.missing && it.name.contains(query, ignoreCase = true) }
            .sortedBy { it.name.lowercase() }
            .map { file ->
                SManga.create().apply {
                    url = file.fingerprint
                    title = file.title
                    initialized = false
                }
            }
        return MangasPage(mangas, hasNextPage = false)
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate = withContext(Dispatchers.IO) {
        val file = documentFileRepository.get(manga.url)
        if (file == null || file.missing) return@withContext SMangaUpdate(manga, chapters)

        val details = if (fetchDetails) readDetails(manga, file) else manga
        val fileChapters = if (fetchChapters) listOf(chapterOf(file)) else chapters
        SMangaUpdate(details, fileChapters)
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> = throw UnsupportedOperationException("Unused")

    /** How the comic reader opens the chapter's file. Text books go to the document reader instead. */
    suspend fun getFormat(chapter: SChapter): Format = withContext(Dispatchers.IO) {
        val documentFile = documentFileRepository.get(chapter.url)
        val file = documentFile
            ?.takeIf { !it.missing }
            ?.let { UniFile.fromUri(context, it.uri.toUri()) }
            ?.takeIf { it.exists() }
            ?: error(context.stringResource(MR.strings.document_missing))

        val format = Format.valueOf(file)
        if (format is Format.Epub && format.file.epubReader(context).use { EpubBook(it).isText() }) {
            throw TextDocumentException()
        }
        format
    }

    private fun readDetails(manga: SManga, file: DocumentFile): SManga {
        val uniFile = UniFile.fromUri(context, file.uri.toUri()) ?: return manga
        val format = runCatching { Format.valueOf(uniFile) }.getOrNull() ?: return manga

        return SManga.create().apply {
            url = manga.url
            title = file.title
            thumbnail_url = documentCovers.update(file.fingerprint, format)
            status = SManga.COMPLETED
            // A file only changes by becoming another work, so there is nothing to update
            update_strategy = UpdateStrategy.ONLY_FETCH_ONCE
            initialized = true

            if (format is Format.Epub) {
                try {
                    format.file.epubReader(context).use { reader ->
                        val book = EpubBook(reader)
                        book.title?.let { title = it }
                        author = book.author
                        description = book.description
                    }
                } catch (e: Exception) {
                    logcat(LogPriority.WARN, e) { "Error reading the details of ${file.name}" }
                }
            }
        }
    }

    private fun chapterOf(file: DocumentFile) = SChapter.create().apply {
        url = file.fingerprint
        name = file.name
        date_upload = file.lastModified
        chapter_number = 1f
    }

    private val DocumentFile.title: String
        get() = name.substringBeforeLast('.')

    companion object {
        /** Fixed and far from the hashed ids of extension sources. */
        const val ID = 0x4D_4C_44_4F_43L
    }
}
