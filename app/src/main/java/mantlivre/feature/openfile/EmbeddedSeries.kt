package mantlivre.feature.openfile

import android.content.Context
import android.net.Uri
import logcat.LogPriority
import mantlivre.feature.detection.IdentifiedFormat
import mihon.core.archive.ArchiveReader
import mihon.core.archive.EpubReader
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.parser.Parser
import tachiyomi.core.common.util.system.logcat
import tachiyomi.core.metadata.comicinfo.COMIC_INFO_FILE

/**
 * The series an EPUB names in its package (EPUB 3 `belongs-to-collection`, then Calibre's `calibre:series`), as
 * e-readers such as KOReader group books, or null when it names none.
 */
fun seriesFromPackage(packageDocument: Document): String? {
    val collection = packageDocument.select("meta[property=belongs-to-collection]").firstOrNull { meta ->
        val collectionType = meta.id().takeIf { it.isNotEmpty() }?.let { id ->
            packageDocument.select("meta[refines=\"#$id\"][property=collection-type]").text().trim()
        }
        // A collection without a type is most often a series; "set" groups unrelated books
        collectionType.isNullOrEmpty() || collectionType == "series"
    }
    val calibre = packageDocument.selectFirst("meta[name=\"calibre:series\"]")?.attr("content")
    return (collection?.text() ?: calibre)?.trim()?.takeIf { it.isNotEmpty() }
}

/** The series a comic's `ComicInfo.xml` names, or null when it names none. */
fun seriesFromComicInfo(comicInfo: Document): String? {
    return comicInfo.selectFirst("ComicInfo > Series")?.text()?.trim()?.takeIf { it.isNotEmpty() }
}

/**
 * The series the file at [uri] names inside it, which says more than its file name. Null when it names none or
 * can't be read here, in which case the file name decides.
 */
fun Context.readEmbeddedSeries(uri: Uri, identified: IdentifiedFormat): String? {
    if (identified !is IdentifiedFormat.Epub && identified !is IdentifiedFormat.Archive) return null
    return try {
        val descriptor = contentResolver.openFileDescriptor(uri, "r") ?: return null
        descriptor.use { ArchiveReader(it) }.use { reader ->
            when (identified) {
                is IdentifiedFormat.Epub -> {
                    val epub = EpubReader(reader)
                    seriesFromPackage(epub.getPackageDocument(epub.getPackageHref()))
                }
                else -> reader.getInputStream(COMIC_INFO_FILE)
                    ?.use { Jsoup.parse(it, null, "", Parser.xmlParser()) }
                    ?.let(::seriesFromComicInfo)
            }
        }
    } catch (e: Exception) {
        // Providers that hand out pipes can't be mapped into memory
        logcat(LogPriority.WARN, e) { "Could not read the series inside $uri" }
        null
    }
}
