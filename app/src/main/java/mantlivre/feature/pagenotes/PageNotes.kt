package mantlivre.feature.pagenotes

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.first
import mantlivre.data.AnnotatedDocument
import mantlivre.data.AnnotationKind
import mantlivre.data.AnnotationRepository
import mantlivre.data.DocumentAnnotation
import mantlivre.data.PageNoteKey
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import java.util.UUID
import kotlin.time.Clock

/** One note per page of a manga chapter or comic volume, kept with the document annotations. */
@Inject
class PageNotes(
    private val annotationRepository: AnnotationRepository,
) {

    suspend fun find(key: PageNoteKey): DocumentAnnotation? {
        return annotationRepository.subscribeForDocument(key.fingerprint).first()
            .firstOrNull { PageNoteKey.of(it) == key }
    }

    /** Saves [note] on the page, or deletes the page's note when [note] is blank. */
    suspend fun save(key: PageNoteKey, note: String, manga: Manga, chapter: Chapter) {
        val now = Clock.System.now().toEpochMilliseconds()
        val existing = find(key)
        val text = note.trim()
        if (text.isEmpty()) {
            existing?.let { annotationRepository.delete(it.syncId, now) }
            return
        }

        annotationRepository.putDocument(
            AnnotatedDocument(key.fingerprint, manga.title, manga.author, manga.id, chapter.id),
            updatedAt = now,
        )
        if (existing != null) {
            annotationRepository.setNote(existing.syncId, text, now)
            return
        }
        annotationRepository.add(
            DocumentAnnotation(
                syncId = UUID.randomUUID().toString(),
                fingerprint = key.fingerprint,
                kind = AnnotationKind.PAGE,
                locator = key.locator,
                progression = orderOf(chapter, key.pageIndex),
                chapterTitle = chapter.name,
                selectedText = null,
                note = text,
                color = null,
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    /** Orders a work's page notes by chapter number, then page; chapters without a number come first. */
    private fun orderOf(chapter: Chapter, pageIndex: Int): Double {
        return chapter.chapterNumber.coerceAtLeast(0.0) * PAGES_PER_CHAPTER + pageIndex
    }

    private companion object {
        const val PAGES_PER_CHAPTER = 10_000
    }
}
