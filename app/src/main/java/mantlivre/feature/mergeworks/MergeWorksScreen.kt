package mantlivre.feature.mergeworks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import mantlivre.feature.openfile.seriesNameOf
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.HeadingItem
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.LoadingScreen
import kotlin.time.Duration.Companion.milliseconds

@Serializable
data class MergeWorksRoute(val mangaIds: List<Long>) : NavKey

fun EntryProviderScope<NavKey>.mergeWorksEntries() {
    entry<MergeWorksRoute> { route -> MergeWorksScreen(route.mangaIds) }
}

@AssistedInject
class MergeWorksViewModel(
    @Assisted private val mangaIds: List<Long>,
    private val mergeWorks: MergeWorks,
    private val getManga: GetManga,
) : ViewModel() {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(mangaIds: List<Long>): MergeWorksViewModel
    }

    private val mutableState = MutableStateFlow(State())
    val state = mutableState.asStateFlow()

    private val eventChannel = Channel<Event>()
    val events = eventChannel.receiveAsFlow()

    private var previewJob: Job? = null

    init {
        viewModelScope.launch {
            val works = mangaIds.mapNotNull { getManga.await(it) }
            val title = suggestedTitle(works)
            val preview = preview(title)
            val fileCounts = (preview as? Preview.Ready)?.fileCounts.orEmpty()
            mutableState.update {
                it.copy(
                    isLoading = false,
                    works = works.map { manga -> WorkItem(manga, fileCounts[manga.id]) },
                    title = title,
                    preview = preview,
                )
            }
        }
    }

    fun setTitle(title: String) {
        mutableState.update { it.copy(title = title) }
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            delay(300.milliseconds)
            val preview = preview(title)
            mutableState.update { it.copy(preview = preview) }
        }
    }

    fun setAuthorFrom(mangaId: Long) = mutableState.update { it.copy(authorFrom = mangaId) }

    fun setDescriptionFrom(mangaId: Long) = mutableState.update { it.copy(descriptionFrom = mangaId) }

    fun setCoverFrom(mangaId: Long) = mutableState.update { it.copy(coverFrom = mangaId) }

    fun merge() {
        val current = state.value
        if (current.isMerging || current.preview !is Preview.Ready) return
        mutableState.update { it.copy(isMerging = true) }
        viewModelScope.launch {
            val result = mergeWorks.merge(request(current.title, current))
            mutableState.update { it.copy(isMerging = false) }
            eventChannel.send(Event.Finished(result))
        }
    }

    private fun request(title: String, current: State) = MergeRequest(
        mangaIds = mangaIds,
        finalTitle = title,
        authorFrom = current.authorFrom,
        descriptionFrom = current.descriptionFrom,
        coverFrom = current.coverFrom,
    )

    private suspend fun preview(title: String): Preview {
        return when (val preparation = mergeWorks.engine.prepare(request(title, state.value))) {
            is MergePreparation.Refused -> Preview.Refused(preparation.reason)
            is MergePreparation.Ready -> {
                val plan = preparation.plan
                Preview.Ready(
                    targetMangaId = plan.target.mangaId,
                    folder = plan.finalFolder,
                    joined = plan.moves.size,
                    duplicates = plan.duplicates.size,
                    renamed = plan.renamed.size,
                    fileCounts = (plan.others + plan.target).associate { it.mangaId to it.files.size },
                )
            }
        }
    }

    data class State(
        val isLoading: Boolean = true,
        val works: List<WorkItem> = emptyList(),
        val title: String = "",
        val authorFrom: Long? = null,
        val descriptionFrom: Long? = null,
        val coverFrom: Long? = null,
        val preview: Preview? = null,
        val isMerging: Boolean = false,
    )

    data class WorkItem(val manga: Manga, val fileCount: Int?)

    sealed interface Preview {
        data class Ready(
            val targetMangaId: Long,
            val folder: String,
            val joined: Int,
            val duplicates: Int,
            val renamed: Int,
            val fileCounts: Map<Long, Int>,
        ) : Preview

        data class Refused(val reason: MergeRefusal) : Preview
    }

    sealed interface Event {
        data class Finished(val result: MergeResult) : Event
    }
}

/** The series most of the works belong to, so `Vagabond` and `Vagabond Vol. 20` suggest `Vagabond`. */
private fun suggestedTitle(works: List<Manga>): String {
    return works
        .map { seriesNameOf(it.title) ?: it.title }
        .groupingBy { it }
        .eachCount()
        .maxByOrNull { it.value }
        ?.key
        .orEmpty()
}

@Composable
private fun MergeWorksScreen(mangaIds: List<Long>) {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val viewModel = assistedMetroViewModel<MergeWorksViewModel, MergeWorksViewModel.Factory> {
        create(mangaIds = mangaIds)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is MergeWorksViewModel.Event.Finished -> when (val result = event.result) {
                    is MergeResult.Done -> {
                        context.toast(context.stringResource(MR.strings.merge_works_done, result.joined))
                        if (result.forkPending) context.toast(MR.strings.merge_works_done_pending)
                        navigator.replace(MangaRoute(result.targetMangaId))
                    }
                    is MergeResult.Refused -> context.toast(result.reason.message)
                    is MergeResult.Failed -> context.toast(
                        context.stringResource(MR.strings.merge_works_failed, result.error.message.orEmpty()),
                    )
                }
            }
        }
    }

    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.merge_works),
                navigateUp = navigator::pop,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { contentPadding ->
        if (state.isLoading) {
            LoadingScreen(Modifier.padding(contentPadding))
            return@Scaffold
        }
        MergeWorksContent(
            state = state,
            contentPadding = contentPadding,
            onTitleChange = viewModel::setTitle,
            onCoverFrom = viewModel::setCoverFrom,
            onAuthorFrom = viewModel::setAuthorFrom,
            onDescriptionFrom = viewModel::setDescriptionFrom,
            onMerge = viewModel::merge,
        )
    }
}

@Composable
private fun MergeWorksContent(
    state: MergeWorksViewModel.State,
    contentPadding: PaddingValues,
    onTitleChange: (String) -> Unit,
    onCoverFrom: (Long) -> Unit,
    onAuthorFrom: (Long) -> Unit,
    onDescriptionFrom: (Long) -> Unit,
    onMerge: () -> Unit,
) {
    val preview = state.preview
    val targetId = (preview as? MergeWorksViewModel.Preview.Ready)?.targetMangaId
    val coverId = state.coverFrom ?: targetId
    // Only details the works disagree on need a choice
    val authorChoices = state.works.filter { !it.manga.author.isNullOrBlank() }.distinctBy { it.manga.author }
    val descriptionChoices = state.works
        .filter { !it.manga.description.isNullOrBlank() }
        .distinctBy { it.manga.description }

    LazyColumn(contentPadding = contentPadding) {
        item {
            OutlinedTextField(
                value = state.title,
                onValueChange = onTitleChange,
                label = { Text(stringResource(MR.strings.merge_works_title_label)) },
                singleLine = true,
                isError = preview is MergeWorksViewModel.Preview.Refused,
                supportingText = (preview as? MergeWorksViewModel.Preview.Refused)?.let {
                    { Text(stringResource(it.reason.message)) }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
            )
        }

        item { HeadingItem(stringResource(MR.strings.merge_works_works)) }
        items(state.works, key = { it.manga.id }) { work ->
            WorkRow(
                work = work,
                isTarget = work.manga.id == targetId,
                coverSelected = work.manga.id == coverId,
                onSelectCover = { onCoverFrom(work.manga.id) },
            )
        }

        if (authorChoices.size > 1) {
            item { HeadingItem(stringResource(MR.strings.merge_works_author)) }
            items(authorChoices, key = { "author-${it.manga.id}" }) { work ->
                val selectedId = state.authorFrom ?: targetId?.takeIf { id -> authorChoices.any { it.manga.id == id } }
                ChoiceRow(
                    text = work.manga.author.orEmpty(),
                    selected = work.manga.id == selectedId,
                    onClick = { onAuthorFrom(work.manga.id) },
                )
            }
        }

        if (descriptionChoices.size > 1) {
            item { HeadingItem(stringResource(MR.strings.merge_works_description)) }
            items(descriptionChoices, key = { "description-${it.manga.id}" }) { work ->
                val selectedId = state.descriptionFrom
                    ?: targetId?.takeIf { id -> descriptionChoices.any { it.manga.id == id } }
                ChoiceRow(
                    text = work.manga.description.orEmpty(),
                    selected = work.manga.id == selectedId,
                    onClick = { onDescriptionFrom(work.manga.id) },
                )
            }
        }

        if (preview is MergeWorksViewModel.Preview.Ready) {
            item { PreviewSummary(preview) }
        }

        item {
            Button(
                onClick = onMerge,
                enabled = preview is MergeWorksViewModel.Preview.Ready && !state.isMerging,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(MaterialTheme.padding.medium),
            ) {
                if (state.isMerging) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.height(20.dp))
                } else {
                    Text(stringResource(MR.strings.merge_works_confirm))
                }
            }
        }
    }
}

@Composable
private fun WorkRow(
    work: MergeWorksViewModel.WorkItem,
    isTarget: Boolean,
    coverSelected: Boolean,
    onSelectCover: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelectCover)
            .height(96.dp)
            .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MangaCover.Book(data = work.manga.asMangaCover())
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = MaterialTheme.padding.medium),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = work.manga.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val details = listOfNotNull(
                work.manga.author?.takeIf { it.isNotBlank() },
                work.fileCount?.let { stringResource(MR.strings.merge_works_files, it, work.manga.url) },
            )
            details.forEach {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isTarget) {
                Text(
                    text = stringResource(MR.strings.merge_works_target),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            RadioButton(selected = coverSelected, onClick = onSelectCover)
            Text(text = stringResource(MR.strings.merge_works_cover), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun ChoiceRow(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = MaterialTheme.padding.medium),
        )
    }
}

@Composable
private fun PreviewSummary(preview: MergeWorksViewModel.Preview.Ready) {
    Column(
        modifier = Modifier.padding(MaterialTheme.padding.medium),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        Text(stringResource(MR.strings.merge_works_preview, preview.joined, preview.folder))
        if (preview.duplicates > 0) {
            Text(stringResource(MR.strings.merge_works_preview_duplicates, preview.duplicates))
        }
        if (preview.renamed > 0) {
            Text(stringResource(MR.strings.merge_works_preview_renamed, preview.renamed))
        }
        Text(
            text = stringResource(MR.strings.merge_works_preview_safe),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val MergeRefusal.message: StringResource
    get() = when (this) {
        MergeRefusal.TOO_FEW -> MR.strings.merge_works_refused_too_few
        MergeRefusal.NOT_LOCAL -> MR.strings.merge_works_refused_not_local
        MergeRefusal.MISSING -> MR.strings.merge_works_refused_missing
        MergeRefusal.NAME_TAKEN -> MR.strings.merge_works_refused_name_taken
        MergeRefusal.EMPTY_TITLE -> MR.strings.merge_works_refused_empty_title
    }
