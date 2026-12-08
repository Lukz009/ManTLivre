package mantlivre.feature.workfilter

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import mantlivre.data.ReadingStatus
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.TriState
import tachiyomi.core.common.preference.getEnum

/** Library filters on what the fork stores per work. Keys are prefixed so they never meet upstream ones. */
@Inject
@SingleIn(AppScope::class)
class WorkFilterPreferences(
    private val preferenceStore: PreferenceStore,
) {

    fun filterReadingStatus(readingStatus: ReadingStatus): Preference<TriState> {
        return preferenceStore.getEnum("mantlivre_filter_reading_status_${readingStatus.id}", TriState.DISABLED)
    }

    val filterFavorite: Preference<TriState> = preferenceStore.getEnum("mantlivre_filter_favorite", TriState.DISABLED)
}
