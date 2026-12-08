package mantlivre.feature.mergeworks

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mantlivre.data.PageNotePlace
import tachiyomi.core.common.util.system.logcat
import tachiyomi.data.manga.StoredChapter
import tachiyomi.data.manga.StoredWork

/** What to join and what the joined work is called; each detail comes from the work named, or the target's. */
data class MergeRequest(
    val mangaIds: List<Long>,
    val finalTitle: String,
    val authorFrom: Long? = null,
    val descriptionFrom: Long? = null,
    val coverFrom: Long? = null,
)

enum class MergeRefusal { TOO_FEW, NOT_LOCAL, MISSING, NAME_TAKEN, EMPTY_TITLE }

sealed interface MergePreparation {
    data class Ready(val works: List<StoredWork>, val plan: MergePlan) : MergePreparation
    data class Refused(val reason: MergeRefusal) : MergePreparation
}

sealed interface MergeResult {
    /** [joined] chapter files moved in; [forkPending] when statuses and page notes follow on the next launch. */
    data class Done(
        val targetMangaId: Long,
        val joined: Int,
        val duplicates: Int,
        val renamed: Int,
        val copied: Int,
        val forkPending: Boolean,
    ) : MergeResult

    data class Refused(val reason: MergeRefusal) : MergeResult
    data class Failed(val error: Throwable) : MergeResult
}

sealed interface UndoResult {
    data class Done(val restoredWorks: Int) : UndoResult
    data object Unavailable : UndoResult

    /** Files moved by the merge that are no longer where it put them, so it can't be put back safely. */
    data class Blocked(val missing: List<String>) : UndoResult
    data class Failed(val error: Throwable) : UndoResult
}

/**
 * Joins local works into one: their chapter files move into the target's folder and their chapter rows follow
 * under the same ids, so read state, stars and history stay with each chapter. Every step is written to the journal
 * first, so an interruption rolls back or finishes on the next [recover], and the last merge can be undone.
 *
 * Files move first, then the library takes the merge in one transaction; a failure before that commit moves the
 * files back. The fork's statuses and page notes follow after, and are retried by [recover] if that step fails.
 * Folders left without chapters are archived under [ARCHIVE_FOLDER], hidden from the local source, never deleted.
 */
class MergeLocalWorks(
    private val files: LocalWorkFiles,
    private val library: LibraryMergeStore,
    private val fork: ForkMergeStore,
    private val journal: MergeJournal,
    private val localSourceId: Long,
    private val folderNameOf: (String) -> String,
    private val now: () -> Long,
) {
    private val mutex = Mutex()

    suspend fun prepare(request: MergeRequest): MergePreparation {
        val ids = request.mangaIds.distinct()
        if (ids.size < 2) return MergePreparation.Refused(MergeRefusal.TOO_FEW)
        val finalFolder = folderNameOf(request.finalTitle.trim())
        if (request.finalTitle.isBlank() || finalFolder.isBlank()) {
            return MergePreparation.Refused(MergeRefusal.EMPTY_TITLE)
        }

        val works = ids.map { library.getWork(it) ?: return MergePreparation.Refused(MergeRefusal.MISSING) }
        if (works.any { it.sourceId != localSourceId }) return MergePreparation.Refused(MergeRefusal.NOT_LOCAL)

        val mergeWorks = works.map { work ->
            val listed = files.listChapters(work.url) ?: return MergePreparation.Refused(MergeRefusal.MISSING)
            val chapterIds = work.chapters.associate { it.url to it.id }
            MergeWork(
                mangaId = work.id,
                folder = work.url,
                title = work.title,
                files = listed.map { it.copy(chapterId = chapterIds["${work.url}/${it.name}"]) },
            )
        }

        val target = chooseTarget(mergeWorks, finalFolder)
        if (target.folder != finalFolder && isTakenByOther(finalFolder, works)) {
            return MergePreparation.Refused(MergeRefusal.NAME_TAKEN)
        }
        val plan = planMerge(mergeWorks, target, finalFolder) { folderA, nameA, folderB, nameB ->
            files.sameContent(listOf(folderA, nameA), listOf(folderB, nameB))
        }
        return MergePreparation.Ready(works, plan)
    }

    private suspend fun isTakenByOther(finalFolder: String, works: List<StoredWork>): Boolean {
        val selectedFolders = works.map { it.url.lowercase() }
        val folderTaken = files.exists(listOf(finalFolder)) && finalFolder.lowercase() !in selectedFolders
        val rowId = library.findWorkId(localSourceId, finalFolder)
        return folderTaken || (rowId != null && rowId !in works.map { it.id })
    }

    suspend fun merge(request: MergeRequest): MergeResult = mutex.withLock {
        // A merge outlives the screen that started it: once files move, it finishes or rolls back
        withContext(NonCancellable) {
            recoverLocked()
            when (val preparation = prepare(request)) {
                is MergePreparation.Refused -> MergeResult.Refused(preparation.reason)
                is MergePreparation.Ready -> run(request, preparation)
            }
        }
    }

    private suspend fun run(request: MergeRequest, preparation: MergePreparation.Ready): MergeResult {
        val plan = preparation.plan
        val works = preparation.works
        val target = works.first { it.id == plan.target.mangaId }
        val byId = works.associateBy { it.id }
        val finalFolder = plan.finalFolder

        val draft = MergeRecord(
            sourceId = localSourceId,
            targetMangaId = target.id,
            finalFolder = finalFolder,
            finalTitle = request.finalTitle.trim(),
            finalAuthor = (byId[request.authorFrom] ?: target).author,
            finalDescription = (byId[request.descriptionFrom] ?: target).description,
            coverChanged = false,
            works = works.map(::snapshotOf),
            fileOps = emptyList(),
            chapters = emptyList(),
            duplicates = emptyList(),
            workStates = fork.workStates(localSourceId, works.map { it.url } + finalFolder),
        )
        val id = journal.create(MergeState.MOVING_FILES, draft)
        val archive = listOf(ARCHIVE_FOLDER, id.toString())

        val coverOps = coverOps(byId[request.coverFrom], target, archive)
        val fileOps = buildList {
            addAll(coverOps)
            if (plan.renamesTargetFolder) add(FileOp(listOf(target.url), listOf(finalFolder)))
            plan.moves.forEach { add(FileOp(listOf(it.fromFolder, it.fromName), listOf(finalFolder, it.toName))) }
            plan.others.forEach { add(FileOp(listOf(it.folder), archive + it.folder)) }
        }
        var record = draft.copy(
            coverChanged = coverOps.isNotEmpty(),
            fileOps = fileOps,
            chapters = chapterMoves(plan, target),
            duplicates = duplicateMerges(plan, works),
        )
        journal.update(id, MergeState.MOVING_FILES, record)

        var copied = 0
        try {
            record.fileOps.indices.forEach { index ->
                if (files.move(record.fileOps[index].from, record.fileOps[index].to)) copied++
                record = record.withOp(index, done = true)
                journal.update(id, MergeState.MOVING_FILES, record)
            }
            applyLibrary(record)
        } catch (e: Exception) {
            rollBack(id, record)
            return MergeResult.Failed(e.unlessCancelled())
        }
        journal.update(id, MergeState.APPLIED, record)

        val forkDone = finishFork(id, record)
        refreshChapters(target.id)
        return MergeResult.Done(
            targetMangaId = target.id,
            joined = plan.moves.size,
            duplicates = plan.duplicates.size,
            renamed = plan.renamed.size,
            copied = copied,
            forkPending = !forkDone,
        )
    }

    /** Puts the chosen work's cover in the target's folder, keeping the target's old cover in the archive. */
    private suspend fun coverOps(coverWork: StoredWork?, target: StoredWork, archive: List<String>): List<FileOp> {
        if (coverWork == null || coverWork.id == target.id) return emptyList()
        val chosenCover = files.coverName(coverWork.url) ?: return emptyList()
        val targetCover = files.coverName(target.url)
        return listOfNotNull(
            targetCover?.let { FileOp(listOf(target.url, it), archive + listOf(COVER_FOLDER, it)) },
            FileOp(listOf(coverWork.url, chosenCover), listOf(target.url, chosenCover)),
        )
    }

    private fun chapterMoves(plan: MergePlan, target: StoredWork): List<ChapterMove> {
        val renamed = if (plan.renamesTargetFolder) {
            target.chapters.filter { it.url.startsWith("${target.url}/") }.map {
                val fileName = it.url.removePrefix("${target.url}/")
                ChapterMove(it.id, target.id, it.url, "${plan.finalFolder}/$fileName")
            }
        } else {
            emptyList()
        }
        val folderOwners = plan.others.associate { it.folder to it.mangaId }
        val moved = plan.moves.mapNotNull { move ->
            val chapterId = move.chapterId ?: return@mapNotNull null
            ChapterMove(
                chapterId = chapterId,
                fromMangaId = folderOwners.getValue(move.fromFolder),
                fromUrl = "${move.fromFolder}/${move.fromName}",
                toUrl = "${plan.finalFolder}/${move.toName}",
            )
        }
        return renamed + moved
    }

    private suspend fun duplicateMerges(plan: MergePlan, works: List<StoredWork>): List<DuplicateMerge> {
        val chapters = works.flatMap { it.chapters }.associateBy { it.id }
        return plan.duplicates.mapNotNull { duplicate ->
            val repeated = chapters[duplicate.chapterId ?: return@mapNotNull null] ?: return@mapNotNull null
            val kept = chapters[duplicate.keptChapterId ?: return@mapNotNull null] ?: return@mapNotNull null
            DuplicateMerge(
                chapterId = repeated.id,
                chapterUrl = repeated.url,
                keptChapterId = kept.id,
                keptChapterUrl = kept.url,
                before = progressOf(repeated),
                keptBefore = progressOf(kept),
            )
        }
    }

    private suspend fun progressOf(chapter: StoredChapter): ProgressSnapshot {
        val history = library.getHistory(chapter.id)
        return ProgressSnapshot(
            mangaId = chapter.mangaId,
            read = chapter.read,
            bookmark = chapter.bookmark,
            lastPageRead = chapter.lastPageRead,
            readAt = history?.readAt,
            readDuration = history?.readDuration ?: 0,
            hadHistory = history != null,
        )
    }

    private suspend fun applyLibrary(record: MergeRecord) {
        val target = record.works.first { it.mangaId == record.targetMangaId }
        library.transaction {
            record.chapters.forEach { moveChapter(it.chapterId, record.targetMangaId, it.toUrl) }
            record.duplicates.forEach { duplicate ->
                val merged = mergeProgress(duplicate.keptBefore.toProgress(), duplicate.before.toProgress())
                setProgress(duplicate.keptChapterId, merged.read, merged.bookmark, merged.lastPageRead)
                putHistory(
                    chapterId = duplicate.keptChapterId,
                    mangaId = record.targetMangaId,
                    readAt = merged.readAt,
                    readDuration = merged.readDuration,
                    keep = duplicate.keptBefore.hadHistory || duplicate.before.hadHistory,
                )
                // Its reading now counts on the kept copy, so the history doesn't list the chapter twice
                putHistory(duplicate.chapterId, duplicate.before.mangaId, null, 0, keep = false)
            }
            val coverMoved = record.coverChanged || record.finalFolder != target.url
            setWork(
                target.copy(
                    author = record.finalAuthor,
                    description = record.finalDescription,
                    // The library finds the cover again in the folder; the old path may be gone
                    cover = if (coverMoved) null else target.cover,
                    favoriteAt = target.favoriteAt ?: now(),
                ),
                url = record.finalFolder,
                title = record.finalTitle,
            )
            setCategories(record.targetMangaId, record.works.flatMap { it.categoryIds }.distinct())
            record.works.filter { it.mangaId != record.targetMangaId }.forEach { setWork(it.copy(favoriteAt = null)) }
        }
    }

    /** Moves the statuses and page notes to the joined work; false leaves it for [recover]. */
    private suspend fun finishFork(id: Long, record: MergeRecord): Boolean {
        return try {
            applyFork(record)
            journal.update(id, MergeState.COMPLETED, record)
            true
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e.unlessCancelled()) { "Statuses and page notes of merge $id will be retried" }
            false
        }
    }

    private suspend fun applyFork(record: MergeRecord) {
        val targetUrl = record.works.first { it.mangaId == record.targetMangaId }.url
        val states = record.workStates
        val kept = states[targetUrl] ?: record.works.firstNotNullOfOrNull { states[it.url] }
        if (kept != null) {
            fork.putWorkStates(
                record.sourceId,
                record.works.associate {
                    it.url to null
                } + (record.finalFolder to kept),
            )
        }

        val finalUrls = record.chapters.associate { it.fromUrl to it.toUrl }
        val places = finalUrls.mapValues { (_, toUrl) -> PageNotePlace(record.finalFolder, toUrl) } +
            record.duplicates.associate { duplicate ->
                val keptUrl = finalUrls[duplicate.keptChapterUrl] ?: duplicate.keptChapterUrl
                duplicate.chapterUrl to PageNotePlace(record.finalFolder, keptUrl)
            }
        val moved = fork.relocatePageNotes(record.sourceId, record.works.map { it.url }, places::get)
        if (moved > 0) {
            fork.putAnnotatedWork(
                sourceId = record.sourceId,
                url = record.finalFolder,
                title = record.finalTitle,
                author = record.finalAuthor,
                mangaId = record.targetMangaId,
            )
        }
    }

    /** Moves back every file the merge moved, newest first, and marks the merge rolled back. */
    private suspend fun rollBack(id: Long, record: MergeRecord) {
        var current = record
        try {
            current.fileOps.indices.reversed().forEach { index ->
                val op = current.fileOps[index]
                if (files.exists(op.to) && !files.exists(op.from)) {
                    val _ = files.move(op.to, op.from)
                }
                current = current.withOp(index, done = false)
                journal.update(id, MergeState.MOVING_FILES, current)
            }
            journal.update(id, MergeState.ROLLED_BACK, current)
        } catch (e: Exception) {
            // Left as moving files, so the next launch tries again
            logcat(LogPriority.ERROR, e.unlessCancelled()) { "Couldn't roll back merge $id" }
        }
    }

    /** Finishes or rolls back merges and undos an interruption left halfway. Safe to call at any time. */
    suspend fun recover() = mutex.withLock { withContext(NonCancellable) { recoverLocked() } }

    private suspend fun recoverLocked() {
        journal.inStates(MergeState.UNFINISHED).forEach { entry ->
            when (entry.state) {
                MergeState.MOVING_FILES -> if (libraryApplied(entry.record)) {
                    journal.update(entry.id, MergeState.APPLIED, entry.record)
                    val _ = finishFork(entry.id, entry.record)
                } else {
                    rollBack(entry.id, entry.record)
                }
                MergeState.APPLIED -> {
                    val _ = finishFork(entry.id, entry.record)
                }
                MergeState.UNDOING -> try {
                    val _ = runUndo(entry.id, entry.record)
                } catch (e: Exception) {
                    // Left as undoing, so the next launch tries again
                    logcat(LogPriority.ERROR, e) { "Couldn't finish undoing merge ${entry.id}" }
                }
            }
        }
    }

    /** Whether the library transaction committed before the interruption. */
    private suspend fun libraryApplied(record: MergeRecord): Boolean {
        record.chapters.firstOrNull()?.let { move ->
            val chapter = library.getChapter(move.chapterId)
            return chapter?.mangaId == record.targetMangaId && chapter.url == move.toUrl
        }
        val target = library.getWork(record.targetMangaId) ?: return false
        val others = record.works.filter { it.mangaId != record.targetMangaId }
        return target.url == record.finalFolder &&
            target.title == record.finalTitle &&
            others.all { library.getWork(it.mangaId)?.favoriteAt == null }
    }

    /** The title of the last merge when it can still be undone. */
    suspend fun undoableTitle(): String? {
        val latest = journal.latest()?.takeIf { it.state == MergeState.COMPLETED } ?: return null
        return latest.record.finalTitle.takeIf { missingFiles(latest.record).isEmpty() }
    }

    private suspend fun missingFiles(record: MergeRecord): List<String> {
        return record.fileOps.filterNot { files.exists(it.to) }.map { it.to.joinToString("/") }
    }

    /**
     * Puts the works of the last merge back as they were: files, chapters, history, categories, details, statuses
     * and page notes. What was read since stays, since progress lives on each chapter. Only the last merge, and only
     * while every file it moved is still where it put it.
     */
    suspend fun undoLast(): UndoResult = mutex.withLock {
        withContext(NonCancellable) {
            recoverLocked()
            val latest = journal.latest()
            if (latest == null || latest.state != MergeState.COMPLETED) return@withContext UndoResult.Unavailable
            val missing = missingFiles(latest.record)
            if (missing.isNotEmpty()) return@withContext UndoResult.Blocked(missing)

            journal.update(latest.id, MergeState.UNDOING, latest.record)
            try {
                UndoResult.Done(runUndo(latest.id, latest.record))
            } catch (e: Exception) {
                UndoResult.Failed(e.unlessCancelled())
            }
        }
    }

    /** Undoes [record]; every step puts things to a known state, so running it again after an interruption is safe. */
    private suspend fun runUndo(id: Long, record: MergeRecord): Int {
        val ids = record.works.associate { work ->
            val currentId = library.getWork(work.mangaId)?.id
                ?: library.findWorkId(record.sourceId, work.url)
                ?: library.recreateWork(record.sourceId, work.url, work.title)
            work.mangaId to currentId
        }
        library.transaction {
            record.chapters.forEach { moveChapter(it.chapterId, ids.getValue(it.fromMangaId), it.fromUrl) }
            record.duplicates.forEach { duplicate ->
                val before = duplicate.before
                setProgress(duplicate.chapterId, before.read, before.bookmark, before.lastPageRead)
                putHistory(
                    chapterId = duplicate.chapterId,
                    mangaId = ids[before.mangaId] ?: before.mangaId,
                    readAt = before.readAt,
                    readDuration = before.readDuration,
                    keep = before.hadHistory,
                )
            }
            record.works.forEach { work ->
                val restored = work.copy(mangaId = ids.getValue(work.mangaId))
                setWork(restored)
                setCategories(restored.mangaId, work.categoryIds)
            }
        }

        val urlsById = record.works.associate { it.mangaId to it.url }
        val places = record.chapters.associate { move ->
            move.toUrl to PageNotePlace(urlsById.getValue(move.fromMangaId), move.fromUrl)
        }
        val originalUrls = record.works.map { it.url }
        val _ = fork.relocatePageNotes(record.sourceId, (originalUrls + record.finalFolder).distinct(), places::get)
        val states = record.workStates.filterKeys { it in originalUrls }.toMutableMap()
        if (record.finalFolder !in originalUrls) states[record.finalFolder] = null
        fork.putWorkStates(record.sourceId, states)

        var current = record
        current.fileOps.indices.reversed().forEach { index ->
            val op = current.fileOps[index]
            if (files.exists(op.to) && !files.exists(op.from)) {
                val _ = files.move(op.to, op.from)
            }
            current = current.withOp(index, done = false)
            journal.update(id, MergeState.UNDOING, current)
        }
        journal.update(id, MergeState.UNDONE, current)

        ids.values.forEach { refreshChapters(it) }
        return record.works.size
    }

    /** The library picks the folders up on its next refresh anyway, so a failure here is only logged. */
    private suspend fun refreshChapters(mangaId: Long) {
        try {
            library.refreshChapters(mangaId)
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e.unlessCancelled()) { "Couldn't refresh the chapters of work $mangaId" }
        }
    }

    private fun Exception.unlessCancelled(): Exception {
        if (this is CancellationException) throw this
        return this
    }

    companion object {
        /** Hidden from the local source by the leading dot. */
        const val ARCHIVE_FOLDER = ".mantlivre-merged"
        private const val COVER_FOLDER = "replaced-cover"
    }
}

private fun snapshotOf(work: StoredWork) = WorkSnapshot(
    mangaId = work.id,
    url = work.url,
    title = work.title,
    author = work.author,
    description = work.description,
    cover = work.cover,
    favoriteAt = work.favoriteAt,
    categoryIds = work.categoryIds,
)

private fun ProgressSnapshot.toProgress() = ChapterProgress(read, bookmark, lastPageRead, readAt, readDuration)

private fun MergeRecord.withOp(index: Int, done: Boolean): MergeRecord {
    return copy(fileOps = fileOps.mapIndexed { i, op -> if (i == index) op.copy(done = done) else op })
}
