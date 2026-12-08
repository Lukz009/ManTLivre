package mantlivre.feature.mergeworks

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.launch
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class)
class UndoMergeViewModel(private val mergeWorks: MergeWorks) : ViewModel() {
    val undoableTitle = mergeWorks.undoableTitle

    fun refresh() {
        viewModelScope.launch { mergeWorks.refreshUndoable() }
    }

    fun undo(onResult: (UndoResult) -> Unit) {
        viewModelScope.launch { onResult(mergeWorks.undoLast()) }
    }
}

/** "Undo last join" for the library menu, asking first; null when there is no join to undo. */
@Composable
fun rememberUndoMergeAction(): (() -> Unit)? {
    val context = LocalContext.current
    val viewModel = metroViewModel<UndoMergeViewModel>()
    val title by viewModel.undoableTitle.collectAsStateWithLifecycle()
    var confirming by remember { mutableStateOf(false) }

    // Files may have been moved or deleted outside the app since the last check
    LaunchedEffect(Unit) { viewModel.refresh() }

    val undoTitle = title
    if (confirming && undoTitle != null) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(MR.strings.merge_works_undo)) },
            text = { Text(stringResource(MR.strings.merge_works_undo_confirm, undoTitle)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = false
                        viewModel.undo { result ->
                            val message = when (result) {
                                is UndoResult.Done -> context.stringResource(MR.strings.merge_works_undone)
                                is UndoResult.Blocked, UndoResult.Unavailable ->
                                    context.stringResource(MR.strings.merge_works_undo_blocked)
                                is UndoResult.Failed -> context.stringResource(
                                    MR.strings.merge_works_undo_failed,
                                    result.error.message.orEmpty(),
                                )
                            }
                            context.toast(message)
                        }
                    },
                ) {
                    Text(stringResource(MR.strings.action_ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) {
                    Text(stringResource(MR.strings.action_cancel))
                }
            },
        )
    }
    return if (undoTitle != null) {
        { confirming = true }
    } else {
        null
    }
}
