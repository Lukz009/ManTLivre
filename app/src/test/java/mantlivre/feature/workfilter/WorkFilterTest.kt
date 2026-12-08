package mantlivre.feature.workfilter

import io.kotest.matchers.shouldBe
import mantlivre.data.ReadingStatus
import mantlivre.data.WorkKey
import mantlivre.data.WorkState
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.TriState
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.Manga

class WorkFilterTest {

    private val unread = libraryManga(url = "/unread", readCount = 0)
    private val halfRead = libraryManga(url = "/half", readCount = 5)
    private val paused = libraryManga(url = "/paused", readCount = 5)

    private val states = mapOf(
        WorkKey(SOURCE_ID, "/paused") to WorkState(readingStatus = ReadingStatus.PAUSED, favorite = true),
    )

    @Test
    fun `no filter lets everything through`() {
        val filter = WorkFilter(states = states)

        filter.isActive shouldBe false
        listOf(unread, halfRead, paused).all(filter::matches) shouldBe true
    }

    @Test
    fun `included statuses use the automatic status when none was chosen`() {
        val filter = WorkFilter(
            readingStatusFilters = mapOf(ReadingStatus.READING to TriState.ENABLED_IS),
            states = states,
        )

        filter.matches(unread) shouldBe false
        filter.matches(halfRead) shouldBe true
        filter.matches(paused) shouldBe false
    }

    @Test
    fun `excluded statuses are left out`() {
        val filter = WorkFilter(
            readingStatusFilters = mapOf(ReadingStatus.PAUSED to TriState.ENABLED_NOT),
            states = states,
        )

        filter.matches(halfRead) shouldBe true
        filter.matches(paused) shouldBe false
    }

    @Test
    fun `favorite filter checks the stored favorite`() {
        val onlyFavorites = WorkFilter(favoriteFilter = TriState.ENABLED_IS, states = states)
        val noFavorites = WorkFilter(favoriteFilter = TriState.ENABLED_NOT, states = states)

        onlyFavorites.matches(paused) shouldBe true
        onlyFavorites.matches(halfRead) shouldBe false
        noFavorites.matches(halfRead) shouldBe true
    }

    private fun libraryManga(url: String, readCount: Long) = LibraryManga(
        manga = Manga.create().copy(source = SOURCE_ID, url = url),
        categories = emptyList(),
        totalChapters = 10,
        readCount = readCount,
        bookmarkCount = 0,
        latestUpload = null,
        chapterFetchedAt = null,
        lastRead = null,
    )

    private companion object {
        const val SOURCE_ID = 1L
    }
}
