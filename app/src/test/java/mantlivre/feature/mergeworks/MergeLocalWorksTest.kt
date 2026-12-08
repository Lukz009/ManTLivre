package mantlivre.feature.mergeworks

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.maps.shouldContainKey
import io.kotest.matchers.maps.shouldNotContainKey
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import tachiyomi.data.manga.StoredChapter
import tachiyomi.data.manga.StoredHistory

class MergeLocalWorksTest {

    private val files = FakeFiles()
    private val library = FakeLibrary()
    private val fork = FakeFork()
    private val journal = FakeJournal()
    private var clock = 5_000L
    private val engine = MergeLocalWorks(
        files = files,
        library = library,
        fork = fork,
        journal = journal,
        localSourceId = 0,
        folderNameOf = { it.replace('/', '_') },
        now = { clock },
    )

    private val vol20 = "Vagabond - Volume 20 - Takehiko Inoue"

    /** Vagabond with volumes 1 and 2 (id 1), and volume 20 imported as a work of its own (id 2). */
    private fun vagabond() {
        library.work(1, "Vagabond").categoryIds = listOf(10)
        files.add("Vagabond", "Vagabond v01.cbz")
        files.add("Vagabond", "Vagabond v02.cbz")
        files.add("Vagabond", "cover.jpg", "cover A")
        library.chapter(11, 1, "Vagabond/Vagabond v01.cbz", read = true)
        library.chapter(12, 1, "Vagabond/Vagabond v02.cbz", page = 7)
        library.history[11] = StoredHistory(1, readAt = 100, readDuration = 60)

        library.work(2, vol20).apply {
            categoryIds = listOf(20)
            author = "Takehiko Inoue"
        }
        files.add(vol20, "$vol20.cbr")
        files.add(vol20, "cover.jpg", "cover B")
        library.chapter(21, 2, "$vol20/$vol20.cbr", bookmark = true, page = 3)
        library.history[21] = StoredHistory(2, readAt = 300, readDuration = 30)
    }

    private suspend fun join(vararg ids: Long, title: String = "Vagabond", coverFrom: Long? = null): MergeResult {
        return engine.merge(MergeRequest(ids.toList(), title, authorFrom = 2, coverFrom = coverFrom))
    }

    @Test
    fun `joins a volume into its series keeping every chapter's progress and history`() = runTest {
        vagabond()

        val result = join(1, 2)

        result shouldBe MergeResult.Done(1, joined = 1, duplicates = 0, renamed = 0, copied = 0, forkPending = false)
        files.files shouldContainKey "Vagabond/$vol20.cbr"
        // The emptied folder is archived, never deleted, with its cover
        files.files shouldContainKey "${MergeLocalWorks.ARCHIVE_FOLDER}/1/$vol20/cover.jpg"
        files.folders.contains(vol20) shouldBe false

        library.chapters.getValue(21) shouldBe StoredChapter(21, 1, "Vagabond/$vol20.cbr", false, true, 3)
        library.chapters.getValue(11).read shouldBe true
        library.chapters.getValue(12).lastPageRead shouldBe 7
        library.history.getValue(21) shouldBe StoredHistory(1, 300, 30)
        library.history.getValue(11) shouldBe StoredHistory(1, 100, 60)

        library.works.getValue(2).favoriteAt shouldBe null
        library.works.getValue(1).apply {
            favoriteAt shouldBe 1
            author shouldBe "Takehiko Inoue"
            categoryIds shouldContainExactlyInAnyOrder listOf(10, 20)
        }
        journal.entries.single().state shouldBe MergeState.COMPLETED
        library.refreshed shouldBe listOf(1L)
    }

    @Test
    fun `joins several differently named works under a new name`() = runTest {
        vagabond()
        library.work(3, "Vagabond Vol. 21")
        files.add("Vagabond Vol. 21", "Vagabond Vol. 21.cbz")
        library.chapter(31, 3, "Vagabond Vol. 21/Vagabond Vol. 21.cbz")
        files.add("Vagabond Vol. 21", "Extra - Sketches.cbz")

        val result = join(2, 3, 1, title = "Vagabond (Edição Definitiva)")

        result.shouldBeInstanceOf<MergeResult.Done>().apply {
            targetMangaId shouldBe 1
            joined shouldBe 3
        }
        val final = "Vagabond (Edição Definitiva)"
        files.listChapters(final)!!.map { it.name } shouldContainExactlyInAnyOrder listOf(
            "Vagabond v01.cbz",
            "Vagabond v02.cbz",
            "$vol20.cbr",
            "Vagabond Vol. 21.cbz",
            "Extra - Sketches.cbz",
        )
        library.works.getValue(1).url shouldBe final
        library.works.getValue(1).title shouldBe final
        // The target's own chapters follow its renamed folder
        library.chapters.getValue(11).url shouldBe "$final/Vagabond v01.cbz"
        library.chapters.getValue(31).url shouldBe "$final/Vagabond Vol. 21.cbz"
        library.works.getValue(3).favoriteAt shouldBe null
    }

    @Test
    fun `keeps one copy of a repeated file and both of a name clash`() = runTest {
        vagabond()
        // The same volume 1 again, read further, and a different file under volume 2's name
        files.add(vol20, "Vagabond v01.cbz", "Vagabond/Vagabond v01.cbz")
        library.chapter(22, 2, "$vol20/Vagabond v01.cbz", page = 40, bookmark = true)
        library.history[22] = StoredHistory(2, readAt = 900, readDuration = 15)
        files.add(vol20, "Vagabond v02.cbz", "another edition")

        val result = join(1, 2)

        result.shouldBeInstanceOf<MergeResult.Done>().apply {
            duplicates shouldBe 1
            renamed shouldBe 1
        }
        files.files shouldContainKey "Vagabond/Vagabond v02 (2).cbz"
        files.files["Vagabond/Vagabond v02.cbz"] shouldBe "Vagabond/Vagabond v02.cbz"
        // The repeated copy stays in the archive, untouched
        files.files shouldContainKey "${MergeLocalWorks.ARCHIVE_FOLDER}/1/$vol20/Vagabond v01.cbz"
        // Its progress joins the kept copy: still read, starred, and read last at 900
        library.chapters.getValue(11).apply {
            read shouldBe true
            bookmark shouldBe true
        }
        library.history.getValue(11) shouldBe StoredHistory(1, 900, 75)
        library.history shouldNotContainKey 22L
    }

    @Test
    fun `moves statuses and page notes to the joined work`() = runTest {
        vagabond()
        fork.states[vol20] = StateSnapshot(readingStatus = 1, favorite = true)
        fork.notes["n1"] = vol20 to "$vol20/$vol20.cbr"
        fork.notes["n2"] = "Vagabond" to "Vagabond/Vagabond v01.cbz"

        join(1, 2).shouldBeInstanceOf<MergeResult.Done>()

        fork.states shouldBe mapOf("Vagabond" to StateSnapshot(1, true))
        fork.notes["n1"] shouldBe ("Vagabond" to "Vagabond/$vol20.cbr")
        fork.notes["n2"] shouldBe ("Vagabond" to "Vagabond/Vagabond v01.cbz")
        fork.annotatedWorks shouldBe listOf("Vagabond")
    }

    @Test
    fun `the target keeps its own status over the joined ones`() = runTest {
        vagabond()
        fork.states["Vagabond"] = StateSnapshot(readingStatus = 3, favorite = false)
        fork.states[vol20] = StateSnapshot(readingStatus = 1, favorite = true)

        join(1, 2).shouldBeInstanceOf<MergeResult.Done>()

        fork.states shouldBe mapOf("Vagabond" to StateSnapshot(3, false))
    }

    @Test
    fun `takes the cover chosen from another work and archives the old one`() = runTest {
        vagabond()
        library.works.getValue(1).cover = "content://old-cover"

        join(1, 2, coverFrom = 2).shouldBeInstanceOf<MergeResult.Done>()

        files.files["Vagabond/cover.jpg"] shouldBe "cover B"
        files.files shouldContainKey "${MergeLocalWorks.ARCHIVE_FOLDER}/1/replaced-cover/cover.jpg"
        library.works.getValue(1).cover shouldBe null
    }

    @Test
    fun `a file that fails to move puts everything back`() = runTest {
        vagabond()
        library.work(3, "Vagabond Vol. 21")
        files.add("Vagabond Vol. 21", "v21.cbz")
        val before = files.files.toMap()
        files.failMoveOf = "Vagabond Vol. 21/v21.cbz"

        val result = join(1, 2, 3)

        result.shouldBeInstanceOf<MergeResult.Failed>()
        files.files shouldBe before
        library.chapters.getValue(21).mangaId shouldBe 2
        library.works.getValue(2).favoriteAt shouldBe 1
        journal.entries.single().state shouldBe MergeState.ROLLED_BACK
    }

    @Test
    fun `a database failure puts the files back and changes nothing`() = runTest {
        vagabond()
        val before = files.files.toMap()
        library.failInTransaction = true

        join(1, 2).shouldBeInstanceOf<MergeResult.Failed>()

        files.files shouldBe before
        library.chapters.getValue(21).url shouldBe "$vol20/$vol20.cbr"
        library.works.getValue(1).categoryIds shouldBe listOf(10)
        journal.entries.single().state shouldBe MergeState.ROLLED_BACK
    }

    @Test
    fun `an interruption while files move is rolled back on the next launch`() = runTest {
        vagabond()
        library.work(3, "Vagabond Vol. 21")
        files.add("Vagabond Vol. 21", "v21.cbz")
        val before = files.files.toMap()
        journal.crashOnMovingUpdate = 3

        shouldThrow<Killed> { join(1, 2, 3) }
        engine.recover()

        files.files shouldBe before
        library.chapters.getValue(21).mangaId shouldBe 2
        journal.entries.single().state shouldBe MergeState.ROLLED_BACK
    }

    @Test
    fun `an interruption after the library took the merge finishes on the next launch`() = runTest {
        vagabond()
        fork.notes["n1"] = vol20 to "$vol20/$vol20.cbr"
        journal.crashOnState = MergeState.APPLIED

        shouldThrow<Killed> { join(1, 2) }
        engine.recover()

        library.chapters.getValue(21).mangaId shouldBe 1
        fork.notes["n1"] shouldBe ("Vagabond" to "Vagabond/$vol20.cbr")
        journal.entries.single().state shouldBe MergeState.COMPLETED
    }

    @Test
    fun `statuses and notes that fail to follow are retried later`() = runTest {
        vagabond()
        fork.states[vol20] = StateSnapshot(readingStatus = 1, favorite = false)
        fork.fail = true

        join(1, 2).shouldBeInstanceOf<MergeResult.Done>().forkPending shouldBe true
        journal.entries.single().state shouldBe MergeState.APPLIED

        fork.fail = false
        engine.recover()

        fork.states shouldBe mapOf("Vagabond" to StateSnapshot(1, false))
        journal.entries.single().state shouldBe MergeState.COMPLETED
    }

    @Test
    fun `undo puts the works back and keeps what was read since`() = runTest {
        vagabond()
        fork.states[vol20] = StateSnapshot(readingStatus = 1, favorite = true)
        fork.notes["n1"] = vol20 to "$vol20/$vol20.cbr"
        val filesBefore = files.files.toMap()
        join(1, 2).shouldBeInstanceOf<MergeResult.Done>()
        // Reading after the merge
        library.chapters[21] = library.chapters.getValue(21).copy(read = true)
        fork.notes["n2"] = "Vagabond" to "Vagabond/$vol20.cbr"

        engine.undoableTitle() shouldBe "Vagabond"
        engine.undoLast() shouldBe UndoResult.Done(restoredWorks = 2)

        files.files shouldBe filesBefore
        library.chapters.getValue(21).apply {
            mangaId shouldBe 2
            url shouldBe "$vol20/$vol20.cbr"
            read shouldBe true
        }
        library.history.getValue(21).mangaId shouldBe 2
        library.works.getValue(2).favoriteAt shouldBe 1
        library.works.getValue(1).author shouldBe null
        library.works.getValue(1).categoryIds shouldBe listOf(10)
        fork.states shouldBe mapOf(vol20 to StateSnapshot(1, true))
        fork.notes["n1"] shouldBe (vol20 to "$vol20/$vol20.cbr")
        fork.notes["n2"] shouldBe (vol20 to "$vol20/$vol20.cbr")
        journal.entries.single().state shouldBe MergeState.UNDONE
        engine.undoableTitle() shouldBe null
    }

    @Test
    fun `undo brings back a duplicate's own progress`() = runTest {
        vagabond()
        files.add(vol20, "Vagabond v01.cbz", "Vagabond/Vagabond v01.cbz")
        library.chapter(22, 2, "$vol20/Vagabond v01.cbz", page = 40)
        library.history[22] = StoredHistory(2, readAt = 900, readDuration = 15)
        join(1, 2).shouldBeInstanceOf<MergeResult.Done>()

        engine.undoLast().shouldBeInstanceOf<UndoResult.Done>()

        library.chapters.getValue(22).lastPageRead shouldBe 40
        library.history.getValue(22) shouldBe StoredHistory(2, 900, 15)
    }

    @Test
    fun `undo recreates a work the library forgot`() = runTest {
        vagabond()
        join(1, 2).shouldBeInstanceOf<MergeResult.Done>()
        library.works.remove(2)

        engine.undoLast().shouldBeInstanceOf<UndoResult.Done>()

        val recreated = library.works.values.single { it.url == vol20 }
        library.chapters.getValue(21).mangaId shouldBe recreated.id
        recreated.favoriteAt shouldBe 1
    }

    @Test
    fun `undo is refused once a moved file is gone`() = runTest {
        vagabond()
        join(1, 2).shouldBeInstanceOf<MergeResult.Done>()
        files.files.remove("Vagabond/$vol20.cbr")

        engine.undoableTitle() shouldBe null
        engine.undoLast() shouldBe UndoResult.Blocked(listOf("Vagabond/$vol20.cbr"))
        library.chapters.getValue(21).mangaId shouldBe 1
    }

    @Test
    fun `an interrupted undo finishes on the next launch`() = runTest {
        vagabond()
        val filesBefore = files.files.toMap()
        join(1, 2).shouldBeInstanceOf<MergeResult.Done>()
        journal.crashOnState = MergeState.UNDONE

        shouldThrow<Killed> { engine.undoLast() }
        engine.recover()

        files.files shouldBe filesBefore
        library.chapters.getValue(21).mangaId shouldBe 2
        journal.entries.single().state shouldBe MergeState.UNDONE
    }

    @Test
    fun `refuses what it can't join safely`() = runTest {
        vagabond()
        library.work(3, "/manga/123", sourceId = 99)
        library.work(4, "Berserk")
        files.folders += "Berserk"
        files.folders += "Vagabond Deluxe"

        join(1).shouldBe(MergeResult.Refused(MergeRefusal.TOO_FEW))
        join(1, 3).shouldBe(MergeResult.Refused(MergeRefusal.NOT_LOCAL))
        join(1, 77).shouldBe(MergeResult.Refused(MergeRefusal.MISSING))
        join(1, 2, title = "  ").shouldBe(MergeResult.Refused(MergeRefusal.EMPTY_TITLE))
        // Another work's folder already has that name
        join(1, 2, title = "Vagabond Deluxe").shouldBe(MergeResult.Refused(MergeRefusal.NAME_TAKEN))
        journal.entries shouldBe emptyList()
    }

    @Test
    fun `chapters without a number and specials join like the others`() = runTest {
        vagabond()
        files.add(vol20, "Vagabond - Omake.cbz")
        library.chapter(23, 2, "$vol20/Vagabond - Omake.cbz")
        files.add(vol20, "Sketchbook.pdf")

        join(1, 2).shouldBeInstanceOf<MergeResult.Done>().joined shouldBe 3

        library.chapters.getValue(23).url shouldBe "Vagabond/Vagabond - Omake.cbz"
        files.files shouldContainKey "Vagabond/Sketchbook.pdf"
    }

    @Test
    fun `joins large works in a large library`() = runTest {
        repeat(300) { index ->
            val id = 100L + index
            library.work(id, "Other $index")
            files.add("Other $index", "c1.cbz")
        }
        library.work(1, "Big")
        library.work(2, "Big 2")
        repeat(600) { index ->
            files.add("Big", "Big c$index.cbz")
            library.chapter(10_000L + index, 1, "Big/Big c$index.cbz", read = index % 2 == 0)
            files.add("Big 2", "Big 2 c$index.cbz")
            library.chapter(20_000L + index, 2, "Big 2/Big 2 c$index.cbz", page = index)
        }

        join(1, 2, title = "Big").shouldBeInstanceOf<MergeResult.Done>().joined shouldBe 600

        library.chapters.values.count { it.mangaId == 1L } shouldBe 1200
        library.chapters.getValue(20_599).lastPageRead shouldBe 599
        library.chapters.getValue(10_000).read shouldBe true
        files.listChapters("Other 7")!!.size shouldBe 1
    }
}
