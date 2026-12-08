package mantlivre.feature.historyfilter

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun HistoryOriginChips(
    selected: Set<HistoryOrigin>,
    onToggle: (HistoryOrigin) -> Unit,
    modifier: Modifier = Modifier,
) {
    val labels = mapOf(
        HistoryOrigin.DOCUMENTS to MR.strings.history_origin_documents,
        HistoryOrigin.LOCAL to MR.strings.history_origin_local,
        HistoryOrigin.EXTENSIONS to MR.strings.history_origin_extensions,
    )
    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEach { (origin, label) ->
            FilterChip(
                selected = origin in selected,
                onClick = { onToggle(origin) },
                label = { Text(stringResource(label)) },
            )
        }
    }
}
