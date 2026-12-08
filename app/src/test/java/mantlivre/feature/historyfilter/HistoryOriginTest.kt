package mantlivre.feature.historyfilter

import io.kotest.matchers.shouldBe
import mantlivre.feature.documents.DocumentSource
import org.junit.jupiter.api.Test
import tachiyomi.domain.history.model.HistoryWithRelations
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.source.local.LocalSource

class HistoryOriginTest {

    private val document = entry(id = 1, sourceId = DocumentSource.ID)
    private val local = entry(id = 2, sourceId = LocalSource.ID)
    private val extension = entry(id = 3, sourceId = 1234567890L)
    private val all = listOf(document, local, extension)

    @Test
    fun `classifies entries by their source`() {
        HistoryOrigin.of(DocumentSource.ID) shouldBe HistoryOrigin.DOCUMENTS
        HistoryOrigin.of(LocalSource.ID) shouldBe HistoryOrigin.LOCAL
        HistoryOrigin.of(1234567890L) shouldBe HistoryOrigin.EXTENSIONS
    }

    @Test
    fun `no selected origin keeps every entry`() {
        all.filterByOrigin(emptySet()) shouldBe all
    }

    @Test
    fun `keeps only the selected origins in order`() {
        all.filterByOrigin(setOf(HistoryOrigin.DOCUMENTS)) shouldBe listOf(document)
        all.filterByOrigin(setOf(HistoryOrigin.EXTENSIONS, HistoryOrigin.DOCUMENTS)) shouldBe
            listOf(document, extension)
        all.filterByOrigin(HistoryOrigin.entries.toSet()) shouldBe all
    }

    private fun entry(id: Long, sourceId: Long) = HistoryWithRelations(
        id = id,
        chapterId = id,
        mangaId = id,
        title = "Work $id",
        chapterNumber = 1.0,
        readAt = null,
        readDuration = 0,
        coverData = MangaCover(
            mangaId = id,
            sourceId = sourceId,
            isMangaFavorite = false,
            url = null,
            lastModified = null,
        ),
    )
}
