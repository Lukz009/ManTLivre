package mantlivre.data

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class AnnotationRepositoryTest {

    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also {
        MantlivreDatabase.Schema.synchronous().create(it)
    }
    private val repository = AnnotationRepository(MantlivreDatabase(driver))

    private fun highlight(
        syncId: String,
        text: String,
        fingerprint: String = "v1:1:a",
        progression: Double = 0.5,
        note: String? = null,
    ) = DocumentAnnotation(
        syncId = syncId,
        fingerprint = fingerprint,
        kind = AnnotationKind.HIGHLIGHT,
        locator = "{}",
        progression = progression,
        chapterTitle = "Capítulo 1",
        selectedText = text,
        note = note,
        color = 0xFFFFEB3B.toInt(),
        createdAt = 1,
        updatedAt = 1,
    )

    @Test
    fun `a document's annotations come in reading order`() = runTest {
        repository.add(highlight("b", "depois", progression = 0.8))
        repository.add(highlight("a", "antes", progression = 0.2))
        repository.add(highlight("c", "outro livro", fingerprint = "v1:1:b"))

        repository.subscribeForDocument("v1:1:a").first().map { it.syncId } shouldContainExactly listOf("a", "b")
    }

    @Test
    fun `a note and a color change are kept, and a blank note is removed`() = runTest {
        repository.add(highlight("a", "texto"))

        repository.setNote("a", "minha nota", updatedAt = 2)
        repository.setColor("a", 0xFF4CAF50.toInt(), updatedAt = 3)
        val changed = repository.subscribeForDocument("v1:1:a").first().single()
        changed.note shouldBe "minha nota"
        changed.color shouldBe 0xFF4CAF50.toInt()
        changed.updatedAt shouldBe 3

        repository.setNote("a", "  ", updatedAt = 4)
        repository.subscribeForDocument("v1:1:a").first().single().note shouldBe null
    }

    @Test
    fun `a deleted annotation is no longer listed or found`() = runTest {
        repository.add(highlight("a", "baleia branca"))

        repository.delete("a", deletedAt = 2)

        repository.subscribeAll().first().shouldBeEmpty()
        repository.search("baleia").shouldBeEmpty()
    }

    @Test
    fun `search finds words by their start, in text and notes, ignoring accents and case`() = runTest {
        repository.add(highlight("a", "A educação liberta"))
        repository.add(highlight("b", "Nada a ver", note = "Lembrar da Educação Física"))
        repository.add(highlight("c", "Outra coisa"))

        repository.search("educacao") shouldBe setOf("a", "b")
        repository.search("EDUC lib") shouldBe setOf("a")
        repository.search("   ").shouldBeEmpty()
    }

    @Test
    fun `search finds an edited note and no longer the old one`() = runTest {
        repository.add(highlight("a", "texto", note = "antiga"))

        repository.setNote("a", "nova", updatedAt = 2)

        repository.search("antiga").shouldBeEmpty()
        repository.search("nova") shouldBe setOf("a")
    }

    @Test
    fun `typed quotes and operators are searched as text`() = runTest {
        repository.add(highlight("a", "ele disse \"sim\" OR não"))

        repository.search("\"sim\" OR") shouldBe setOf("a")
        repository.search("NEAR(").shouldBeEmpty()
    }

    @Test
    fun `a document's title is replaced when opened again`() = runTest {
        repository.putDocument(AnnotatedDocument("v1:1:a", "Velho", null, 1, 2), updatedAt = 1)
        repository.putDocument(AnnotatedDocument("v1:1:a", "Novo", "Autora", 3, 4), updatedAt = 2)

        repository.subscribeDocuments().first() shouldContainExactly
            listOf(AnnotatedDocument("v1:1:a", "Novo", "Autora", 3, 4))
    }

    @Test
    fun `the typed text becomes quoted prefix terms`() {
        ftsQueryOf(" a  \"b\" ") shouldBe "\"a\"* \"\"\"b\"\"\"*"
        ftsQueryOf("") shouldBe null
    }
}
