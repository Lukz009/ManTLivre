package mantlivre.data

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class DocumentBackupRepositoryTest {

    private class Device {
        val database = MantlivreDatabase(
            JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { MantlivreDatabase.Schema.synchronous().create(it) },
        )
        val annotations = AnnotationRepository(database)
        val progress = DocumentProgressRepository(database)
        val backup = DocumentBackupRepository(database, annotations)
    }

    private fun highlight(syncId: String, note: String? = null, updatedAt: Long = 1) = DocumentAnnotation(
        syncId = syncId,
        fingerprint = "v1:1:a",
        kind = AnnotationKind.HIGHLIGHT,
        locator = "{\"href\":\"c1.xhtml\"}",
        progression = 0.3,
        chapterTitle = "Capítulo 1",
        selectedText = "texto",
        note = note,
        color = 0xFF81C784.toInt(),
        createdAt = 1,
        updatedAt = updatedAt,
    )

    @Test
    fun `positions, annotations and titles move to another device`() = runTest {
        val phone = Device()
        phone.annotations.putDocument(AnnotatedDocument("v1:1:a", "Livro", "Autora", 7, 8), updatedAt = 1)
        phone.progress.put("v1:1:a", "{\"progression\":0.4}", updatedAt = 5)
        phone.progress.put("v1:1:b", "{\"progression\":0.9}", updatedAt = 6)
        phone.annotations.add(highlight("a", note = "nota"))

        val tablet = Device()
        tablet.backup.restore(phone.backup.snapshot(), restoredAt = 10)

        tablet.progress.get("v1:1:a") shouldBe "{\"progression\":0.4}"
        tablet.progress.get("v1:1:b") shouldBe "{\"progression\":0.9}"
        tablet.annotations.subscribeAll().first() shouldContainExactly listOf(highlight("a", note = "nota"))
        // The work and chapter ids belong to the phone's library
        tablet.annotations.subscribeDocuments().first() shouldContainExactly
            listOf(AnnotatedDocument("v1:1:a", "Livro", "Autora", null, null))
        tablet.annotations.search("nota") shouldBe setOf("a")
    }

    @Test
    fun `restoring an older backup keeps newer edits and positions`() = runTest {
        val device = Device()
        device.annotations.add(highlight("a", note = "antiga"))
        device.progress.put("v1:1:a", "old", updatedAt = 1)
        val oldBackup = device.backup.snapshot()

        device.annotations.setNote("a", "nova", updatedAt = 2)
        device.progress.put("v1:1:a", "new", updatedAt = 2)
        device.backup.restore(oldBackup, restoredAt = 3)

        device.annotations.subscribeAll().first().single().note shouldBe "nova"
        device.progress.get("v1:1:a") shouldBe "new"
    }

    @Test
    fun `an annotation deleted after the backup was made stays deleted, and one deleted in it is deleted`() =
        runTest {
            val device = Device()
            device.annotations.add(highlight("a"))
            device.annotations.add(highlight("b"))
            val backupWithBoth = device.backup.snapshot()
            device.annotations.delete("a", deletedAt = 5)
            device.backup.restore(backupWithBoth, restoredAt = 6)
            device.annotations.subscribeAll().first().map { it.syncId } shouldContainExactly listOf("b")

            val other = Device()
            other.annotations.add(highlight("b"))
            device.annotations.delete("b", deletedAt = 8)
            other.backup.restore(device.backup.snapshot(), restoredAt = 9)
            other.annotations.subscribeAll().first().shouldBeEmpty()
        }

    @Test
    fun `a document known on this device keeps the work it opens from`() = runTest {
        val device = Device()
        device.annotations.putDocument(AnnotatedDocument("v1:1:a", "Aqui", null, 1, 2), updatedAt = 1)

        val snapshot = DocumentSnapshot("v1:1:a", "De lá", "Outra", null, 0, listOf(highlight("a")))
        device.backup.restore(listOf(snapshot), restoredAt = 3)

        device.annotations.subscribeDocuments().first() shouldContainExactly
            listOf(AnnotatedDocument("v1:1:a", "Aqui", null, 1, 2))
    }
}
