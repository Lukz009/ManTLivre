package mantlivre.feature.detection

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.InputStream

/** Which reader opens a book. */
enum class ReaderEngine {
    /** Pictures, page by page: the comic reader. */
    COMIC,

    /** Reflowable text: the document reader. */
    BOOK,
}

/** A decision and the evidence it rests on, for logs and, later, the work's screen. */
data class Classification(val engine: ReaderEngine, val evidence: String)

/** What a page of an EPUB holds. */
data class EpubPage(val textLength: Int, val imageCount: Int) {

    val hasText: Boolean get() = textLength >= TEXT_PAGE_LENGTH

    val isPicture: Boolean get() = imageCount > 0 && !hasText

    companion object {
        /** More than a caption or a credit line. */
        const val TEXT_PAGE_LENGTH = 300

        fun of(xhtml: InputStream): EpubPage {
            val body = Jsoup.parse(xhtml, null, "").body()
            // <image> is how SVG pages show a picture
            return EpubPage(textLength = body.text().length, imageCount = body.select("img, image").size)
        }
    }
}

/** What the classifier looks at in an EPUB. */
data class EpubSignals(val fixedLayout: Boolean, val pages: List<EpubPage>) {

    companion object {
        /** Whether the package declares fixed pages, as comic and manga EPUBs do (EPUB 3 or Kindle's meta). */
        fun isFixedLayout(packageDocument: Document): Boolean {
            val epub3 = packageDocument.select("meta[property=\"rendition:layout\"]")
                .any { it.text().trim() == "pre-paginated" }
            val kindle = packageDocument.select("meta[name=fixed-layout]")
                .any { it.attr("content").equals("true", ignoreCase = true) }
            return epub3 || kindle
        }
    }
}

/**
 * Picks the reader for an EPUB. The comic reader only shows pictures, so a book goes to it only when the evidence
 * says little text would be lost; anything unclear goes to the document reader.
 */
object EpubClassifier {

    /** More text than any comic has in credits and afterwords: a book, whatever else it holds. */
    const val BOOK_TEXT_LENGTH = 20_000

    fun classify(signals: EpubSignals): Classification {
        val pages = signals.pages
        val textPages = pages.count { it.hasText }
        val picturePages = pages.count { it.isPicture }
        val totalText = pages.sumOf { it.textLength }
        val counts = "$textPages of ${pages.size} pages with text, $picturePages with only pictures, " +
            "$totalText characters"

        return when {
            signals.fixedLayout -> Classification(ReaderEngine.COMIC, "fixed layout declared; $counts")
            textPages == 0 -> Classification(ReaderEngine.COMIC, "no page with text; $counts")
            totalText >= BOOK_TEXT_LENGTH -> Classification(ReaderEngine.BOOK, "long text; $counts")
            textPages * 5 >= pages.size -> Classification(ReaderEngine.BOOK, "a fifth or more with text; $counts")
            picturePages * 2 >= pages.size -> Classification(ReaderEngine.COMIC, "mostly pictures; $counts")
            else -> Classification(ReaderEngine.BOOK, "neither mostly text nor pictures; $counts")
        }
    }
}
