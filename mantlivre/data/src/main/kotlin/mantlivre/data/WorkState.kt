package mantlivre.data

/** Identifies a work the same way the upstream manga table does, so it holds across devices and restores. */
data class WorkKey(val sourceId: Long, val url: String)

/**
 * What the user set on a work. [readingStatus] is null when they haven't chosen one, and the app then works it out
 * from the chapters read.
 */
data class WorkState(
    val readingStatus: ReadingStatus? = null,
    val favorite: Boolean = false,
) {
    val isEmpty: Boolean
        get() = readingStatus == null && !favorite

    fun effectiveStatus(readCount: Int, totalCount: Int): ReadingStatus {
        return readingStatus ?: ReadingStatus.fromProgress(readCount, totalCount)
    }
}

/** Stored by [id], which must never change once released. */
enum class ReadingStatus(val id: Int) {
    NOT_STARTED(0),
    READING(1),
    PAUSED(2),
    COMPLETED(3),
    ARCHIVED(4),
    ;

    companion object {
        fun fromId(id: Int?): ReadingStatus? = entries.firstOrNull { it.id == id }

        /** The status shown when the user hasn't chosen one. Paused and archived are only ever chosen. */
        fun fromProgress(readCount: Int, totalCount: Int): ReadingStatus = when {
            readCount <= 0 -> NOT_STARTED
            readCount >= totalCount -> COMPLETED
            else -> READING
        }
    }
}
