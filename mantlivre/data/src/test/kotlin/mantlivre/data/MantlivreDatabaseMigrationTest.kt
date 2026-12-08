package mantlivre.data

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class MantlivreDatabaseMigrationTest {

    @Test
    fun `a version 1 database keeps its states and gains document files and progress`() = runTest {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        // The schema as first released, before document files
        driver.execute(
            null,
            """
            CREATE TABLE work_state(
                source_id INTEGER NOT NULL,
                url TEXT NOT NULL,
                reading_status INTEGER,
                favorite INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL,
                PRIMARY KEY(source_id, url)
            )
            """.trimIndent(),
            0,
        )
        driver.execute(null, "INSERT INTO work_state VALUES (1, '/work', 2, 1, 0)", 0)

        MantlivreDatabase.Schema.synchronous().migrate(driver, 1, MantlivreDatabase.Schema.version)

        val database = MantlivreDatabase(driver)
        WorkStateRepository(database).subscribe(WorkKey(1, "/work")).first() shouldBe
            WorkState(readingStatus = ReadingStatus.PAUSED, favorite = true)
        val file = DocumentFile("v1:1:a", "content://a", "a.pdf", size = 1, lastModified = 0)
        DocumentFileRepository(database).recordSeen(file, seenAt = 0)
        DocumentFileRepository(database).getAll() shouldBe listOf(file)
        DocumentProgressRepository(database).put("v1:1:a", "{}", updatedAt = 0)
        DocumentProgressRepository(database).get("v1:1:a") shouldBe "{}"
    }
}
