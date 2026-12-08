package mantlivre.data

/** A file from a document folder. [missing] stays set until a scan finds the file again, anywhere. */
data class DocumentFile(
    val fingerprint: String,
    val uri: String,
    val name: String,
    val size: Long,
    val lastModified: Long,
    val missing: Boolean = false,
)
