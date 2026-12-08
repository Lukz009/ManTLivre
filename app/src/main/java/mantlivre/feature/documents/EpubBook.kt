package mantlivre.feature.documents

import mantlivre.feature.detection.EpubClassifier
import mantlivre.feature.detection.EpubPage
import mantlivre.feature.detection.EpubSignals
import mihon.core.archive.EpubReader
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.InputStream
import java.net.URLDecoder

/** Reads what the library shows about an EPUB from its package document. */
class EpubBook(private val epub: EpubReader) {

    private val packageHref = epub.getPackageHref()
    private val packageDocument: Document = epub.getPackageDocument(packageHref)
    private val packageDirectory = packageHref.substringBeforeLast('/', "")

    private val manifest = packageDocument.select("manifest > item")

    val title: String? = packageDocument.selectFirst("dc|title")?.text()?.takeIf { it.isNotBlank() }

    val author: String? = packageDocument.select("dc|creator")
        .map { it.text().trim() }
        .filter { it.isNotEmpty() }
        .takeIf { it.isNotEmpty() }
        ?.joinToString()

    val description: String? = packageDocument.selectFirst("dc|description")
        ?.let { Jsoup.parse(it.text()).text() }
        ?.takeIf { it.isNotBlank() }

    /** The cover image named by the package (EPUB 3, then EPUB 2), or null when it names none. */
    fun openCover(): InputStream? {
        val epub3Cover = manifest.firstOrNull { "cover-image" in it.attr("properties").split(' ') }
        val epub2CoverId = packageDocument.select("meta[name=cover]").attr("content")
        val epub2Cover = manifest.firstOrNull { epub2CoverId.isNotEmpty() && it.attr("id") == epub2CoverId }
        val href = (epub3Cover ?: epub2Cover)?.attr("href") ?: return null
        return epub.getInputStream(resolve(href))
    }

    /** What [EpubClassifier] needs to pick the reader: the declared layout and what each page in reading order holds. */
    fun signals(): EpubSignals {
        val pagesById = manifest
            .filter { it.attr("media-type") == "application/xhtml+xml" }
            .associateBy { it.attr("id") }
        val pages = packageDocument.select("spine > itemref")
            .mapNotNull { pagesById[it.attr("idref")]?.attr("href") }
            .mapNotNull { href -> epub.getInputStream(resolve(href))?.use(EpubPage::of) }
        return EpubSignals(fixedLayout = EpubSignals.isFixedLayout(packageDocument), pages = pages)
    }

    /** Resolves an href of the package document, which is relative to it, to a path in the archive. */
    private fun resolve(href: String): String {
        val decoded = URLDecoder.decode(href.substringBefore('#'), "UTF-8")
        val segments = mutableListOf<String>()
        "$packageDirectory/$decoded".split('/').forEach { segment ->
            when (segment) {
                "", "." -> Unit
                ".." -> segments.removeLastOrNull()
                else -> segments += segment
            }
        }
        return segments.joinToString("/")
    }
}
