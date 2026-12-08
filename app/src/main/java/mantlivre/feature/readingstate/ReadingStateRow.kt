package mantlivre.feature.readingstate

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.components.DropdownMenu
import eu.kanade.tachiyomi.ui.manga.ChapterList
import mantlivre.data.ReadingStatus
import mantlivre.data.WorkKey
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Check
import mihon.icons.materialsymbols.rounded.KeyboardArrowDown
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** Lazy list key of the row on the manga screen. */
const val READING_STATE_ITEM = "mantlivre_reading_state"

/** Reading status and favorite of a work in the library. Kept in the fork's own database (TD-003). */
@Composable
fun ReadingStateRow(
    manga: Manga,
    chapters: List<ChapterList.Item>,
    modifier: Modifier = Modifier,
) {
    if (!manga.favorite) return

    val key = remember(manga.source, manga.url) { WorkKey(manga.source, manga.url) }
    val viewModel = assistedMetroViewModel<ReadingStateViewModel, ReadingStateViewModel.Factory>(
        key = "reading_state_${manga.id}",
    ) { create(key = key) }
    val state by viewModel.state.collectAsState()
    val documentMissing by viewModel.documentMissing.collectAsState()

    val readCount = remember(chapters) { chapters.count { it.chapter.read } }
    val effectiveStatus = state.effectiveStatus(readCount = readCount, totalCount = chapters.size)
    val statusName = stringResource(effectiveStatus.label)
    val statusText = if (state.readingStatus == null) {
        stringResource(MR.strings.reading_status_automatic_value, statusName)
    } else {
        statusName
    }

    var menuExpanded by rememberSaveable { mutableStateOf(false) }

    Column(modifier) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                FilterChip(
                    selected = state.readingStatus != null,
                    onClick = { menuExpanded = true },
                    label = { Text(statusText) },
                    trailingIcon = {
                        Icon(imageVector = MaterialSymbols.Rounded.KeyboardArrowDown, contentDescription = null)
                    },
                )
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    ReadingStatusMenuItem(
                        text = stringResource(MR.strings.reading_status_automatic),
                        selected = state.readingStatus == null,
                        onClick = {
                            viewModel.setReadingStatus(null)
                            menuExpanded = false
                        },
                    )
                    ReadingStatus.entries.forEach { readingStatus ->
                        ReadingStatusMenuItem(
                            text = stringResource(readingStatus.label),
                            selected = state.readingStatus == readingStatus,
                            onClick = {
                                viewModel.setReadingStatus(readingStatus)
                                menuExpanded = false
                            },
                        )
                    }
                }
            }
            FilterChip(
                selected = state.favorite,
                onClick = { viewModel.setFavorite(!state.favorite) },
                label = { Text(stringResource(MR.strings.work_favorite)) },
                leadingIcon = if (state.favorite) {
                    { Icon(imageVector = MaterialSymbols.Rounded.Check, contentDescription = null) }
                } else {
                    null
                },
            )
        }
        if (documentMissing) {
            Text(
                text = stringResource(MR.strings.document_missing),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun ReadingStatusMenuItem(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text) },
        leadingIcon = { RadioButton(selected = selected, onClick = null) },
        onClick = onClick,
    )
}

val ReadingStatus.label: StringResource
    get() = when (this) {
        ReadingStatus.NOT_STARTED -> MR.strings.reading_status_not_started
        ReadingStatus.READING -> MR.strings.reading_status_reading
        ReadingStatus.PAUSED -> MR.strings.reading_status_paused
        ReadingStatus.COMPLETED -> MR.strings.reading_status_completed
        ReadingStatus.ARCHIVED -> MR.strings.reading_status_archived
    }
