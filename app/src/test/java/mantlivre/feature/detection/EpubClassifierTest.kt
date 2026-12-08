package mantlivre.feature.detection

import io.kotest.matchers.shouldBe
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import org.junit.jupiter.api.Test

class EpubClassifierTest {

    private val picture = EpubPage(textLength = 0, imageCount = 1)
    private val credits = EpubPage(textLength = 900, imageCount = 0)
    private val chapter = EpubPage(textLength = 15_000, imageCount = 0)
    private val shortText = EpubPage(textLength = 400, imageCount = 0)

    private fun engineOf(vararg pages: List<EpubPage>, fixedLayout: Boolean = false): ReaderEngine {
        return EpubClassifier.classify(EpubSignals(fixedLayout, pages.toList().flatten())).engine
    }

    @Test
    fun `a manga is pictures`() {
        engineOf(List(200) { picture }) shouldBe ReaderEngine.COMIC
    }

    @Test
    fun `a credits page doesn't make a manga a book`() {
        engineOf(List(200) { picture }, listOf(credits, credits)) shouldBe ReaderEngine.COMIC
        engineOf(List(7) { picture }, listOf(credits)) shouldBe ReaderEngine.COMIC
    }

    @Test
    fun `a book with its cover and introduction in pictures is a book`() {
        // How "A República" was made: two pictured pages, then the text
        engineOf(listOf(picture, picture), List(28) { chapter }) shouldBe ReaderEngine.BOOK
    }

    @Test
    fun `a book with many plates is a book, because its text would be lost`() {
        engineOf(List(10) { chapter }, List(50) { picture }) shouldBe ReaderEngine.BOOK
    }

    @Test
    fun `a short text book is a book`() {
        engineOf(List(5) { shortText }) shouldBe ReaderEngine.BOOK
    }

    @Test
    fun `a declared fixed layout is a comic, even with text on its pages`() {
        engineOf(List(20) { credits }, fixedLayout = true) shouldBe ReaderEngine.COMIC
    }

    @Test
    fun `unclear cases go to the document reader, which loses nothing`() {
        val captioned = EpubPage(textLength = 100, imageCount = 0)
        engineOf(List(10) { captioned }, listOf(shortText)) shouldBe ReaderEngine.BOOK
    }

    @Test
    fun `the evidence says why`() {
        val classification = EpubClassifier.classify(EpubSignals(false, List(3) { picture }))

        classification.evidence shouldBe
            "no page with text; 0 of 3 pages with text, 3 with only pictures, 0 characters"
    }

    @Test
    fun `a page is read for its text and pictures`() {
        val xhtml = """
            <html xmlns="http://www.w3.org/1999/xhtml"><body>
              <p>Capítulo 1</p>
              <img src="a.jpg"/>
              <svg><image href="b.jpg"/></svg>
            </body></html>
        """.trimIndent()

        EpubPage.of(xhtml.byteInputStream()) shouldBe EpubPage(textLength = 10, imageCount = 2)
    }

    @Test
    fun `fixed layout is read from EPUB 3 and Kindle metadata`() {
        fun packageWith(meta: String) = Jsoup.parse(
            """<package><metadata>$meta</metadata></package>""",
            "",
            Parser.xmlParser(),
        )

        EpubSignals.isFixedLayout(packageWith("""<meta property="rendition:layout">pre-paginated</meta>""")) shouldBe
            true
        EpubSignals.isFixedLayout(packageWith("""<meta name="fixed-layout" content="true"/>""")) shouldBe true
        EpubSignals.isFixedLayout(packageWith("""<meta property="rendition:layout">reflowable</meta>""")) shouldBe
            false
    }
}
