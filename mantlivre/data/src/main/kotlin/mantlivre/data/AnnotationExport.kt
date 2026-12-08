package mantlivre.data

import kotlin.math.roundToInt

enum class AnnotationExportFormat(val extension: String, val mimeType: String) {
    MARKDOWN("md", "text/markdown"),
    TEXT("txt", "text/plain"),
}

/** The words the export writes around the annotations, in the user's language. */
class AnnotationExportLabels(
    val bookmark: String,
    val note: String,
    val unknownDocument: String,
    val page: String,
    val pageNote: String,
)

/** The chapter and place of an annotation: "Chapter 3 · 42%", or "Chapter 3 · Page 12" for a page note. */
fun placeOf(annotation: DocumentAnnotation, pageLabel: String): String {
    val page = PageNoteKey.of(annotation)?.let { "$pageLabel ${it.pageIndex + 1}" }
    val place = page ?: "${(annotation.progression * 100).roundToInt()}%"
    return listOfNotNull(annotation.chapterTitle, place).joinToString(" · ")
}

/**
 * Writes annotations grouped by document, documents by title and annotations in reading order. A highlight is a
 * quotation of its text, followed by its note; a bookmark is a line with its chapter and place in the book.
 */
fun exportAnnotations(
    annotations: List<DocumentAnnotation>,
    documents: Map<String, AnnotatedDocument>,
    format: AnnotationExportFormat,
    labels: AnnotationExportLabels,
): String {
    val groups = annotations
        .groupBy { it.fingerprint }
        .map { (fingerprint, entries) -> documents[fingerprint] to entries.sortedBy { it.progression } }
        .sortedBy { (document, _) -> document?.title?.lowercase() }

    return buildString {
        groups.forEachIndexed { index, (document, entries) ->
            if (index > 0) append('\n')
            val title = document?.title ?: labels.unknownDocument
            when (format) {
                AnnotationExportFormat.MARKDOWN -> {
                    append("# ").append(title).append('\n')
                    document?.author?.let { append('\n').append('*').append(it).append("*\n") }
                }
                AnnotationExportFormat.TEXT -> {
                    append(title.uppercase()).append('\n')
                    document?.author?.let { append(it).append('\n') }
                    append("=".repeat(40)).append('\n')
                }
            }
            entries.forEach { append('\n').append(entryText(it, format, labels)) }
        }
    }
}

private fun entryText(
    annotation: DocumentAnnotation,
    format: AnnotationExportFormat,
    labels: AnnotationExportLabels,
): String {
    val place = placeOf(annotation, labels.page)
    val heading = if (annotation.kind == AnnotationKind.PAGE) labels.pageNote else labels.bookmark
    val text = annotation.selectedText?.trim()?.takeIf { it.isNotEmpty() }
    val note = annotation.note?.trim()?.takeIf { it.isNotEmpty() }

    return buildString {
        when (format) {
            AnnotationExportFormat.MARKDOWN -> {
                if (annotation.kind == AnnotationKind.BOOKMARK || text == null) {
                    append("**").append(heading).append("** · ").append(place).append('\n')
                } else {
                    append(text.lines().joinToString("\n") { "> $it".trimEnd() }).append('\n')
                    append('\n').append("— ").append(place).append('\n')
                }
                note?.let { append('\n').append("**").append(labels.note).append(":** ").append(it).append('\n') }
            }
            AnnotationExportFormat.TEXT -> {
                if (annotation.kind == AnnotationKind.BOOKMARK || text == null) {
                    append('[').append(heading).append("] ").append(place).append('\n')
                } else {
                    append('"').append(text).append("\"\n")
                    append("— ").append(place).append('\n')
                }
                note?.let { append(labels.note).append(": ").append(it).append('\n') }
            }
        }
    }
}
