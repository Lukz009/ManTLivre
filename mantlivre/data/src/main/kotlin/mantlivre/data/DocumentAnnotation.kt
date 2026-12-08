package mantlivre.data

enum class AnnotationKind(val id: Long) {
    BOOKMARK(0),
    HIGHLIGHT(1),

    /** A note on a page of a manga chapter or comic volume; see [PageNoteKey]. */
    PAGE(2),
    ;

    companion object {
        fun fromId(id: Long): AnnotationKind = entries.firstOrNull { it.id == id } ?: HIGHLIGHT
    }
}

/**
 * A bookmark or highlight in a text document. [locator] is the reader's position, stored opaquely like the
 * document's progress; [progression] is its place in the whole book, from 0 to 1, for ordering and display.
 */
data class DocumentAnnotation(
    val syncId: String,
    val fingerprint: String,
    val kind: AnnotationKind,
    val locator: String,
    val progression: Double,
    val chapterTitle: String?,
    val selectedText: String?,
    val note: String?,
    val color: Int?,
    val createdAt: Long,
    val updatedAt: Long,
    /** When it was deleted; only backups carry deleted annotations. */
    val deletedAt: Long? = null,
)

/** What a document's annotations are shown and exported under, and where it was last opened from. */
data class AnnotatedDocument(
    val fingerprint: String,
    val title: String,
    val author: String?,
    val mangaId: Long?,
    val chapterId: Long?,
)
