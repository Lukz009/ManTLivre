package mantlivre.data

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class AnnotationExportTest {

    private val labels = AnnotationExportLabels(
        bookmark = "Marcador",
        note = "Nota",
        unknownDocument = "Sem título",
        page = "Página",
        pageNote = "Nota da página",
    )

    private fun annotation(
        fingerprint: String,
        kind: AnnotationKind,
        progression: Double,
        text: String? = null,
        note: String? = null,
    ) = DocumentAnnotation(
        syncId = "$fingerprint-$progression",
        fingerprint = fingerprint,
        kind = kind,
        locator = "{}",
        progression = progression,
        chapterTitle = "Cap. 1",
        selectedText = text,
        note = note,
        color = null,
        createdAt = 0,
        updatedAt = 0,
    )

    private val annotations = listOf(
        annotation("b", AnnotationKind.HIGHLIGHT, 0.5, text = "Linha um\nLinha dois", note = "Importante"),
        annotation("b", AnnotationKind.BOOKMARK, 0.1),
        annotation("a", AnnotationKind.HIGHLIGHT, 0.25, text = "Primeiro"),
    )
    private val documents = mapOf(
        "a" to AnnotatedDocument("a", "Alfa", null, null, null),
        "b" to AnnotatedDocument("b", "Beta", "Autora", null, null),
    )

    @Test
    fun `markdown groups by title, in reading order, with quotations and notes`() {
        exportAnnotations(annotations, documents, AnnotationExportFormat.MARKDOWN, labels) shouldBe """
            # Alfa

            > Primeiro

            — Cap. 1 · 25%

            # Beta

            *Autora*

            **Marcador** · Cap. 1 · 10%

            > Linha um
            > Linha dois

            — Cap. 1 · 50%

            **Nota:** Importante

        """.trimIndent()
    }

    @Test
    fun `text is plain and a document no longer known gets a placeholder title`() {
        val unknown = listOf(annotation("z", AnnotationKind.HIGHLIGHT, 1.0, text = "Fim", note = "Ok"))

        exportAnnotations(unknown, documents, AnnotationExportFormat.TEXT, labels) shouldBe """
            SEM TÍTULO
            ========================================

            "Fim"
            — Cap. 1 · 100%
            Nota: Ok

        """.trimIndent()
    }

    @Test
    fun `writes a page note with its chapter and page`() {
        val key = PageNoteKey(sourceId = 7, mangaUrl = "/vagabond", chapterUrl = "/vagabond/20", pageIndex = 11)
        val pageNote = DocumentAnnotation(
            syncId = "p",
            fingerprint = key.fingerprint,
            kind = AnnotationKind.PAGE,
            locator = key.locator,
            progression = 20_011.0,
            chapterTitle = "Volume 20",
            selectedText = null,
            note = "Duelo",
            color = null,
            createdAt = 0,
            updatedAt = 0,
        )
        val work = mapOf(key.fingerprint to AnnotatedDocument(key.fingerprint, "Vagabond", null, null, null))

        exportAnnotations(listOf(pageNote), work, AnnotationExportFormat.TEXT, labels) shouldBe """
            VAGABOND
            ========================================

            [Nota da página] Volume 20 · Página 12
            Nota: Duelo

        """.trimIndent()
    }
}
