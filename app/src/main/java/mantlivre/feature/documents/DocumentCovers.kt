package mantlivre.feature.documents

import android.content.Context
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import logcat.LogPriority
import mihon.core.archive.archiveReader
import mihon.core.archive.epubReader
import mihon.core.archive.pdfReader
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.logcat
import tachiyomi.source.local.io.Format
import java.io.File
import java.io.InputStream

/** Covers of document works, kept in the app's own files since the folders may be read-only. */
@Inject
class DocumentCovers(
    private val context: Context,
) {

    private val directory get() = File(context.filesDir, "document_covers")

    /** Writes the cover of a file and returns its path, or null when the file has no picture to use. */
    fun update(fingerprint: String, format: Format): String? {
        return try {
            val cover = File(directory.apply { mkdirs() }, fingerprint.replace(':', '_') + ".jpg")
            val written = openCover(format)?.use { input ->
                cover.outputStream().use { input.copyTo(it) }
                true
            } ?: false
            cover.absolutePath.takeIf { written }
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Error writing the cover of $fingerprint" }
            null
        }
    }

    // The stream must outlive the reader, so the image is copied to memory first
    private fun openCover(format: Format): InputStream? {
        return when (format) {
            is Format.Pdf -> format.file.pdfReader(context).use { pdf ->
                if (pdf.pageCount > 0) pdf.getPageInputStream(0, COVER_WIDTH).readBytes() else null
            }
            is Format.Epub -> format.file.epubReader(context).use { reader ->
                val cover = EpubBook(reader).openCover()
                    ?: reader.getImagesFromPages().firstOrNull()?.let { reader.getInputStream(it) }
                cover?.use { it.readBytes() }
            }
            is Format.Archive -> format.file.archiveReader(context).use { reader ->
                val entry = reader.useEntries { entries ->
                    entries
                        .sortedWith { first, second -> first.name.compareToCaseInsensitiveNaturalOrder(second.name) }
                        .find { it.isFile && ImageUtil.isImage(it.name) { reader.getInputStream(it.name)!! } }
                }
                entry?.let { reader.getInputStream(it.name)?.use { stream -> stream.readBytes() } }
            }
            is Format.Directory -> null
        }?.inputStream()
    }

    private companion object {
        const val COVER_WIDTH = 600
    }
}
