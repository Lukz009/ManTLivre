package mantlivre.feature.historyfilter

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import mantlivre.feature.documents.DocumentSource
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.getEnumSet
import tachiyomi.domain.history.model.HistoryWithRelations
import tachiyomi.source.local.LocalSource

/** Where a history entry was read from, told apart by the source of its work. */
enum class HistoryOrigin {
    DOCUMENTS,
    LOCAL,
    EXTENSIONS,
    ;

    companion object {
        fun of(sourceId: Long): HistoryOrigin = when (sourceId) {
            DocumentSource.ID -> DOCUMENTS
            LocalSource.ID -> LOCAL
            else -> EXTENSIONS
        }
    }
}

/** An empty selection shows every entry. */
fun List<HistoryWithRelations>.filterByOrigin(origins: Set<HistoryOrigin>): List<HistoryWithRelations> {
    if (origins.isEmpty()) return this
    return filter { HistoryOrigin.of(it.coverData.sourceId) in origins }
}

@Inject
@SingleIn(AppScope::class)
class HistoryFilterPreferences(
    preferenceStore: PreferenceStore,
) {
    val origins: Preference<Set<HistoryOrigin>> =
        preferenceStore.getEnumSet("mantlivre_history_filter_origins", emptySet())
}
