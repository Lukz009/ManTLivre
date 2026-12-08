package mantlivre.feature.documents

import mihon.core.archive.EpubReader
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.InputStream
import java.net.URLDecoder

/** Reads what the library shows about an EPUB from its package document. */
internal class EpubBook(private val epub: EpubReader) {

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

    /**
     * Whether the book is mostly text, which the comic reader can't show. Comic EPUBs have a picture per page and
     * at most a caption, so a page with more text than that marks a book.
     */
    fun isText(): Boolean {
        val pagesById = manifest
            .filter { it.attr("media-type") == "application/xhtml+xml" }
            .associateBy { it.attr("id") }
        return packageDocument.select("spine > itemref")
            .mapNotNull { pagesById[it.attr("idref")]?.attr("href") }
            .any { href ->
                val text = epub.getInputStream(resolve(href))?.use { Jsoup.parse(it, null, "").body().text() }
                (text?.length ?: 0) > TEXT_PAGE_LENGTH
            }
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

    private companion object {
        const val TEXT_PAGE_LENGTH = 300
    }
}
