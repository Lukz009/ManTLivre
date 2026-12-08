package mantlivre.feature.openfile

import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@AssistedInject
class OpenFileViewModel(
    @Assisted uri: String,
    private val importLocalFile: ImportLocalFile,
) : ViewModel() {

    /** Null while the file is being imported. */
    val state: StateFlow<ImportLocalFile.Result?>
        field = MutableStateFlow<ImportLocalFile.Result?>(null)

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(uri: String): OpenFileViewModel
    }

    init {
        viewModelScope.launch {
            state.value = importLocalFile(uri.toUri())
        }
    }
}
