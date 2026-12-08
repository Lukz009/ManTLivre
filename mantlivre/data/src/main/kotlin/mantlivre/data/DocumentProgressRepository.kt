package mantlivre.data

import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Stores the reading position of text documents opaquely, so this module needn't know the reader's format. */
@Inject
@SingleIn(AppScope::class)
class DocumentProgressRepository(
    private val database: MantlivreDatabase,
) {
    private val queries get() = database.document_progressQueries

    suspend fun get(fingerprint: String): String? = withContext(Dispatchers.IO) {
        queries.get(fingerprint).awaitAsOneOrNull()
    }

    suspend fun put(fingerprint: String, locator: String, updatedAt: Long): Unit = withContext(Dispatchers.IO) {
        queries.upsert(fingerprint = fingerprint, locator = locator, updatedAt = updatedAt)
    }
}
