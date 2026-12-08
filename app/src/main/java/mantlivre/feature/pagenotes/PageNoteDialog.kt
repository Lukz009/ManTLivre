package mantlivre.feature.pagenotes

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** Writes the note of page [pageNumber]; saving it empty, or deleting, removes the note. */
@Composable
fun PageNoteDialog(
    pageNumber: Int,
    initialNote: String,
    onSave: (String) -> Unit,
    onDismissRequest: () -> Unit,
) {
    var note by rememberSaveable { mutableStateOf(initialNote) }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(MR.strings.page_note_title, pageNumber)) },
        text = {
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                placeholder = { Text(stringResource(MR.strings.annotation_note_hint)) },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(note) }) { Text(stringResource(MR.strings.action_save)) }
        },
        dismissButton = {
            if (initialNote.isNotEmpty()) {
                TextButton(onClick = { onSave("") }) { Text(stringResource(MR.strings.action_delete)) }
            } else {
                TextButton(onClick = onDismissRequest) { Text(stringResource(MR.strings.action_cancel)) }
            }
        },
    )
}
