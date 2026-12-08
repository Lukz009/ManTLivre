package mantlivre.feature.workfilter

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import mantlivre.data.ReadingStatus
import mantlivre.feature.readingstate.label
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.TriState
import tachiyomi.core.common.preference.getAndSet
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.HeadingItem
import tachiyomi.presentation.core.components.TriStateItem
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class)
class WorkFilterSettingsViewModel(
    val preferences: WorkFilterPreferences,
) : ViewModel() {

    fun toggle(preference: Preference<TriState>) {
        preference.getAndSet { it.next() }
    }
}

/** Filter items for the library settings sheet. */
@Composable
fun ColumnScope.WorkFilterItems() {
    val viewModel = metroViewModel<WorkFilterSettingsViewModel>()

    val filterFavorite by viewModel.preferences.filterFavorite.collectAsState()
    TriStateItem(
        label = stringResource(MR.strings.work_favorite),
        state = filterFavorite,
        onClick = { viewModel.toggle(viewModel.preferences.filterFavorite) },
    )

    HeadingItem(MR.strings.reading_status)
    ReadingStatus.entries.forEach { readingStatus ->
        val preference = viewModel.preferences.filterReadingStatus(readingStatus)
        val filter by preference.collectAsState()
        TriStateItem(
            label = stringResource(readingStatus.label),
            state = filter,
            onClick = { viewModel.toggle(preference) },
        )
    }
}
