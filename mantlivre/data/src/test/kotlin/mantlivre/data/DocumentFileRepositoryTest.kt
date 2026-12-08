package mantlivre.data

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class DocumentFileRepositoryTest {

    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also {
        MantlivreDatabase.Schema.synchronous().create(it)
    }
    private val repository = DocumentFileRepository(MantlivreDatabase(driver))

    private val book = DocumentFile(
        fingerprint = "v1:100:abc",
        uri = "content://tree/Books/book.epub",
        name = "book.epub",
        size = 100,
        lastModified = 1_000,
    )

    @Test
    fun `an unchanged file is found by uri, size and date`() = runTest {
        repository.recordSeen(book, seenAt = 1)

        repository.getUnchanged(book.uri, book.size, book.lastModified) shouldBe book
        repository.getUnchanged(book.uri, book.size, lastModified = 2_000) shouldBe null
    }

    @Test
    fun `a moved file keeps its fingerprint and takes the new place`() = runTest {
        repository.recordSeen(book, seenAt = 1)
        val moved = book.copy(uri = "content://tree/Archive/book.epub")

        repository.recordSeen(moved, seenAt = 2)

        repository.getAll() shouldBe listOf(moved)
    }

    @Test
    fun `files a scan didn't see are missing until found again`() = runTest {
        val other = book.copy(fingerprint = "v1:200:def", uri = "content://tree/Books/other.pdf", name = "other.pdf")
        repository.recordSeen(book, seenAt = 1)
        repository.recordSeen(other, seenAt = 1)

        repository.recordSeen(book, seenAt = 2)
        repository.markMissingNotSeenSince(seenAt = 2)

        repository.get(book.fingerprint)?.missing shouldBe false
        repository.get(other.fingerprint)?.missing shouldBe true

        repository.recordSeen(other, seenAt = 3)
        repository.get(other.fingerprint)?.missing shouldBe false
    }
}
