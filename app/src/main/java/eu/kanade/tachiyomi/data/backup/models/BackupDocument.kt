package eu.kanade.tachiyomi.data.backup.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import mantlivre.data.AnnotationKind
import mantlivre.data.DocumentAnnotation
import mantlivre.data.DocumentSnapshot

/** A text document's reading position and annotations, keyed by the file's fingerprint (TD-009). */
@Serializable
data class BackupDocument(
    @ProtoNumber(1) val fingerprint: String,
    @ProtoNumber(2) val title: String = "",
    @ProtoNumber(3) val author: String? = null,
    @ProtoNumber(4) val locator: String? = null,
    @ProtoNumber(5) val progressUpdatedAt: Long = 0,
    @ProtoNumber(6) val annotations: List<BackupAnnotation> = emptyList(),
)

@Serializable
data class BackupAnnotation(
    @ProtoNumber(1) val syncId: String,
    @ProtoNumber(2) val kind: Long,
    @ProtoNumber(3) val locator: String,
    @ProtoNumber(4) val progression: Double = 0.0,
    @ProtoNumber(5) val chapterTitle: String? = null,
    @ProtoNumber(6) val selectedText: String? = null,
    @ProtoNumber(7) val note: String? = null,
    @ProtoNumber(8) val color: Int? = null,
    @ProtoNumber(9) val createdAt: Long = 0,
    @ProtoNumber(10) val updatedAt: Long = 0,
    @ProtoNumber(11) val deletedAt: Long? = null,
)

fun DocumentSnapshot.toBackup() = BackupDocument(
    fingerprint = fingerprint,
    title = title,
    author = author,
    locator = locator,
    progressUpdatedAt = progressUpdatedAt,
    annotations = annotations.map { annotation ->
        BackupAnnotation(
            syncId = annotation.syncId,
            kind = annotation.kind.id,
            locator = annotation.locator,
            progression = annotation.progression,
            chapterTitle = annotation.chapterTitle,
            selectedText = annotation.selectedText,
            note = annotation.note,
            color = annotation.color,
            createdAt = annotation.createdAt,
            updatedAt = annotation.updatedAt,
            deletedAt = annotation.deletedAt,
        )
    },
)

fun BackupDocument.toSnapshot() = DocumentSnapshot(
    fingerprint = fingerprint,
    title = title,
    author = author,
    locator = locator,
    progressUpdatedAt = progressUpdatedAt,
    annotations = annotations.map { annotation ->
        DocumentAnnotation(
            syncId = annotation.syncId,
            fingerprint = fingerprint,
            kind = AnnotationKind.fromId(annotation.kind),
            locator = annotation.locator,
            progression = annotation.progression,
            chapterTitle = annotation.chapterTitle,
            selectedText = annotation.selectedText,
            note = annotation.note,
            color = annotation.color,
            createdAt = annotation.createdAt,
            updatedAt = annotation.updatedAt,
            deletedAt = annotation.deletedAt,
        )
    },
)
