package mantlivre.feature.documents

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import mantlivre.data.DocumentFingerprint
import java.nio.ByteBuffer

/** The [DocumentFingerprint] of the file at [uri], which is [size] bytes long. */
internal fun Context.documentFingerprintOf(uri: Uri, size: Long): String {
    val descriptor = contentResolver.openFileDescriptor(uri, "r") ?: error("Can't open $uri")
    return ParcelFileDescriptor.AutoCloseInputStream(descriptor).channel.use { channel ->
        DocumentFingerprint.of(size) { offset, length ->
            val buffer = ByteBuffer.allocate(length)
            channel.position(offset)
            var endReached = false
            while (buffer.hasRemaining() && !endReached) {
                endReached = channel.read(buffer) < 0
            }
            buffer.array()
        }
    }
}
