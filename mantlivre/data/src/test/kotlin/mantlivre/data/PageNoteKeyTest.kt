package mantlivre.data

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class PageNoteKeyTest {

    private fun annotation(fingerprint: String, locator: String, kind: AnnotationKind = AnnotationKind.PAGE) =
        DocumentAnnotation(
            syncId = "id",
            fingerprint = fingerprint,
            kind = kind,
            locator = locator,
            progression = 0.0,
            chapterTitle = null,
            selectedText = null,
            note = "nota",
            color = null,
            createdAt = 0,
            updatedAt = 0,
        )

    @Test
    fun `reads back the key it was stored under`() {
        val key = PageNoteKey(sourceId = -42, mangaUrl = "/manga/a:b", chapterUrl = "/ch/1|2", pageIndex = 5)

        PageNoteKey.of(annotation(key.fingerprint, key.locator)) shouldBe key
    }

    @Test
    fun `ignores other annotations and broken keys`() {
        val key = PageNoteKey(sourceId = 1, mangaUrl = "/m", chapterUrl = "/c", pageIndex = 0)

        PageNoteKey.of(annotation(key.fingerprint, key.locator, AnnotationKind.BOOKMARK)) shouldBe null
        PageNoteKey.of(annotation("abc123", key.locator)) shouldBe null
        PageNoteKey.of(annotation(key.fingerprint, "x|/c")) shouldBe null
    }
}
