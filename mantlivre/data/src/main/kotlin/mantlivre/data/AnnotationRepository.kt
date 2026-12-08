package mantlivre.data

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Inject
@SingleIn(AppScope::class)
class AnnotationRepository(
    private val database: MantlivreDatabase,
) {
    private val queries get() = database.annotationQueries

    fun subscribeForDocument(fingerprint: String): Flow<List<DocumentAnnotation>> {
        return queries.getForDocument(fingerprint).asFlow().mapToList(Dispatchers.IO).map { rows ->
            rows.map(::toAnnotation)
        }
    }

    fun subscribeAll(): Flow<List<DocumentAnnotation>> {
        return queries.getAll().asFlow().mapToList(Dispatchers.IO).map { rows -> rows.map(::toAnnotation) }
    }

    fun subscribeDocuments(): Flow<List<AnnotatedDocument>> {
        return queries.getDocuments { fingerprint, title, author, mangaId, chapterId, _ ->
            AnnotatedDocument(fingerprint, title, author, mangaId, chapterId)
        }
            .asFlow()
            .mapToList(Dispatchers.IO)
    }

    /** The ids of the annotations whose text, note or chapter title match [text], or none for blank text. */
    suspend fun search(text: String): Set<String> = withContext(Dispatchers.IO) {
        val query = ftsQueryOf(text) ?: return@withContext emptySet()
        queries.search(query).awaitAsList().toSet()
    }

    suspend fun add(annotation: DocumentAnnotation): Unit = withContext(Dispatchers.IO) {
        queries.insert(
            syncId = annotation.syncId,
            fingerprint = annotation.fingerprint,
            kind = annotation.kind.id,
            locator = annotation.locator,
            progression = annotation.progression,
            chapterTitle = annotation.chapterTitle,
            selectedText = annotation.selectedText,
            note = annotation.note,
            color = annotation.color?.toLong(),
            createdAt = annotation.createdAt,
        )
    }

    suspend fun setNote(syncId: String, note: String?, updatedAt: Long): Unit = withContext(Dispatchers.IO) {
        queries.updateNote(note = note?.takeIf { it.isNotBlank() }, updatedAt = updatedAt, syncId = syncId)
    }

    suspend fun setColor(syncId: String, color: Int, updatedAt: Long): Unit = withContext(Dispatchers.IO) {
        queries.updateColor(color = color.toLong(), updatedAt = updatedAt, syncId = syncId)
    }

    suspend fun delete(syncId: String, deletedAt: Long): Unit = withContext(Dispatchers.IO) {
        queries.softDelete(deletedAt = deletedAt, syncId = syncId)
    }

    suspend fun putDocument(document: AnnotatedDocument, updatedAt: Long): Unit = withContext(Dispatchers.IO) {
        queries.upsertDocument(
            fingerprint = document.fingerprint,
            title = document.title,
            author = document.author,
            mangaId = document.mangaId,
            chapterId = document.chapterId,
            updatedAt = updatedAt,
        )
    }

    internal fun toAnnotation(row: Annotation_) = DocumentAnnotation(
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
        deletedAt = row.deleted_at,
    )
}

/**
 * Turns typed text into an FTS5 query that finds annotations containing every word, each also as the start of a
 * longer word. Each word is quoted, so the user's quotes, stars and operators are matched as text, never as syntax.
 */
fun ftsQueryOf(text: String): String? {
    val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return null
    return words.joinToString(" ") { word -> "\"${word.replace("\"", "\"\"")}\"*" }
}
