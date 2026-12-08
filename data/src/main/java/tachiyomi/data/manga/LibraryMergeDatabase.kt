package tachiyomi.data.manga

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import dev.zacsweers.metro.Inject
import tachiyomi.data.Database
import kotlin.time.Instant

data class StoredWork(
    val id: Long,
    val sourceId: Long,
    val url: String,
    val title: String,
    val author: String?,
    val description: String?,
    val cover: String?,
    val favoriteAt: Long?,
    val categoryIds: List<Long>,
    val chapters: List<StoredChapter>,
)

data class StoredChapter(
    val id: Long,
    val mangaId: Long,
    val url: String,
    val read: Boolean,
    val bookmark: Boolean,
    val lastPageRead: Int,
)

data class StoredHistory(val mangaId: Long, val readAt: Long?, val readDuration: Long)

/** The writes of ManTLivre's "Join works", made inside one [LibraryMergeDatabase.transaction]. */
interface LibraryMergeWriter {
    /** Moves the chapter row, and its history, to another work: its id, read state and star stay. */
    suspend fun moveChapter(chapterId: Long, mangaId: Long, url: String)

    suspend fun setProgress(chapterId: Long, read: Boolean, bookmark: Boolean, lastPageRead: Int)

    /** Writes the chapter's history entry, or removes it when [readAt] is null and [keep] is false. */
    suspend fun putHistory(chapterId: Long, mangaId: Long, readAt: Long?, readDuration: Long, keep: Boolean)

    suspend fun setWork(
        mangaId: Long,
        url: String,
        title: String,
        author: String?,
        description: String?,
        cover: String?,
        favoriteAt: Long?,
    )

    suspend fun setCategories(mangaId: Long, categoryIds: List<Long>)
}

/** The library rows ManTLivre's "Join works" reads and moves between local works. */
@Inject
class LibraryMergeDatabase(private val database: Database) {
    private val queries get() = database.mantlivre_mergeQueries

    suspend fun getWork(mangaId: Long): StoredWork? {
        val work = queries.getWork(mangaId) { id, sourceId, url, title, author, description, cover, favoriteAt ->
            StoredWork(
                id = id,
                sourceId = sourceId,
                url = url,
                title = title,
                author = author,
                description = description,
                cover = cover,
                favoriteAt = favoriteAt?.toEpochMilliseconds(),
                categoryIds = emptyList(),
                chapters = emptyList(),
            )
        }.awaitAsOneOrNull() ?: return null
        val chapters = queries.getChapters(mangaId) { id, url, read, bookmark, lastPageRead ->
            StoredChapter(id, mangaId, url, read, bookmark, lastPageRead)
        }.awaitAsList()
        val categoryIds = queries.getCategoryIds(mangaId).awaitAsList()
        return work.copy(categoryIds = categoryIds, chapters = chapters)
    }

    suspend fun getChapter(chapterId: Long): StoredChapter? {
        return queries.getChapter(chapterId) { id, mangaId, url, read, bookmark, lastPageRead ->
            StoredChapter(id, mangaId, url, read, bookmark, lastPageRead)
        }.awaitAsOneOrNull()
    }

    suspend fun getHistory(chapterId: Long): StoredHistory? {
        return queries.getHistory(chapterId) { mangaId, readAt, readDuration ->
            StoredHistory(mangaId, readAt?.toEpochMilliseconds(), readDuration)
        }.awaitAsOneOrNull()
    }

    suspend fun findWorkId(sourceId: Long, url: String): Long? {
        return queries.getWorkIdByUrl(sourceId, url).awaitAsOneOrNull()
    }

    /** Runs [block] in one transaction: all of it is written, or none. */
    suspend fun transaction(block: suspend LibraryMergeWriter.() -> Unit) {
        database.transaction { writer.block() }
    }

    private val writer = object : LibraryMergeWriter {
        override suspend fun moveChapter(chapterId: Long, mangaId: Long, url: String) {
            queries.moveChapter(mangaId = mangaId, url = url, id = chapterId)
            queries.moveHistory(mangaId = mangaId, chapterId = chapterId)
        }

        override suspend fun setProgress(chapterId: Long, read: Boolean, bookmark: Boolean, lastPageRead: Int) {
            queries.setChapterProgress(
                read = read,
                bookmark = bookmark,
                lastPageRead = lastPageRead,
                id = chapterId,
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
                queries.deleteHistory(chapterId)
            } else {
                queries.putHistory(
                    mangaId = mangaId,
                    chapterId = chapterId,
                    readAt = readAt?.let(Instant::fromEpochMilliseconds),
                    readDuration = readDuration,
                )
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
            queries.setWork(
                url = url,
                title = title,
                author = author,
                description = description,
                cover = cover,
                favoriteAt = favoriteAt?.let(Instant::fromEpochMilliseconds),
                id = mangaId,
            )
        }

        override suspend fun setCategories(mangaId: Long, categoryIds: List<Long>) {
            database.manga_categoryQueries.deleteMangaCategoryByMangaId(mangaId)
            categoryIds.forEach { database.manga_categoryQueries.insert(mangaId, it) }
        }
    }
}
