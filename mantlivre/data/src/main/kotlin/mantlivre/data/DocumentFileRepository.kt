package mantlivre.data

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOneOrNull
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Inject
@SingleIn(AppScope::class)
class DocumentFileRepository(
    private val database: MantlivreDatabase,
) {
    private val queries get() = database.document_fileQueries

    suspend fun get(fingerprint: String): DocumentFile? = withContext(Dispatchers.IO) {
        queries.get(fingerprint).awaitAsOneOrNull()?.let(::toDocumentFile)
    }

    fun subscribe(fingerprint: String): Flow<DocumentFile?> {
        return queries.get(fingerprint).asFlow().mapToOneOrNull(Dispatchers.IO).map { it?.let(::toDocumentFile) }
    }

    suspend fun getAll(): List<DocumentFile> = withContext(Dispatchers.IO) {
        queries.getAll().awaitAsList().map(::toDocumentFile)
    }

    /** The fingerprint stored for this file if it hasn't changed since, so it needn't be hashed again. */
    suspend fun getUnchanged(uri: String, size: Long, lastModified: Long): DocumentFile? = withContext(Dispatchers.IO) {
        queries.getUnchanged(uri, size, lastModified).awaitAsOneOrNull()?.let(::toDocumentFile)
    }

    /** Stores what a scan found, clearing [DocumentFile.missing]. */
    suspend fun recordSeen(file: DocumentFile, seenAt: Long): Unit = withContext(Dispatchers.IO) {
        queries.upsert(
            fingerprint = file.fingerprint,
            uri = file.uri,
            name = file.name,
            size = file.size,
            lastModified = file.lastModified,
            seenAt = seenAt,
        )
    }

    /** Marks every file a scan started at [seenAt] didn't find. */
    suspend fun markMissingNotSeenSince(seenAt: Long): Unit = withContext(Dispatchers.IO) {
        queries.markMissingNotSeenSince(seenAt)
    }

    private fun toDocumentFile(row: Document_file) = DocumentFile(
        fingerprint = row.fingerprint,
        uri = row.uri,
        name = row.name,
        size = row.size,
        lastModified = row.last_modified,
        missing = row.missing,
    )
}
