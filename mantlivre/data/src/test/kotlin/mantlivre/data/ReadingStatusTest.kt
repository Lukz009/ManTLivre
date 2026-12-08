package mantlivre.data

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ReadingStatusTest {

    @Test
    fun `nothing read is not started`() {
        ReadingStatus.fromProgress(readCount = 0, totalCount = 0) shouldBe ReadingStatus.NOT_STARTED
        ReadingStatus.fromProgress(readCount = 0, totalCount = 12) shouldBe ReadingStatus.NOT_STARTED
    }

    @Test
    fun `some read is reading`() {
        ReadingStatus.fromProgress(readCount = 3, totalCount = 12) shouldBe ReadingStatus.READING
    }

    @Test
    fun `everything read is completed`() {
        ReadingStatus.fromProgress(readCount = 12, totalCount = 12) shouldBe ReadingStatus.COMPLETED
    }

    @Test
    fun `a chosen status wins over progress`() {
        val state = WorkState(readingStatus = ReadingStatus.PAUSED)

        state.effectiveStatus(readCount = 12, totalCount = 12) shouldBe ReadingStatus.PAUSED
        WorkState().effectiveStatus(readCount = 12, totalCount = 12) shouldBe ReadingStatus.COMPLETED
    }
}
