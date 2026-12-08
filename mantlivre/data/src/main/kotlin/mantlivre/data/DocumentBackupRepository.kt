package mantlivre.data

import app.cash.sqldelight.async.coroutines.awaitAsList
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A text document's reading position and annotations, as a backup carries them. */
data class DocumentSnapshot(
    val fingerprint: String,
    val title: String,
    val author: String?,
    val locator: String?,
    val progressUpdatedAt: Long,
    val annotations: List<DocumentAnnotation>,
)

/**
 * Reads and restores what the fork keeps per text document. Documents are keyed by content, so a backup restores
 * onto another device; the work and chapter they open from are this device's and stay out.
 */
@Inject
@SingleIn(AppScope::class)
class DocumentBackupRepository(
    private val database: MantlivreDatabase,
    private val annotationRepository: AnnotationRepository,
) {
    suspend fun snapshot(): List<DocumentSnapshot> = withContext(Dispatchers.IO) {
        val documents = database.annotationQueries.getDocuments().awaitAsList().associateBy { it.fingerprint }
        val progress = database.document_progressQueries.getAll().awaitAsList().associateBy { it.fingerprint }
        val annotations = database.annotationQueries.getAllForBackup().awaitAsList()
            .map(annotationRepository::toAnnotation)
            .groupBy { it.fingerprint }

        (progress.keys + annotations.keys).sorted().map { fingerprint ->
            val document = documents[fingerprint]
            DocumentSnapshot(
                fingerprint = fingerprint,
                title = document?.title.orEmpty(),
                author = document?.author,
                locator = progress[fingerprint]?.locator,
                progressUpdatedAt = progress[fingerprint]?.updated_at ?: 0,
                annotations = annotations[fingerprint].orEmpty(),
            )
        }
    }

    /** Merges [snapshots] in: for each position and annotation, the version changed last wins. */
    suspend fun restore(snapshots: List<DocumentSnapshot>, restoredAt: Long): Unit = withContext(Dispatchers.IO) {
        database.transaction {
            snapshots.forEach { snapshot ->
                if (snapshot.title.isNotEmpty()) {
                    database.annotationQueries.restoreDocument(
                        fingerprint = snapshot.fingerprint,
                        title = snapshot.title,
                        author = snapshot.author,
                        updatedAt = restoredAt,
                    )
                }
                snapshot.locator?.let {
                    database.document_progressQueries.restore(
                        fingerprint = snapshot.fingerprint,
                        locator = it,
                        updatedAt = snapshot.progressUpdatedAt,
                    )
                }
                snapshot.annotations.forEach { annotation ->
                    database.annotationQueries.restore(
                        syncId = annotation.syncId,
                        fingerprint = snapshot.fingerprint,
                        kind = annotation.kind.id,
                        locator = annotation.locator,
                        progression = annotation.progression,
                        chapterTitle = annotation.chapterTitle,
                        selectedText = annotation.selectedText,
                        note = annotation.note,
                        color = annotation.color?.toLong(),
                        createdAt = annotation.createdAt,
                        updatedAt = annotation.updatedAt,
                        deletedAt = annotation.deletedAt,
                    )
                }
            }
        }
    }
}
