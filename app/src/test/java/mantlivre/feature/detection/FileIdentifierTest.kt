package mantlivre.feature.detection

import io.kotest.matchers.shouldBe
import mantlivre.feature.detection.IdentifiedFormat.Container
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FileIdentifierTest {

    private fun identify(bytes: ByteArray): IdentifiedFormat {
        return FileIdentifier.identify(bytes.copyOf(minOf(bytes.size, FileIdentifier.HEADER_SIZE))) {
            bytes.inputStream()
        }
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, content) ->
                val entry = ZipEntry(name)
                // EPUBs store the mimetype entry uncompressed, which needs its size and checksum up front
                if (name == "mimetype") {
                    entry.method = ZipEntry.STORED
                    entry.size = content.size.toLong()
                    entry.crc = CRC32().apply { update(content) }.value
                }
                zip.putNextEntry(entry)
                zip.write(content)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private val image = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + ByteArray(64)
    private val containerXml = "<container/>".toByteArray()

    @Test
    fun `a pdf is found by its signature, even after a few junk bytes`() {
        identify("%PDF-1.7\n%âãÏÓ".toByteArray()) shouldBe IdentifiedFormat.Pdf
        identify(ByteArray(100) { 0x20 } + "%PDF-1.4".toByteArray()) shouldBe IdentifiedFormat.Pdf
    }

    @Test
    fun `an epub is a zip whose first entry names its media type`() {
        val epub = zip("mimetype" to "application/epub+zip".toByteArray(), "META-INF/container.xml" to containerXml)

        identify(epub) shouldBe IdentifiedFormat.Epub
    }

    @Test
    fun `an epub without the mimetype entry is still found by its container`() {
        val epub = zip("META-INF/container.xml" to containerXml, "OEBPS/content.opf" to "<package/>".toByteArray())

        identify(epub) shouldBe IdentifiedFormat.Epub
    }

    @Test
    fun `a zip of pictures is a comic archive`() {
        val cbz = zip("001.jpg" to image, "002.jpg" to image, "ComicInfo.xml" to "<ComicInfo/>".toByteArray())

        identify(cbz) shouldBe IdentifiedFormat.Archive(Container.ZIP)
    }

    @Test
    fun `office files are zips too, recognised and named`() {
        identify(zip("[Content_Types].xml" to ByteArray(4), "word/document.xml" to ByteArray(4))) shouldBe
            IdentifiedFormat.Unsupported("DOCX")
        identify(zip("mimetype" to "application/vnd.oasis.opendocument.text".toByteArray())) shouldBe
            IdentifiedFormat.Unsupported("ODT")
    }

    @Test
    fun `other archives are found by their signatures`() {
        identify("Rar!".toByteArray() + byteArrayOf(0x1A, 0x07, 0x00) + ByteArray(32)) shouldBe
            IdentifiedFormat.Archive(Container.RAR)
        identify("Rar!".toByteArray() + byteArrayOf(0x1A, 0x07, 0x01, 0x00) + ByteArray(32)) shouldBe
            IdentifiedFormat.Archive(Container.RAR)
        identify(byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C) + ByteArray(32)) shouldBe
            IdentifiedFormat.Archive(Container.SEVEN_ZIP)

        val tar = ByteArray(512).also { "ustar".toByteArray().copyInto(it, destinationOffset = 257) }
        identify(tar) shouldBe IdentifiedFormat.Archive(Container.TAR)
    }

    @Test
    fun `ebook and document formats that can't be read yet are named`() {
        val mobi = ByteArray(128).also { "BOOKMOBI".toByteArray().copyInto(it, destinationOffset = 60) }
        identify(mobi) shouldBe IdentifiedFormat.Unsupported("MOBI")
        identify("AT&TFORM".toByteArray() + ByteArray(16)) shouldBe IdentifiedFormat.Unsupported("DjVu")
        identify("""<?xml version="1.0"?><FictionBook xmlns="">""".toByteArray()) shouldBe
            IdentifiedFormat.Unsupported("FB2")
        identify("Era uma vez, numa cidade pequena…\n".toByteArray()) shouldBe IdentifiedFormat.Unsupported("TXT")
        identify(image) shouldBe IdentifiedFormat.Unsupported("JPEG")
    }

    @Test
    fun `the extension plays no part`() {
        // The same bytes, whatever the file would be called
        val epub = zip("mimetype" to "application/epub+zip".toByteArray())

        identify(epub) shouldBe IdentifiedFormat.Epub
    }

    @Test
    fun `empty, damaged and unknown files are unknown`() {
        identify(ByteArray(0)) shouldBe IdentifiedFormat.Unknown
        identify(byteArrayOf(0x50, 0x4B, 0x03, 0x04) + ByteArray(4) { 0x7F }) shouldBe IdentifiedFormat.Unknown
        identify(ByteArray(256) { (it * 37).toByte() }) shouldBe IdentifiedFormat.Unknown
    }

    @Test
    fun `a text cut in the middle of a character is still text`() {
        val text = "ação ".repeat(1000).toByteArray()

        identify(text) shouldBe IdentifiedFormat.Unsupported("TXT")
    }
}
