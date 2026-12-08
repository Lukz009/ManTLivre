package mantlivre.feature.mergeworks

import mantlivre.data.PageNotePlace
import tachiyomi.data.manga.LibraryMergeWriter
import tachiyomi.data.manga.StoredChapter
import tachiyomi.data.manga.StoredHistory
import tachiyomi.data.manga.StoredWork

/** Files as path to content; folders exist while something is in them or they were created. */
class FakeFiles : LocalWorkFiles {
    val files = mutableMapOf<String, String>()
    val folders = mutableSetOf<String>()
    var failMoveOf: String? = null
    var moves = 0

    fun add(folder: String, name: String, content: String = "$folder/$name") {
        folders += folder
        files["$folder/$name"] = content
    }

    private fun key(path: LocalPath) = path.joinToString("/")

    override suspend fun listChapters(folder: String): List<MergeFile>? {
        if (folder !in folders) return null
        return files.keys
            .filter { it.startsWith("$folder/") && '/' !in it.removePrefix("$folder/") }
            .map { it.removePrefix("$folder/") }
            .filterNot { it.startsWith('.') || it.substringBeforeLast('.').equals("cover", ignoreCase = true) }
            .sorted()
            .map { MergeFile(it, files.getValue("$folder/$it").length.toLong(), chapterId = null) }
    }

    override suspend fun coverName(folder: String): String? {
        return files.keys.filter { it.startsWith("$folder/cover.") }.map { it.removePrefix("$folder/") }.firstOrNull()
    }

    override suspend fun exists(path: LocalPath): Boolean {
        val key = key(path)
        return key in files || key in folders || files.keys.any { it.startsWith("$key/") }
    }

    override suspend fun sameContent(a: LocalPath, b: LocalPath): Boolean = files[key(a)] == files[key(b)]

    override suspend fun move(from: LocalPath, to: LocalPath): Boolean {
        val source = key(from)
        val target = key(to)
        if (source == failMoveOf) error("Disk full")
        check(exists(from)) { "$source is missing" }
        check(!exists(to)) { "$target is taken" }
        moves++
        if (source in files) {
            files[target] = files.remove(source)!!
        } else {
            files.keys.filter { it.startsWith("$source/") }.forEach {
                files["$target/${it.removePrefix("$source/")}"] =
                    files.remove(it)!!
            }
            folders.filter { it == source || it.startsWith("$source/") }.forEach {
                folders -= it
                folders += target + it.removePrefix(source)
            }
        }
        return false
    }
}

class FakeLibrary : LibraryMergeStore {
    data class Work(
        val id: Long,
        val sourceId: Long,
        var url: String,
        var title: String,
        var author: String? = null,
        var description: String? = null,
        var cover: String? = null,
        var favoriteAt: Long? = 1,
        var categoryIds: List<Long> = emptyList(),
    )

    val works = mutableMapOf<Long, Work>()
    val chapters = mutableMapOf<Long, StoredChapter>()
    val history = mutableMapOf<Long, StoredHistory>()
    var failInTransaction = false
    val refreshed = mutableListOf<Long>()
    private var nextId = 1000L

    @IgnorableReturnValue
    fun work(id: Long, url: String, sourceId: Long = 0, title: String = url) =
        Work(id, sourceId, url, title).also { works[id] = it }

    fun chapter(id: Long, mangaId: Long, url: String, read: Boolean = false, bookmark: Boolean = false, page: Int = 0) {
        chapters[id] = StoredChapter(id, mangaId, url, read, bookmark, page)
    }

    override suspend fun getWork(mangaId: Long): StoredWork? {
        val work = works[mangaId] ?: return null
        return StoredWork(
            id = work.id,
            sourceId = work.sourceId,
            url = work.url,
            title = work.title,
            author = work.author,
            description = work.description,
            cover = work.cover,
            favoriteAt = work.favoriteAt,
            categoryIds = work.categoryIds,
            chapters = chapters.values.filter { it.mangaId == mangaId },
        )
    }

    override suspend fun getChapter(chapterId: Long) = chapters[chapterId]

    override suspend fun getHistory(chapterId: Long) = history[chapterId]

    override suspend fun findWorkId(sourceId: Long, url: String): Long? {
        return works.values.firstOrNull { it.sourceId == sourceId && it.url == url }?.id
    }

    override suspend fun recreateWork(sourceId: Long, url: String, title: String): Long {
        val id = nextId++
        works[id] = Work(id, sourceId, url, title, favoriteAt = null)
        return id
    }

    override suspend fun transaction(block: suspend LibraryMergeWriter.() -> Unit) {
        val savedWorks = works.mapValues { it.value.copy() }
        val savedChapters = chapters.toMap()
        val savedHistory = history.toMap()
        try {
            writer.block()
            if (failInTransaction) error("Database locked")
        } catch (e: Exception) {
            works.clear()
            works.putAll(savedWorks)
            chapters.clear()
            chapters.putAll(savedChapters)
            history.clear()
            history.putAll(savedHistory)
            throw e
        }
    }

    override suspend fun refreshChapters(mangaId: Long) {
        refreshed += mangaId
    }

    private val writer = object : LibraryMergeWriter {
        override suspend fun moveChapter(chapterId: Long, mangaId: Long, url: String) {
            chapters[chapterId] = chapters.getValue(chapterId).copy(mangaId = mangaId, url = url)
            history[chapterId]?.let { history[chapterId] = it.copy(mangaId = mangaId) }
        }

        override suspend fun setProgress(chapterId: Long, read: Boolean, bookmark: Boolean, lastPageRead: Int) {
            chapters[chapterId] = chapters.getValue(chapterId).copy(
                read = read,
                bookmark = bookmark,
                lastPageRead = lastPageRead,
            )
        }

        override suspend fun putHistory(
            chapterId: Long,
            mangaId: Long,
            readAt: Long?,
            readDuration: Long,
            keep: Boolean,
        ) {
            if (readAt == null && !keep) {
                history.remove(chapterId)
            } else {
                history[chapterId] = StoredHistory(mangaId, readAt, readDuration)
            }
        }

        override suspend fun setWork(
            mangaId: Long,
            url: String,
            title: String,
            author: String?,
            description: String?,
            cover: String?,
            favoriteAt: Long?,
        ) {
            val stored = works.getValue(mangaId)
            stored.url = url
            stored.title = title
            stored.author = author
            stored.description = description
            stored.cover = cover
            stored.favoriteAt = favoriteAt
        }

        override suspend fun setCategories(mangaId: Long, categoryIds: List<Long>) {
            works.getValue(mangaId).categoryIds = categoryIds
        }
    }
}

class FakeFork : ForkMergeStore {
    val states = mutableMapOf<String, StateSnapshot>()

    /** Page notes by id, at their work's URL and chapter URL. */
    val notes = mutableMapOf<String, Pair<String, String>>()
    val annotatedWorks = mutableListOf<String>()
    var fail = false

    override suspend fun workStates(sourceId: Long, urls: Collection<String>) = urls.associateWith { states[it] }

    override suspend fun putWorkStates(sourceId: Long, states: Map<String, StateSnapshot?>) {
        if (fail) error("Fork database locked")
        states.forEach { (url, state) -> if (state == null) this.states.remove(url) else this.states[url] = state }
    }

    override suspend fun relocatePageNotes(
        sourceId: Long,
        fromMangaUrls: Collection<String>,
        placeOf: (chapterUrl: String) -> PageNotePlace?,
    ): Int {
        if (fail) error("Fork database locked")
        var moved = 0
        notes.entries.filter { it.value.first in fromMangaUrls }.forEach { entry ->
            val place = placeOf(entry.value.second) ?: return@forEach
            entry.setValue(place.mangaUrl to place.chapterUrl)
            moved++
        }
        return moved
    }

    override suspend fun putAnnotatedWork(sourceId: Long, url: String, title: String, author: String?, mangaId: Long) {
        annotatedWorks += url
    }
}

class FakeJournal : MergeJournal {
    val entries = mutableListOf<JournalEntry>()

    /** Throws once when asked to write this state, as if the app died right then. */
    var crashOnState: Int? = null

    /** Throws once on this many-th update while files move. */
    var crashOnMovingUpdate: Int? = null
    private var movingUpdates = 0

    override suspend fun create(state: Int, record: MergeRecord): Long {
        val id = entries.size + 1L
        entries += JournalEntry(id, state, record)
        return id
    }

    override suspend fun update(id: Long, state: Int, record: MergeRecord) {
        if (state == crashOnState) {
            crashOnState = null
            throw Killed()
        }
        if (state == MergeState.MOVING_FILES && record.fileOps.isNotEmpty()) {
            movingUpdates++
            if (movingUpdates == crashOnMovingUpdate) {
                crashOnMovingUpdate = null
                throw Killed()
            }
        }
        entries[(id - 1).toInt()] = JournalEntry(id, state, record)
    }

    override suspend fun inStates(states: Collection<Int>) = entries.filter { it.state in states }

    override suspend fun latest() = entries.lastOrNull()
}

/** The app dying: an Error, so no catch for exceptions cleans up after it. */
class Killed : Error("Killed")
