package eu.kanade.tachiyomi.data.backup

import eu.kanade.tachiyomi.data.backup.create.BackupOptions
import eu.kanade.tachiyomi.data.backup.create.creators.MangaBackupCreator
import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.data.backup.models.BackupCategory
import eu.kanade.tachiyomi.data.backup.models.BackupManga
import eu.kanade.tachiyomi.data.backup.models.toBackup
import eu.kanade.tachiyomi.data.backup.models.toSnapshot
import eu.kanade.tachiyomi.data.backup.restore.restorers.MangaRestorer
import eu.kanade.tachiyomi.source.model.UpdateStrategy
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import mantlivre.data.AnnotationKind
import mantlivre.data.DocumentAnnotation
import mantlivre.data.DocumentSnapshot
import mantlivre.data.ReadingStatus
import mantlivre.data.WorkKey
import mantlivre.data.WorkState
import mantlivre.data.WorkStateRepository
import okio.Buffer
import org.junit.jupiter.api.Test
import tachiyomi.domain.backup.model.RestoredHistory
import tachiyomi.domain.backup.model.RestoredManga
import tachiyomi.domain.backup.repository.RestoreRepository
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.category.repository.CategoryRepository
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.history.model.History
import tachiyomi.domain.history.repository.HistoryRepository
import tachiyomi.domain.manga.interactor.FetchInterval
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.domain.track.model.Track
import tachiyomi.domain.track.repository.TrackRepository
import kotlin.time.Instant

/**
 * Library data → backup creator → backup bytes → restorer, without a database. Guards the mapping on both sides,
 * which the fork will extend with fields of its own.
 */
class BackupRoundTripTest {

    private val parser = ProtoBuf

    private val reading = Category(id = 10L, name = "Reading", order = 0L, flags = 0L)
    private val done = Category(id = 11L, name = "Done", order = 1L, flags = 0L)

    private val manga = Manga.create().copy(
        id = 1L,
        source = 42L,
        url = "/manga/1",
        title = "Título com acento",
        artist = "Artist",
        author = "Author",
        description = "Description",
        genre = listOf("Action", "Drama"),
        status = 2L,
        thumbnailUrl = "https://example.org/cover.jpg",
        favoriteAt = Instant.fromEpochMilliseconds(1_700_000_000_123L),
        viewerFlags = 0x11L,
        chapterFlags = 0x6L,
        updateStrategy = UpdateStrategy.ONLY_FETCH_ONCE,
        initialized = true,
        notes = "Notes",
        memo = buildJsonObject { put("key", "value") },
    )

    private val readChapter = Chapter.create().copy(
        id = 100L,
        mangaId = manga.id,
        url = "/chapter/1",
        name = "Chapter 1",
        read = true,
        chapterNumber = 1.0,
        scanlator = "Group",
        dateFetch = Instant.fromEpochMilliseconds(1_700_000_001_000L),
        dateUpload = Instant.fromEpochMilliseconds(1_690_000_000_000L),
        sourceOrder = 1L,
    )
    private val bookmarkedChapter = Chapter.create().copy(
        id = 101L,
        mangaId = manga.id,
        url = "/chapter/2",
        name = "Chapter 2",
        bookmark = true,
        lastPageRead = 7,
        chapterNumber = 2.5,
        dateFetch = Instant.fromEpochMilliseconds(1_700_000_002_000L),
        sourceOrder = 0L,
    )

    private val history = History(
        id = 1000L,
        chapterId = readChapter.id,
        readAt = Instant.fromEpochMilliseconds(1_700_000_003_000L),
        readDuration = 90_000L,
    )

    // Points at a chapter that no longer exists, so the backup leaves it out
    private val orphanHistory = history.copy(id = 1001L, chapterId = 999L)

    private val track = Track(
        id = 5L,
        mangaId = manga.id,
        trackerId = 2L,
        remoteId = 77L,
        libraryId = 88L,
        title = "Tracked",
        lastChapterRead = 1.5,
        totalChapters = 12L,
        status = 1L,
        score = 8.5,
        remoteUrl = "https://example.org/track/77",
        startDate = Instant.fromEpochMilliseconds(1_690_000_000_000L),
        finishDate = null,
        private = true,
    )

    private val workKey = WorkKey(manga.source, manga.url)
    private val workState = WorkState(readingStatus = ReadingStatus.PAUSED, favorite = true)
    private val restoredWorkStates = slot<Map<WorkKey, WorkState>>()
    private val restoreWorkStateRepository = mockk<WorkStateRepository> {
        coEvery { putAll(capture(restoredWorkStates)) } returns Unit
    }

    @Test
    fun `library entry survives creating and restoring a backup`() = runTest {
        val restored = roundTrip(BackupOptions())

        restored.manga shouldBe manga.copy(id = -1L)
        restored.chapters.map { it.copy(id = -1L, mangaId = -1L) } shouldContainExactly listOf(
            readChapter.copy(id = -1L, mangaId = -1L),
            bookmarkedChapter.copy(id = -1L, mangaId = -1L),
        )
        restored.categoryIds shouldContainExactly listOf(reading.id, done.id)
        restored.history shouldContainExactly listOf(
            RestoredHistory(readChapter.url, history.readAt, history.readDuration),
        )
        restored.tracks shouldContainExactly listOf(track.copy(id = -1L, mangaId = -1L))
        restored.excludedScanlators shouldContainExactly listOf("Excluded group")
        restoredWorkStates.captured shouldBe mapOf(workKey to workState)
    }

    @Test
    fun `a backup without reading status leaves stored states alone`() = runTest {
        val restoreRepository = mockk<RestoreRepository> { coEvery { restoreManga(any(), any()) } returns Unit }
        val getCategories = mockk<GetCategories> { coEvery { await() } returns emptyList() }

        MangaRestorer(restoreRepository, getCategories, FetchInterval(mockk()), restoreWorkStateRepository)
            .restore(listOf(BackupManga(source = manga.source, url = manga.url)), emptyList())

        restoredWorkStates.captured shouldBe emptyMap()
    }

    @Test
    fun `options leave out what was not selected`() = runTest {
        val restored = roundTrip(BackupOptions(chapters = false, categories = false, tracking = false, history = false))

        restored.manga shouldBe manga.copy(id = -1L)
        restored.chapters shouldBe emptyList()
        restored.categoryIds shouldBe emptyList()
        restored.history shouldBe emptyList()
        restored.tracks shouldBe emptyList()
    }

    @Test
    fun `fields from a newer backup are skipped, and a stock backup reads with defaults`() {
        val extended = ExtendedManga(source = 42L, url = "/manga/1", title = "Title", extension = "fork data")

        val extendedBytes = parser.encodeToByteArray(ExtendedManga.serializer(), extended)
        val stock = parser.decodeFromByteArray(BackupManga.serializer(), extendedBytes)
        stock.source shouldBe extended.source
        stock.url shouldBe extended.url
        stock.title shouldBe extended.title

        val stockBytes = parser.encodeToByteArray(BackupManga.serializer(), stock)
        val readBack = parser.decodeFromByteArray(ExtendedManga.serializer(), stockBytes)
        readBack shouldBe extended.copy(extension = "")
    }

    @Test
    fun `document positions and annotations survive the backup's encoding`() {
        val document = DocumentSnapshot(
            fingerprint = "v1:10:abc",
            title = "Livro",
            author = "Autora",
            locator = "{\"href\":\"c2.xhtml\"}",
            progressUpdatedAt = 1_700_000_000_000L,
            annotations = listOf(
                DocumentAnnotation(
                    syncId = "0f8a",
                    fingerprint = "v1:10:abc",
                    kind = AnnotationKind.HIGHLIGHT,
                    locator = "{\"href\":\"c1.xhtml\"}",
                    progression = 0.25,
                    chapterTitle = "Capítulo 1",
                    selectedText = "Um trecho",
                    note = "Uma nota",
                    color = 0xFFF06292.toInt(),
                    createdAt = 1L,
                    updatedAt = 2L,
                ),
                DocumentAnnotation(
                    syncId = "77b1",
                    fingerprint = "v1:10:abc",
                    kind = AnnotationKind.BOOKMARK,
                    locator = "{}",
                    progression = 0.5,
                    chapterTitle = null,
                    selectedText = null,
                    note = null,
                    color = null,
                    createdAt = 3L,
                    updatedAt = 4L,
                    deletedAt = 5L,
                ),
            ),
        )

        val bytes = parser.encodeToByteArray(
            Backup.serializer(),
            Backup(backupManga = emptyList(), backupDocuments = listOf(document.toBackup())),
        )
        val decoded = parser.decodeFromByteArray(Backup.serializer(), bytes)

        decoded.backupDocuments.map { it.toSnapshot() } shouldContainExactly listOf(document)
        val stock = parser.encodeToByteArray(Backup.serializer(), Backup(backupManga = emptyList()))
        parser.decodeFromByteArray(Backup.serializer(), stock).backupDocuments shouldBe emptyList()
    }

    private suspend fun roundTrip(options: BackupOptions): RestoredManga {
        val bytes = Buffer().also { sink ->
            val writer = BackupWriter(sink, parser)
            creator().invoke(listOf(manga), options).toList().forEach(writer::writeEntry)
            writer.writeMetadata(Backup(emptyList(), backupCategories = listOf(reading, done).map(::toBackup)))
        }.readByteArray()

        val reader = BackupReader(Buffer().write(bytes), parser)
        val entries = buildList { while (reader.nextEntry()) add(reader.readEntry()) }
        val metadata = reader.readMetadata()

        val restoredEntries = slot<List<RestoredManga>>()
        val restoreRepository = mockk<RestoreRepository> {
            coEvery { restoreManga(capture(restoredEntries), any()) } returns Unit
        }
        val getCategories = mockk<GetCategories> { coEvery { await() } returns listOf(reading, done) }

        MangaRestorer(restoreRepository, getCategories, FetchInterval(mockk()), restoreWorkStateRepository)
            .restore(entries, metadata.backupCategories)

        return restoredEntries.captured.single()
    }

    private fun creator(): MangaBackupCreator {
        val ids = listOf(manga.id)
        return MangaBackupCreator(
            mangaRepository = mockk<MangaRepository> {
                coEvery { getExcludedScanlatorsByMangaIds(ids) } returns mapOf(manga.id to listOf("Excluded group"))
            },
            chapterRepository = mockk<ChapterRepository> {
                coEvery { getChaptersByMangaIds(ids) } returns mapOf(manga.id to listOf(readChapter, bookmarkedChapter))
            },
            categoryRepository = mockk<CategoryRepository> {
                coEvery { getCategoriesByMangaIds(ids) } returns mapOf(manga.id to listOf(reading, done))
            },
            historyRepository = mockk<HistoryRepository> {
                coEvery { getHistoryByMangaIds(ids) } returns mapOf(manga.id to listOf(history, orphanHistory))
            },
            trackRepository = mockk<TrackRepository> {
                coEvery { getTracksByMangaIds(ids) } returns mapOf(manga.id to listOf(track))
            },
            workStateRepository = mockk<WorkStateRepository> {
                coEvery { getAll() } returns mapOf(workKey to workState)
            },
        )
    }

    private fun toBackup(category: Category) = BackupCategory(name = category.name, order = category.order)

    /** Stands in for a newer build that adds a field this one doesn't know, from the fork range (1000 and up). */
    @Serializable
    private data class ExtendedManga(
        @ProtoNumber(1) val source: Long,
        @ProtoNumber(2) val url: String,
        @ProtoNumber(3) val title: String = "",
        @ProtoNumber(1999) val extension: String = "",
    )
}
