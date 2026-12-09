package mantlivre.feature.openfile

import io.kotest.matchers.shouldBe
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.parser.Parser
import org.junit.jupiter.api.Test

class EmbeddedSeriesTest {

    private fun packageWith(metadata: String): Document = Jsoup.parse(
        """<package xmlns="http://www.idpf.org/2007/opf"><metadata>$metadata</metadata></package>""",
        "",
        Parser.xmlParser(),
    )

    @Test
    fun `an EPUB 3 collection names the series`() {
        val opf = packageWith(
            """
            <meta property="belongs-to-collection" id="c1">Vagabond</meta>
            <meta refines="#c1" property="collection-type">series</meta>
            <meta refines="#c1" property="group-position">20</meta>
            """,
        )
        seriesFromPackage(opf) shouldBe "Vagabond"
    }

    @Test
    fun `a collection without a type is taken as a series`() {
        seriesFromPackage(packageWith("""<meta property="belongs-to-collection">Duna</meta>""")) shouldBe "Duna"
    }

    @Test
    fun `a set is not a series`() {
        val opf = packageWith(
            """
            <meta property="belongs-to-collection" id="c1">Clássicos da editora</meta>
            <meta refines="#c1" property="collection-type">set</meta>
            """,
        )
        seriesFromPackage(opf) shouldBe null
    }

    @Test
    fun `Calibre's series is read`() {
        val opf = packageWith(
            """<meta name="calibre:series" content=" Discworld "/><meta name="calibre:series_index" content="3"/>""",
        )
        seriesFromPackage(opf) shouldBe "Discworld"
    }

    @Test
    fun `a book without a series has none`() {
        seriesFromPackage(packageWith("""<dc:title>Avulso</dc:title>""")) shouldBe null
        seriesFromPackage(packageWith("""<meta name="calibre:series" content=""/>""")) shouldBe null
    }

    @Test
    fun `ComicInfo names the series`() {
        val comicInfo = Jsoup.parse(
            """<?xml version="1.0"?><ComicInfo><Series>Vagabond</Series><Volume>20</Volume></ComicInfo>""",
            "",
            Parser.xmlParser(),
        )
        seriesFromComicInfo(comicInfo) shouldBe "Vagabond"
        seriesFromComicInfo(Jsoup.parse("<ComicInfo><Title>X</Title></ComicInfo>", "", Parser.xmlParser())) shouldBe
            null
    }
}
