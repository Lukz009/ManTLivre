package mantlivre.feature.detection

import java.io.InputStream
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/** What a file is, judged by its content. */
sealed interface IdentifiedFormat {
    data object Pdf : IdentifiedFormat
    data object Epub : IdentifiedFormat

    /** An archive the comic reader opens with libarchive, whatever its pages turn out to be. */
    data class Archive(val container: Container) : IdentifiedFormat

    /** A format recognised but not read yet, named for the user. */
    data class Unsupported(val formatName: String) : IdentifiedFormat

    /** Nothing recognisable: damaged, empty or of a kind the app knows nothing about. */
    data object Unknown : IdentifiedFormat

    enum class Container(val extension: String) {
        ZIP("cbz"),
        RAR("cbr"),
        SEVEN_ZIP("cb7"),
        TAR("cbt"),
    }
}

/**
 * Tells formats apart by their signature and, for ZIP files, by the entries that open them, so a missing or wrong
 * extension doesn't decide which reader gets the file (`../docs/arquitetura/2026-12-08-deteccao-de-arquivos.md`).
 */
object FileIdentifier {

    /** How much of the start of a file [identify] needs. */
    const val HEADER_SIZE = 4096

    /** EPUB and office files name themselves in their first entries; comic archives are only skimmed this far. */
    private const val ZIP_ENTRIES_TO_READ = 8

    /**
     * Identifies a file from its first [HEADER_SIZE] bytes, or fewer when it's shorter. [openStream] opens it from
     * the start and is only used to look inside ZIP files.
     */
    fun identify(header: ByteArray, openStream: () -> InputStream): IdentifiedFormat = when {
        header.isEmpty() -> IdentifiedFormat.Unknown
        // PDF readers accept the signature anywhere in the first kilobyte
        header.indexOf(PDF, limit = 1024) >= 0 -> IdentifiedFormat.Pdf
        header.startsWith(ZIP) -> identifyZip(openStream)
        header.startsWith(RAR) -> IdentifiedFormat.Archive(IdentifiedFormat.Container.RAR)
        header.startsWith(SEVEN_ZIP) -> IdentifiedFormat.Archive(IdentifiedFormat.Container.SEVEN_ZIP)
        header.startsWith(TAR, offset = 257) -> IdentifiedFormat.Archive(IdentifiedFormat.Container.TAR)
        header.startsWith(MOBI, offset = 60) -> IdentifiedFormat.Unsupported("MOBI")
        header.startsWith(KINDLE_8, offset = 60) -> IdentifiedFormat.Unsupported("AZW3")
        header.startsWith(DJVU) -> IdentifiedFormat.Unsupported("DjVu")
        header.startsWith(CHM) -> IdentifiedFormat.Unsupported("CHM")
        header.startsWith(OLE) -> IdentifiedFormat.Unsupported("DOC")
        header.startsWith(RTF) -> IdentifiedFormat.Unsupported("RTF")
        header.startsWith(JPEG) -> IdentifiedFormat.Unsupported("JPEG")
        header.startsWith(PNG) -> IdentifiedFormat.Unsupported("PNG")
        header.startsWith(GIF) -> IdentifiedFormat.Unsupported("GIF")
        header.startsWith(RIFF) && header.startsWith(WEBP, offset = 8) -> IdentifiedFormat.Unsupported("WebP")
        else -> identifyText(header)
    }

    private fun identifyZip(openStream: () -> InputStream): IdentifiedFormat {
        val names = mutableListOf<String>()
        try {
            ZipInputStream(openStream()).use { zip ->
                while (names.size < ZIP_ENTRIES_TO_READ) {
                    val entry = zip.nextEntry ?: break
                    names += entry.name
                    // The EPUB and OpenDocument specs put this entry first, holding the media type
                    if (entry.name == "mimetype") {
                        val mediaType = zip.readUpTo(MEDIA_TYPE_MAX_LENGTH).decodeToString().trim()
                        identifyMediaType(mediaType)?.let { return it }
                    }
                }
            }
        } catch (e: ZipException) {
            // A local header that can't be read means a damaged file, unless some entries were read before it
            if (names.isEmpty()) return IdentifiedFormat.Unknown
        }

        return when {
            "META-INF/container.xml" in names -> IdentifiedFormat.Epub
            names.any { it.startsWith("word/") } -> IdentifiedFormat.Unsupported("DOCX")
            names.any { it.startsWith("xl/") } -> IdentifiedFormat.Unsupported("XLSX")
            names.any { it.startsWith("ppt/") } -> IdentifiedFormat.Unsupported("PPTX")
            names.isEmpty() -> IdentifiedFormat.Unknown
            else -> IdentifiedFormat.Archive(IdentifiedFormat.Container.ZIP)
        }
    }

    private fun identifyMediaType(mediaType: String): IdentifiedFormat? = when {
        mediaType == "application/epub+zip" -> IdentifiedFormat.Epub
        mediaType == "application/vnd.oasis.opendocument.text" -> IdentifiedFormat.Unsupported("ODT")
        mediaType.startsWith("application/vnd.oasis.opendocument.") -> IdentifiedFormat.Unsupported("OpenDocument")
        else -> null
    }

    /** UTF-8 text without control characters is a plain or XML text file. */
    private fun identifyText(header: ByteArray): IdentifiedFormat {
        val text = header.decodeToString()
        // A multi-byte character cut at the end of the header decodes to one replacement character
        val invalid = text.dropLast(1).any { it == '�' || (it.isISOControl() && it !in "\n\r\t\u000C") }
        return when {
            invalid -> IdentifiedFormat.Unknown
            "<FictionBook" in text -> IdentifiedFormat.Unsupported("FB2")
            else -> IdentifiedFormat.Unsupported("TXT")
        }
    }

    private const val MEDIA_TYPE_MAX_LENGTH = 128

    private val PDF = "%PDF-".toByteArray()
    private val ZIP = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
    private val RAR = "Rar!".toByteArray() + byteArrayOf(0x1A, 0x07)
    private val SEVEN_ZIP = byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C)
    private val TAR = "ustar".toByteArray()
    private val MOBI = "BOOKMOBI".toByteArray()
    private val KINDLE_8 = "BOOKKF8".toByteArray()
    private val DJVU = "AT&TFORM".toByteArray()
    private val CHM = "ITSF".toByteArray()
    private val OLE = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte())
    private val RTF = "{\\rtf".toByteArray()
    private val JPEG = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
    private val PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
    private val GIF = "GIF8".toByteArray()
    private val RIFF = "RIFF".toByteArray()
    private val WEBP = "WEBP".toByteArray()

    private fun ByteArray.startsWith(prefix: ByteArray, offset: Int = 0): Boolean {
        if (size < offset + prefix.size) return false
        return prefix.indices.all { this[offset + it] == prefix[it] }
    }

    private fun ByteArray.indexOf(needle: ByteArray, limit: Int): Int {
        val lastStart = minOf(size, limit) - needle.size
        return (0..lastStart).firstOrNull { startsWith(needle, offset = it) } ?: -1
    }
}

/** Up to [maxLength] bytes from the current position, fewer at the end of the stream. */
internal fun InputStream.readUpTo(maxLength: Int): ByteArray {
    val buffer = ByteArray(maxLength)
    var length = 0
    while (length < maxLength) {
        val read = read(buffer, length, maxLength - length)
        if (read < 0) break
        length += read
    }
    return buffer.copyOf(length)
}
