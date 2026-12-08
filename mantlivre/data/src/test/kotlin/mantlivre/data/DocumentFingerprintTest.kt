package mantlivre.data

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.Test
import kotlin.random.Random

class DocumentFingerprintTest {

    private fun fingerprintOf(bytes: ByteArray) = DocumentFingerprint.of(bytes.size.toLong()) { offset, length ->
        bytes.copyOfRange(offset.toInt(), offset.toInt() + length)
    }

    @Test
    fun `the same content gives the same fingerprint`() {
        val bytes = Random(1).nextBytes(300_000)

        fingerprintOf(bytes) shouldBe fingerprintOf(bytes.copyOf())
        fingerprintOf(bytes) shouldStartWith "v1:300000:"
    }

    @Test
    fun `a change at the start or the end gives another fingerprint`() {
        val bytes = Random(2).nextBytes(300_000)
        val editedStart = bytes.copyOf().also { it[10] = (it[10] + 1).toByte() }
        val editedEnd = bytes.copyOf().also { it[it.lastIndex] = (it[it.lastIndex] + 1).toByte() }

        fingerprintOf(editedStart) shouldNotBe fingerprintOf(bytes)
        fingerprintOf(editedEnd) shouldNotBe fingerprintOf(bytes)
    }

    @Test
    fun `small and empty files are read once, without overlap`() {
        val reads = mutableListOf<Pair<Long, Int>>()
        DocumentFingerprint.of(1_000) { offset, length ->
            reads += offset to length
            ByteArray(length)
        }
        DocumentFingerprint.of(0) { _, length -> ByteArray(length) }

        reads shouldBe listOf(0L to 1_000)
    }

    @Test
    fun `large files read the start and the last samples`() {
        val reads = mutableListOf<Pair<Long, Int>>()
        DocumentFingerprint.of(1_000_000) { offset, length ->
            reads += offset to length
            ByteArray(length)
        }

        val sample = DocumentFingerprint.SAMPLE_SIZE
        reads shouldBe listOf(0L to sample, (1_000_000L - sample) to sample)
    }
}
