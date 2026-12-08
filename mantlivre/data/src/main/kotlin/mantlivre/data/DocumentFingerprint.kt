package mantlivre.data

import java.security.MessageDigest

/**
 * Identifies a file by its content rather than its place, so moving or renaming it keeps its work. Only the start
 * and the end are hashed, which keeps scanning large folders fast; edits in the middle of a file of the same size
 * go unnoticed, which is fine for telling books apart.
 */
object DocumentFingerprint {

    const val SAMPLE_SIZE = 64 * 1024

    /** [read] returns the bytes at an offset of the file, which is [size] bytes long. */
    fun of(size: Long, read: (offset: Long, length: Int) -> ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val headLength = minOf(size, SAMPLE_SIZE.toLong()).toInt()
        digest.update(read(0, headLength))

        val tailStart = maxOf(headLength.toLong(), size - SAMPLE_SIZE)
        if (tailStart < size) {
            digest.update(read(tailStart, (size - tailStart).toInt()))
        }

        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        return "$VERSION:$size:$hash"
    }

    private const val VERSION = "v1"
}
