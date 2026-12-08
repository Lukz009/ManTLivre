package mantlivre.data

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class DocumentProgressRepositoryTest {

    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also {
        MantlivreDatabase.Schema.synchronous().create(it)
    }
    private val repository = DocumentProgressRepository(MantlivreDatabase(driver))

    @Test
    fun `a document without progress has none`() = runTest {
        repository.get("v1:1:a") shouldBe null
    }

    @Test
    fun `the last position replaces the earlier one`() = runTest {
        repository.put("v1:1:a", """{"progression":0.1}""", updatedAt = 1)
        repository.put("v1:1:a", """{"progression":0.5}""", updatedAt = 2)

        repository.get("v1:1:a") shouldBe """{"progression":0.5}"""
    }
}
