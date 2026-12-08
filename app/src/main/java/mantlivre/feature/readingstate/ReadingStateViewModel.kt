package mantlivre.feature.readingstate

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import mantlivre.data.DocumentFileRepository
import mantlivre.data.ReadingStatus
import mantlivre.data.WorkKey
import mantlivre.data.WorkState
import mantlivre.data.WorkStateRepository
import mantlivre.feature.documents.DocumentSource

@AssistedInject
class ReadingStateViewModel(
    @Assisted private val key: WorkKey,
    private val workStateRepository: WorkStateRepository,
    documentFileRepository: DocumentFileRepository,
) : ViewModel() {

    val state: StateFlow<WorkState> = workStateRepository.subscribe(key)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WorkState())

    /** Whether the work is a document whose file the last scan didn't find. */
    val documentMissing: StateFlow<Boolean> = if (key.sourceId == DocumentSource.ID) {
        documentFileRepository.subscribe(key.url).map { it?.missing == true }
    } else {
        flowOf(false)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(key: WorkKey): ReadingStateViewModel
    }

    /** Null goes back to the status worked out from the chapters read. */
    fun setReadingStatus(readingStatus: ReadingStatus?) {
        viewModelScope.launch { workStateRepository.setReadingStatus(key, readingStatus) }
    }

    fun setFavorite(favorite: Boolean) {
        viewModelScope.launch { workStateRepository.setFavorite(key, favorite) }
    }
}
