package mantlivre.data

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A "Join works" journal entry; [record] is the app's own description of the merge. */
data class WorkMergeEntry(val id: Long, val state: Int, val record: String, val createdAt: Long)

/** Where a page note goes when its chapter moves to another work. */
data class PageNotePlace(val mangaUrl: String, val chapterUrl: String)

/** The journal of "Join works", and moving page notes with the chapters they're on. */
@Inject
@SingleIn(AppScope::class)
class WorkMergeRepository(
    private val database: MantlivreDatabase,
) {
    private val queries get() = database.work_mergeQueries

    suspend fun create(state: Int, record: String, createdAt: Long): Long = withContext(Dispatchers.IO) {
        queries.insert(state.toLong(), record, createdAt).awaitAsOne()
    }

    suspend fun update(id: Long, state: Int, record: String, updatedAt: Long): Unit = withContext(Dispatchers.IO) {
        queries.update(state = state.toLong(), record = record, updatedAt = updatedAt, id = id)
    }

    suspend fun getInStates(states: Collection<Int>): List<WorkMergeEntry> = withContext(Dispatchers.IO) {
        queries.getInStates(states.map(Int::toLong)).awaitAsList().map(::toEntry)
    }

    suspend fun getLatest(): WorkMergeEntry? = withContext(Dispatchers.IO) {
        queries.getLatest().awaitAsOneOrNull()?.let(::toEntry)
    }

    /**
     * Moves the page notes of the works at [fromMangaUrls] in source [sourceId] to wherever [placeOf] puts their
     * chapter, in one transaction, and returns how many moved. Notes on a chapter [placeOf] returns null for stay
     * where they are.
     */
    suspend fun relocatePageNotes(
        sourceId: Long,
        fromMangaUrls: Collection<String>,
        placeOf: (chapterUrl: String) -> PageNotePlace?,
        updatedAt: Long,
    ): Int = withContext(Dispatchers.IO) {
        val annotationQueries = database.annotationQueries
        var moved = 0
        annotationQueries.transaction {
            fromMangaUrls.distinct().forEach { mangaUrl ->
                val fingerprint = PageNoteKey.workFingerprint(sourceId, mangaUrl)
                annotationQueries.getAllForFingerprint(fingerprint).awaitAsList().forEach { row ->
                    val annotation = DocumentAnnotation(
                        syncId = row.sync_id,
                        fingerprint = row.fingerprint,
                        kind = AnnotationKind.fromId(row.kind),
                        locator = row.locator,
                        progression = row.progression,
                        chapterTitle = row.chapter_title,
                        selectedText = row.selected_text,
                        note = row.note,
                        color = row.color?.toInt(),
                        createdAt = row.created_at,
                        updatedAt = row.updated_at,
                    )
                    val key = PageNoteKey.of(annotation) ?: return@forEach
                    val place = placeOf(key.chapterUrl) ?: return@forEach
                    val relocated = key.copy(mangaUrl = place.mangaUrl, chapterUrl = place.chapterUrl)
                    if (relocated == key) return@forEach
                    annotationQueries.relocate(
                        fingerprint = relocated.fingerprint,
                        locator = relocated.locator,
                        updatedAt = updatedAt,
                        syncId = row.sync_id,
                    )
                    moved++
                }
            }
        }
        moved
    }

    private fun toEntry(row: Work_merge) = WorkMergeEntry(
        id = row.id,
        state = row.state.toInt(),
        record = row.record,
        createdAt = row.created_at,
    )
}
