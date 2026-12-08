package mantlivre.feature.annotations

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import mantlivre.data.AnnotatedDocument
import mantlivre.data.AnnotationKind
import mantlivre.data.DocumentAnnotation
import mantlivre.data.placeOf
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.EditNote
import mihon.icons.materialsymbols.rounded.Share
import mihon.icons.materialsymbols.roundedfilled.Bookmark
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** The six highlight colors, as opaque ARGB; the reader paints them see-through over the text. */
val HighlightColors = listOf(
    0xFFFFD54F.toInt(),
    0xFF81C784.toInt(),
    0xFF64B5F6.toInt(),
    0xFFF06292.toInt(),
    0xFFFFB74D.toInt(),
    0xFFBA68C8.toInt(),
)

val DefaultHighlightColor = HighlightColors.first()

/** The chapter and place in the book of an annotation, like "Chapter 3 · 42%" or "Chapter 3 · Page 12". */
fun Context.placeOf(annotation: DocumentAnnotation): String {
    return placeOf(annotation, stringResource(MR.strings.annotation_page))
}

/** Shares a highlight as a quotation with its title and author, or a bookmark as its place in the book. */
fun Context.shareAnnotation(annotation: DocumentAnnotation, document: AnnotatedDocument?) {
    val source = listOfNotNull(document?.author, document?.title).joinToString(", ")
    val quote = annotation.selectedText?.trim()?.takeIf { it.isNotEmpty() }
    val text = buildString {
        if (quote != null) append("“").append(quote).append("”") else append(placeOf(annotation))
        if (source.isNotEmpty()) append("\n— ").append(source)
        annotation.note?.let { append("\n\n").append(it) }
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    startActivity(Intent.createChooser(send, stringResource(MR.strings.annotation_share)))
}

@Composable
fun AnnotationRow(
    annotation: DocumentAnnotation,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    documentTitle: String? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    ListItem(
        modifier = modifier.clickable(onClick = onClick),
        leadingContent = {
            if (annotation.kind == AnnotationKind.BOOKMARK) {
                Icon(imageVector = MaterialSymbols.RoundedFilled.Bookmark, contentDescription = null)
            } else if (annotation.kind == AnnotationKind.PAGE) {
                Icon(imageVector = MaterialSymbols.Rounded.EditNote, contentDescription = null)
            } else {
                ColorDot(color = annotation.color ?: DefaultHighlightColor, size = 16)
            }
        },
        overlineContent = documentTitle?.let { { Text(text = it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        supportingContent = {
            Column {
                annotation.note?.let {
                    Text(text = it, fontStyle = FontStyle.Italic, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                Text(text = LocalContext.current.placeOf(annotation), style = MaterialTheme.typography.bodySmall)
            }
        },
        trailingContent = trailing,
    ) {
        Text(
            text = annotation.selectedText?.trim()?.takeIf { it.isNotEmpty() }
                ?: stringResource(
                    if (annotation.kind == AnnotationKind.PAGE) {
                        MR.strings.annotation_page_note
                    } else {
                        MR.strings.annotation_bookmark
                    },
                ),
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun ColorDot(color: Int, size: Int, selected: Boolean = false, onClick: (() -> Unit)? = null) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .background(Color(color), CircleShape)
            .then(
                if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier,
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    )
}

/**
 * Edits one annotation: its color if it's a highlight, and its note, kept when the sheet closes. Deleting asks
 * first, since the reader has no undo.
 */
@Composable
fun AnnotationEditorSheet(
    annotation: DocumentAnnotation,
    onColorChange: (Int) -> Unit,
    onNoteChange: (String) -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var note by rememberSaveable(annotation.syncId) { mutableStateOf(annotation.note.orEmpty()) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    fun close() {
        if (note.trim() != annotation.note.orEmpty()) onNoteChange(note.trim())
        onDismiss()
    }

    ModalBottomSheet(onDismissRequest = ::close) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            annotation.selectedText?.let {
                Text(
                    text = it.trim(),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(text = LocalContext.current.placeOf(annotation), style = MaterialTheme.typography.bodySmall)
            if (annotation.kind == AnnotationKind.HIGHLIGHT) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    HighlightColors.forEach { color ->
                        ColorDot(
                            color = color,
                            size = 32,
                            selected = color == (annotation.color ?: DefaultHighlightColor),
                            onClick = { onColorChange(color) },
                        )
                    }
                }
            }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text(stringResource(MR.strings.annotation_note)) },
                placeholder = { Text(stringResource(MR.strings.annotation_note_hint)) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.Delete,
                        contentDescription = stringResource(MR.strings.action_delete),
                    )
                }
                IconButton(onClick = onShare) {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.Share,
                        contentDescription = stringResource(MR.strings.annotation_share),
                    )
                }
                Box(modifier = Modifier.weight(1f))
                TextButton(onClick = ::close) { Text(stringResource(MR.strings.action_save)) }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            text = { Text(stringResource(MR.strings.annotation_delete_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                ) { Text(stringResource(MR.strings.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(MR.strings.action_cancel)) }
            },
        )
    }
}
