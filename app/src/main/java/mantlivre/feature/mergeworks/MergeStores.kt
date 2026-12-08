package mantlivre.feature.mergeworks

import mantlivre.data.PageNotePlace
import tachiyomi.data.manga.LibraryMergeWriter
import tachiyomi.data.manga.StoredChapter
import tachiyomi.data.manga.StoredHistory
import tachiyomi.data.manga.StoredWork

/** A path in the local source: a work folder, then a file or folder in it. */
typealias LocalPath = List<String>

/** The local source's folder, as "Join works" moves files in it. */
interface LocalWorkFiles {
    /** The chapter files and folders of a work, as the local source lists them, or null when the folder is gone. */
    suspend fun listChapters(folder: String): List<MergeFile>?

    /** The name of the work's own cover image in its folder, if it has one. */
    suspend fun coverName(folder: String): String?

    suspend fun exists(path: LocalPath): Boolean

    suspend fun sameContent(a: LocalPath, b: LocalPath): Boolean

    /**
     * Moves the file or folder at [from] to [to], creating the folders above [to]. Returns true when the storage
     * couldn't move it and it was copied, checked and then removed from [from] instead.
     */
    suspend fun move(from: LocalPath, to: LocalPath): Boolean
}

/** The library database, where works, chapters, history and categories live. */
interface LibraryMergeStore {
    suspend fun getWork(mangaId: Long): StoredWork?

    suspend fun getChapter(chapterId: Long): StoredChapter?

    suspend fun getHistory(chapterId: Long): StoredHistory?

    suspend fun findWorkId(sourceId: Long, url: String): Long?

    /** Adds a local work back to the database, for an undo after the library forgot it; returns its new id. */
    suspend fun recreateWork(sourceId: Long, url: String, title: String): Long

    /** Runs [block] in one transaction: all of it is written, or none. */
    suspend fun transaction(block: suspend LibraryMergeWriter.() -> Unit)

    /** Lists the work's chapters again from its folder, as a refresh does. */
    suspend fun refreshChapters(mangaId: Long)
}

suspend fun LibraryMergeWriter.setWork(work: WorkSnapshot, url: String = work.url, title: String = work.title) {
    setWork(work.mangaId, url, title, work.author, work.description, work.cover, work.favoriteAt)
}

/** What the fork keeps per work in its own database. */
interface ForkMergeStore {
    suspend fun workStates(sourceId: Long, urls: Collection<String>): Map<String, StateSnapshot?>

    /** Writes each state; a null one is removed. */
    suspend fun putWorkStates(sourceId: Long, states: Map<String, StateSnapshot?>)

    /** Returns how many page notes moved. */
    suspend fun relocatePageNotes(
        sourceId: Long,
        fromMangaUrls: Collection<String>,
        placeOf: (chapterUrl: String) -> PageNotePlace?,
    ): Int

    /** Keeps the title the page notes of a work are shown under. */
    suspend fun putAnnotatedWork(sourceId: Long, url: String, title: String, author: String?, mangaId: Long)
}

interface MergeJournal {
    suspend fun create(state: Int, record: MergeRecord): Long

    suspend fun update(id: Long, state: Int, record: MergeRecord)

    suspend fun inStates(states: Collection<Int>): List<JournalEntry>

    suspend fun latest(): JournalEntry?
}

data class JournalEntry(val id: Long, val state: Int, val record: MergeRecord)
