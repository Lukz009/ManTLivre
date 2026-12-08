package mantlivre.feature.detection

import android.content.Context
import android.net.Uri
import com.hippo.unifile.UniFile
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.source.local.io.Format

/** Identifies the file at [uri] by its content, reading its header and, for a ZIP, its first entries. */
fun Context.identifyFile(uri: Uri): IdentifiedFormat {
    val header = contentResolver.openInputStream(uri)?.use { it.readUpTo(FileIdentifier.HEADER_SIZE) }
        ?: return IdentifiedFormat.Unknown
    return FileIdentifier.identify(header) {
        contentResolver.openInputStream(uri) ?: error("Can't open $uri")
    }
}

/** Whether a reader opens this format. */
val IdentifiedFormat.isReadable: Boolean
    get() = this is IdentifiedFormat.Pdf || this is IdentifiedFormat.Epub || this is IdentifiedFormat.Archive

/** The extension the local source, which goes by names, needs to open this format, or null if it can't. */
val IdentifiedFormat.extension: String?
    get() = when (this) {
        IdentifiedFormat.Pdf -> "pdf"
        IdentifiedFormat.Epub -> "epub"
        is IdentifiedFormat.Archive -> container.extension
        is IdentifiedFormat.Unsupported, IdentifiedFormat.Unknown -> null
    }

/**
 * How the readers open this file, judged by its content rather than its name. Fails with a message for the user
 * when the file is in a format no reader opens, or isn't recognisable.
 */
fun UniFile.formatByContent(context: Context): Format = when (val identified = context.identifyFile(uri)) {
    IdentifiedFormat.Pdf -> Format.Pdf(this)
    IdentifiedFormat.Epub -> Format.Epub(this)
    is IdentifiedFormat.Archive -> Format.Archive(this)
    is IdentifiedFormat.Unsupported ->
        error(context.stringResource(MR.strings.document_format_unsupported, identified.formatName))
    IdentifiedFormat.Unknown -> error(context.stringResource(MR.strings.document_format_unknown))
}
