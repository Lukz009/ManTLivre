package mantlivre.data

/**
 * Where a page note sits. Page notes share the annotation table: the work's source and URL stand in for the
 * document fingerprint and the chapter URL and page for the locator, so a note keeps pointing at its page after a
 * reinstall or a restore, when database ids change.
 */
data class PageNoteKey(val sourceId: Long, val mangaUrl: String, val chapterUrl: String, val pageIndex: Int) {

    val fingerprint: String get() = workFingerprint(sourceId, mangaUrl)

    val locator: String get() = "$pageIndex|$chapterUrl"

    companion object {
        private const val PREFIX = "page:"

        fun workFingerprint(sourceId: Long, mangaUrl: String): String = "$PREFIX$sourceId:$mangaUrl"

        /** Null when [annotation] isn't a well-formed page note. */
        fun of(annotation: DocumentAnnotation): PageNoteKey? {
            if (annotation.kind != AnnotationKind.PAGE) return null
            val work = annotation.fingerprint.removePrefix(PREFIX).takeIf { it != annotation.fingerprint }
                ?: return null
            val sourceId = work.substringBefore(':').toLongOrNull() ?: return null
            val pageIndex = annotation.locator.substringBefore('|').toIntOrNull() ?: return null
            return PageNoteKey(
                sourceId = sourceId,
                mangaUrl = work.substringAfter(':'),
                chapterUrl = annotation.locator.substringAfter('|'),
                pageIndex = pageIndex,
            )
        }
    }
}
