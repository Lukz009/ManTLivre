package mantlivre.feature.mergeworks

import mantlivre.feature.openfile.sameSeries

/** A local work as "Join works" sees it: its folder in the local source and the chapter files in it. */
data class MergeWork(
    val mangaId: Long,
    val folder: String,
    val title: String,
    val files: List<MergeFile>,
)

/** A chapter file or folder of a work; [chapterId] is null when the library hasn't listed it as a chapter yet. */
data class MergeFile(val name: String, val size: Long, val chapterId: Long?)

/** A file of another work that goes into the final folder, renamed to [toName] when its name is taken there. */
data class PlannedMove(val fromFolder: String, val fromName: String, val toName: String, val chapterId: Long?)

/** A file whose same content is already in the final folder; it isn't moved, and its progress joins the kept one. */
data class PlannedDuplicate(
    val fromFolder: String,
    val name: String,
    val chapterId: Long?,
    val keptName: String,
    val keptChapterId: Long?,
)

data class MergePlan(
    val target: MergeWork,
    val finalFolder: String,
    val others: List<MergeWork>,
    val moves: List<PlannedMove>,
    val duplicates: List<PlannedDuplicate>,
) {
    val renamesTargetFolder: Boolean get() = target.folder != finalFolder

    /** Files kept under another name because a different file already had theirs. */
    val renamed: List<PlannedMove> get() = moves.filter { it.fromName != it.toName }
}

/**
 * The work the others join: the one whose folder already has the final name, or else the one with the most
 * chapters, so the fewest files move.
 */
fun chooseTarget(works: List<MergeWork>, finalFolder: String): MergeWork {
    return works.firstOrNull { it.folder == finalFolder }
        ?: works.firstOrNull { sameSeries(it.folder, finalFolder) }
        ?: works.maxWith(compareBy<MergeWork> { it.files.size }.thenByDescending { it.mangaId })
}

/**
 * Plans moving every chapter file of [works] into [finalFolder], the target's folder after any rename. Names are
 * compared ignoring case, as on the storage most phones use. A file whose name is taken is a duplicate when
 * [sameContent] says both files hold the same bytes; otherwise it keeps both under a free name, so nothing is
 * dropped and alternative editions or translations stay.
 */
suspend fun planMerge(
    works: List<MergeWork>,
    target: MergeWork,
    finalFolder: String,
    sameContent: suspend (folderA: String, nameA: String, folderB: String, nameB: String) -> Boolean,
): MergePlan {
    require(works.size >= 2) { "Joining needs at least two works" }
    require(target in works) { "The target must be one of the works" }

    // Where the file holding a name in the final folder is now, to compare contents before anything moves
    data class Taken(val folder: String, val name: String, val finalName: String, val size: Long, val chapterId: Long?)

    val taken = target.files.associateTo(mutableMapOf()) {
        it.name.lowercase() to Taken(target.folder, it.name, it.name, it.size, it.chapterId)
    }
    val moves = mutableListOf<PlannedMove>()
    val duplicates = mutableListOf<PlannedDuplicate>()
    val others = works.filter { it != target }

    others.forEach { work ->
        work.files.forEach { file ->
            val clash = taken[file.name.lowercase()]
            when {
                clash == null -> {
                    moves += PlannedMove(work.folder, file.name, file.name, file.chapterId)
                    taken[file.name.lowercase()] = Taken(work.folder, file.name, file.name, file.size, file.chapterId)
                }
                clash.size == file.size && sameContent(clash.folder, clash.name, work.folder, file.name) ->
                    duplicates += PlannedDuplicate(
                        fromFolder = work.folder,
                        name = file.name,
                        chapterId = file.chapterId,
                        keptName = clash.finalName,
                        keptChapterId = clash.chapterId,
                    )
                else -> {
                    val freeName = freeName(file.name) { it.lowercase() in taken }
                    moves += PlannedMove(work.folder, file.name, freeName, file.chapterId)
                    taken[freeName.lowercase()] = Taken(work.folder, file.name, freeName, file.size, file.chapterId)
                }
            }
        }
    }
    return MergePlan(target, finalFolder, others, moves, duplicates)
}

/** Adds " (2)", " (3)"... before the extension until [isTaken] says the name is free. */
internal fun freeName(name: String, isTaken: (String) -> Boolean): String {
    val baseName = name.substringBeforeLast('.')
    val extension = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
    return generateSequence(2) { it + 1 }
        .map { "$baseName ($it)$extension" }
        .first { !isTaken(it) }
}

/** A chapter's progress and its history entry, as two copies of one file are merged. */
data class ChapterProgress(
    val read: Boolean,
    val bookmark: Boolean,
    val lastPageRead: Int,
    val readAt: Long?,
    val readDuration: Long,
)

/**
 * Merges the progress of two copies of the same chapter without losing either: read or starred if either was, the
 * page of the copy read last, the latest reading date and the time spent on both.
 */
fun mergeProgress(kept: ChapterProgress, duplicate: ChapterProgress): ChapterProgress {
    val duplicateReadLast = (duplicate.readAt ?: Long.MIN_VALUE) > (kept.readAt ?: Long.MIN_VALUE)
    return ChapterProgress(
        read = kept.read || duplicate.read,
        bookmark = kept.bookmark || duplicate.bookmark,
        lastPageRead = if (duplicateReadLast) duplicate.lastPageRead else kept.lastPageRead,
        readAt = listOfNotNull(kept.readAt, duplicate.readAt).maxOrNull(),
        readDuration = kept.readDuration + duplicate.readDuration,
    )
}
