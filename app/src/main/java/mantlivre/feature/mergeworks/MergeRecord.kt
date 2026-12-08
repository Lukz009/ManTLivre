package mantlivre.feature.mergeworks

import kotlinx.serialization.Serializable

/** Where a merge stands; stored in the journal, so the ids must never change. */
object MergeState {
    /** Files are being moved; on a restart they're moved back unless the library already took the merge. */
    const val MOVING_FILES = 1

    /** The library took the merge; the fork's statuses and page notes still have to follow. */
    const val APPLIED = 2
    const val COMPLETED = 3
    const val ROLLED_BACK = 4

    /** Being undone; undoing again from the start is safe, so a restart just finishes it. */
    const val UNDOING = 5
    const val UNDONE = 6

    val UNFINISHED = listOf(MOVING_FILES, APPLIED, UNDOING)
}

/** Everything needed to finish, roll back or undo one merge. Paths are folder and file names in the local source. */
@Serializable
data class MergeRecord(
    val sourceId: Long,
    val targetMangaId: Long,
    val finalFolder: String,
    val finalTitle: String,
    val finalAuthor: String?,
    val finalDescription: String?,
    /** Whether the target's cover was replaced, so the library looks it up again. */
    val coverChanged: Boolean,
    val works: List<WorkSnapshot>,
    val fileOps: List<FileOp>,
    val chapters: List<ChapterMove>,
    val duplicates: List<DuplicateMerge>,
    /** The fork's status and favorite of each work, by URL, before the merge; null where there was none. */
    val workStates: Map<String, StateSnapshot?>,
)

/** A work as it was before the merge, to put it back on undo. */
@Serializable
data class WorkSnapshot(
    val mangaId: Long,
    val url: String,
    val title: String,
    val author: String?,
    val description: String?,
    val cover: String?,
    val favoriteAt: Long?,
    val categoryIds: List<Long>,
)

@Serializable
data class FileOp(val from: List<String>, val to: List<String>, val done: Boolean = false)

@Serializable
data class ChapterMove(val chapterId: Long, val fromMangaId: Long, val fromUrl: String, val toUrl: String)

/** A duplicate copy left in the archived folder, and the progress both copies had before theirs was merged. */
@Serializable
data class DuplicateMerge(
    val chapterId: Long,
    val chapterUrl: String,
    val keptChapterId: Long,
    val keptChapterUrl: String,
    val before: ProgressSnapshot,
    val keptBefore: ProgressSnapshot,
)

@Serializable
data class ProgressSnapshot(
    val mangaId: Long,
    val read: Boolean,
    val bookmark: Boolean,
    val lastPageRead: Int,
    /** Null when the chapter had no history entry. */
    val readAt: Long?,
    val readDuration: Long,
    val hadHistory: Boolean,
)

@Serializable
data class StateSnapshot(val readingStatus: Int?, val favorite: Boolean)
