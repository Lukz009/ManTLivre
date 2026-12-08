package mantlivre.data

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class WorkStateRepositoryTest {

    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also {
        MantlivreDatabase.Schema.synchronous().create(it)
    }
    private val repository = WorkStateRepository(MantlivreDatabase(driver))

    private val work = WorkKey(sourceId = 0L, url = "Obra")
    private val otherWork = WorkKey(sourceId = 42L, url = "/manga/1")

    @Test
    fun `a work nobody touched has an empty state`() = runTest {
        repository.subscribe(work).first() shouldBe WorkState()
        repository.getAll() shouldBe emptyMap()
    }

    @Test
    fun `status and favorite are kept apart`() = runTest {
        repository.setReadingStatus(work, ReadingStatus.PAUSED)
        repository.setFavorite(work, true)
        repository.setFavorite(otherWork, true)

        repository.getAll() shouldBe mapOf(
            work to WorkState(ReadingStatus.PAUSED, favorite = true),
            otherWork to WorkState(favorite = true),
        )

        repository.setReadingStatus(work, null)
        repository.subscribe(work).first() shouldBe WorkState(favorite = true)
    }

    @Test
    fun `clearing everything removes the row`() = runTest {
        repository.setReadingStatus(work, ReadingStatus.READING)
        repository.setReadingStatus(work, null)

        repository.getAll() shouldBe emptyMap()
        driver.executeQuery(null, "SELECT COUNT(*) FROM work_state", { cursor ->
            cursor.next()
            QueryResult.Value(cursor.getLong(0))
        }, 0).value shouldBe 0L
    }

    @Test
    fun `putAll overwrites and removes in one go`() = runTest {
        repository.setFavorite(work, true)

        repository.putAll(
            mapOf(
                work to WorkState(),
                otherWork to WorkState(ReadingStatus.COMPLETED),
            ),
        )

        repository.getAll() shouldBe mapOf(otherWork to WorkState(ReadingStatus.COMPLETED))
    }

    @Test
    fun `every status survives storage`() = runTest {
        ReadingStatus.entries.forEachIndexed { index, status ->
            repository.setReadingStatus(WorkKey(1L, "/$index"), status)
        }

        repository.getAll().values.map { it.readingStatus } shouldBe ReadingStatus.entries
    }

    @Test
    fun `status ids are stable`() {
        ReadingStatus.entries.map { it.id } shouldBe listOf(0, 1, 2, 3, 4)
        ReadingStatus.fromId(null) shouldBe null
        ReadingStatus.fromId(99) shouldBe null
    }
}
