package mihon.core.archive

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.InputStream

/**
 * Renders the pages of a PDF file as images, using the platform [PdfRenderer].
 *
 * [PdfRenderer] allows only one open page at a time and is not thread safe, so every access is
 * serialized on this instance. The renderer takes ownership of [fileDescriptor] and closes it.
 */
class PdfReader(fileDescriptor: ParcelFileDescriptor) : Closeable {

    private val renderer = PdfRenderer(fileDescriptor)

    private var closed = false

    val pageCount: Int
        get() = synchronized(this) { renderer.pageCount }

    /**
     * Renders the page at [index] and returns it encoded as JPEG.
     *
     * The page is scaled so its width is close to [targetWidth] pixels, never beyond
     * [MAX_SCALE] times its size in points, to keep text sharp without exhausting memory.
     */
    fun getPageInputStream(index: Int, targetWidth: Int = DEFAULT_TARGET_WIDTH): InputStream {
        val bytes = synchronized(this) {
            check(!closed) { "PdfReader is closed" }
            renderer.openPage(index).use { page ->
                val scale = (targetWidth.toFloat() / page.width).coerceIn(MIN_SCALE, MAX_SCALE)
                val width = (page.width * scale).toInt().coerceAtLeast(1)
                val height = (page.height * scale).toInt().coerceAtLeast(1)

                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                try {
                    // PDF pages are transparent by default; paint a white sheet like a viewer does.
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    ByteArrayOutputStream().use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                        out.toByteArray()
                    }
                } finally {
                    bitmap.recycle()
                }
            }
        }
        return ByteArrayInputStream(bytes)
    }

    override fun close() {
        synchronized(this) {
            if (closed) return
            closed = true
            renderer.close()
        }
    }

    private companion object {
        const val DEFAULT_TARGET_WIDTH = 1440
        const val MIN_SCALE = 0.5f
        const val MAX_SCALE = 4f
        const val JPEG_QUALITY = 92
    }
}
