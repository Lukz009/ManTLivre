package mantlivre.data

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlin.time.Clock

@Inject
@SingleIn(AppScope::class)
class WorkStateRepository(
    private val database: MantlivreDatabase,
) {
    private val queries get() = database.work_stateQueries

    fun subscribeAll(): Flow<Map<WorkKey, WorkState>> {
        return queries.getAll().asFlow().mapToList(Dispatchers.IO).map { rows -> rows.associate(::toEntry) }
    }

    fun subscribe(key: WorkKey): Flow<WorkState> {
        return queries.get(key.sourceId, key.url).asFlow().mapToOneOrNull(Dispatchers.IO).map { row ->
            row?.let { toEntry(it).second } ?: WorkState()
        }
    }

    suspend fun getAll(): Map<WorkKey, WorkState> = withContext(Dispatchers.IO) {
        queries.getAll().awaitAsList().associate(::toEntry)
    }

    suspend fun setReadingStatus(key: WorkKey, readingStatus: ReadingStatus?) {
        update(key) { it.copy(readingStatus = readingStatus) }
    }

    suspend fun setFavorite(key: WorkKey, favorite: Boolean) {
        update(key) { it.copy(favorite = favorite) }
    }

    /** Writes every state in one transaction, as a restore does. Empty states remove what was stored. */
    suspend fun putAll(states: Map<WorkKey, WorkState>): Unit = withContext(Dispatchers.IO) {
        queries.transaction {
            states.forEach { (key, state) -> write(key, state) }
        }
    }

    private suspend fun update(key: WorkKey, change: (WorkState) -> WorkState): Unit = withContext(Dispatchers.IO) {
        queries.transaction {
            val current = queries.get(key.sourceId, key.url).awaitAsOneOrNull()?.let { toEntry(it).second }
            write(key, change(current ?: WorkState()))
        }
    }

    // A state with nothing set is removed rather than stored, so the table only holds what the user chose
    private suspend fun write(key: WorkKey, state: WorkState) {
        if (state.isEmpty) {
            queries.delete(key.sourceId, key.url)
        } else {
            queries.upsert(
                sourceId = key.sourceId,
                url = key.url,
                readingStatus = state.readingStatus?.id?.toLong(),
                favorite = state.favorite,
                updatedAt = Clock.System.now().toEpochMilliseconds(),
            )
        }
    }

    private fun toEntry(row: Work_state): Pair<WorkKey, WorkState> {
        val state = WorkState(
            readingStatus = ReadingStatus.fromId(row.reading_status?.toInt()),
            favorite = row.favorite,
        )
        return WorkKey(row.source_id, row.url) to state
    }
}
