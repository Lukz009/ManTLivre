package mantlivre.feature.workfilter

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import mantlivre.data.ReadingStatus
import mantlivre.data.WorkKey
import mantlivre.data.WorkState
import mantlivre.data.WorkStateRepository
import tachiyomi.core.common.preference.TriState
import tachiyomi.domain.library.model.LibraryManga

/** The library filters on reading status and favorite, with the states they are checked against. */
data class WorkFilter(
    val readingStatusFilters: Map<ReadingStatus, TriState> = emptyMap(),
    val favoriteFilter: TriState = TriState.DISABLED,
    val states: Map<WorkKey, WorkState> = emptyMap(),
) {
    private val includedStatuses = readingStatusFilters.filterValues { it == TriState.ENABLED_IS }.keys
    private val excludedStatuses = readingStatusFilters.filterValues { it == TriState.ENABLED_NOT }.keys

    val isActive: Boolean
        get() = favoriteFilter != TriState.DISABLED || includedStatuses.isNotEmpty() || excludedStatuses.isNotEmpty()

    fun matches(libraryManga: LibraryManga): Boolean {
        if (!isActive) return true

        val manga = libraryManga.manga
        val state = states[WorkKey(manga.source, manga.url)] ?: WorkState()
        val readingStatus = state.effectiveStatus(
            readCount = libraryManga.readCount.toInt(),
            totalCount = libraryManga.totalChapters.toInt(),
        )

        val matchesStatus = (includedStatuses.isEmpty() || readingStatus in includedStatuses) &&
            readingStatus !in excludedStatuses
        val matchesFavorite = when (favoriteFilter) {
            TriState.DISABLED -> true
            TriState.ENABLED_IS -> state.favorite
            TriState.ENABLED_NOT -> !state.favorite
        }
        return matchesStatus && matchesFavorite
    }
}

@Inject
class GetWorkFilter(
    private val preferences: WorkFilterPreferences,
    private val workStateRepository: WorkStateRepository,
) {

    fun subscribe(): Flow<WorkFilter> {
        val readingStatusFilters = combine(
            ReadingStatus.entries.map { readingStatus ->
                preferences.filterReadingStatus(readingStatus).changes()
            },
        ) { values -> ReadingStatus.entries.zip(values).toMap() }

        return combine(
            readingStatusFilters,
            preferences.filterFavorite.changes(),
            workStateRepository.subscribeAll(),
            ::WorkFilter,
        )
            .distinctUntilChanged()
    }
}
