package mantlivre.data

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class WorkMergeRepositoryTest {

    private val database = MantlivreDatabase(
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { MantlivreDatabase.Schema.synchronous().create(it) },
    )
    private val repository = WorkMergeRepository(database)
    private val annotations = AnnotationRepository(database)

    @Test
    fun `the journal keeps each merge and finds those left in a state`() = runTest {
        val first = repository.create(state = 1, record = "{a}", createdAt = 10)
        val second = repository.create(state = 1, record = "{b}", createdAt = 20)
        repository.update(first, state = 4, record = "{a2}", updatedAt = 30)

        repository.getInStates(listOf(1, 2)).map { it.id } shouldBe listOf(second)
        repository.getLatest() shouldBe WorkMergeEntry(second, 1, "{b}", 20)
        repository.getInStates(listOf(4)).single().record shouldBe "{a2}"
    }

    @Test
    fun `page notes follow their chapters to the new work`() = runTest {
        val onVolume20 = pageNote("n1", PageNoteKey(0, "Vagabond - Volume 20", "Vagabond - Volume 20/v20.cbr", 3))
        val onOtherFile = pageNote("n2", PageNoteKey(0, "Vagabond - Volume 20", "Vagabond - Volume 20/extra.cbr", 0))
        val elsewhere = pageNote("n3", PageNoteKey(0, "Berserk", "Berserk/v1.cbz", 1))
        listOf(onVolume20, onOtherFile, elsewhere).forEach { annotations.add(it) }

        val moved = repository.relocatePageNotes(
            sourceId = 0,
            fromMangaUrls = listOf("Vagabond - Volume 20"),
            placeOf = { chapterUrl ->
                PageNotePlace("Vagabond", "Vagabond/v20.cbr").takeIf { chapterUrl.endsWith("v20.cbr") }
            },
            updatedAt = 99,
        )

        moved shouldBe 1
        val relocated = annotations.subscribeAll().first().associate { it.syncId to PageNoteKey.of(it) }
        relocated shouldBe mapOf(
            "n1" to PageNoteKey(0, "Vagabond", "Vagabond/v20.cbr", 3),
            "n2" to PageNoteKey(0, "Vagabond - Volume 20", "Vagabond - Volume 20/extra.cbr", 0),
            "n3" to PageNoteKey(0, "Berserk", "Berserk/v1.cbz", 1),
        )
        annotations.subscribeAll().first().filter { it.updatedAt == 99L }.map { it.syncId }
            .shouldContainExactlyInAnyOrder("n1")
    }

    @Test
    fun `a version 4 database gains the merge journal`() = runTest {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        MantlivreDatabase.Schema.synchronous().create(driver)
        driver.execute(null, "DROP TABLE work_merge", 0)

        MantlivreDatabase.Schema.synchronous().migrate(driver, 4, MantlivreDatabase.Schema.version)

        val migrated = WorkMergeRepository(MantlivreDatabase(driver))
        migrated.create(state = 1, record = "{}", createdAt = 1) shouldBe 1L
    }

    private fun pageNote(syncId: String, key: PageNoteKey) = DocumentAnnotation(
        syncId = syncId,
        fingerprint = key.fingerprint,
        kind = AnnotationKind.PAGE,
        locator = key.locator,
        progression = key.pageIndex.toDouble(),
        chapterTitle = null,
        selectedText = null,
        note = "nota",
        color = null,
        createdAt = 1,
        updatedAt = 1,
    )
}
