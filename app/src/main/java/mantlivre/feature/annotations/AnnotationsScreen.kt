package mantlivre.feature.annotations

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import logcat.LogPriority
import mantlivre.data.AnnotatedDocument
import mantlivre.data.AnnotationExportFormat
import mantlivre.data.AnnotationExportLabels
import mantlivre.data.AnnotationKind
import mantlivre.data.AnnotationRepository
import mantlivre.data.DocumentAnnotation
import mantlivre.data.PageNoteKey
import mantlivre.data.exportAnnotations
import mantlivre.feature.documentreader.DocumentReaderActivity
import mihon.core.navigation.LocalNavigator
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.Edit
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.chapter.interactor.GetChapterByUrlAndMangaId
import tachiyomi.domain.manga.interactor.GetMangaByUrlAndSourceId
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import kotlin.time.Clock

@Serializable
data object AnnotationsRoute : NavKey

fun EntryProviderScope<NavKey>.annotationsEntries() {
    entry<AnnotationsRoute> { AnnotationsScreen() }
}

enum class AnnotationFilter { BOOKMARKS, HIGHLIGHTS, NOTES, PAGES }

private const val SEARCH_DELAY_MS = 250L

/**
 * Every bookmark and highlight, newest first, narrowed by kind, color, book and searched words. The search runs on
 * the annotation index, off the main thread and a moment after typing stops.
 */
@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class)
class AnnotationsViewModel(
    private val context: Context,
    private val annotationRepository: AnnotationRepository,
    private val getChapter: GetChapter,
    private val getMangaByUrlAndSourceId: GetMangaByUrlAndSourceId,
    private val getChapterByUrlAndMangaId: GetChapterByUrlAndMangaId,
) : ViewModel() {

    data class Filters(
        val query: String = "",
        val kind: AnnotationFilter? = null,
        val color: Int? = null,
        val fingerprint: String? = null,
    )

    data class State(
        val all: List<DocumentAnnotation>,
        val shown: List<DocumentAnnotation>,
        val documents: Map<String, AnnotatedDocument>,
    )

    sealed interface Event {
        data class Open(val document: AnnotatedDocument, val locator: String) : Event
        data class OpenPage(val mangaId: Long, val chapterId: Long, val pageIndex: Int) : Event
        data class Message(val text: String) : Event
    }

    private val mutableFilters = MutableStateFlow(Filters())
    val filters: StateFlow<Filters> = mutableFilters.asStateFlow()

    private val events = Channel<Event>(Channel.UNLIMITED)
    val eventFlow = events.receiveAsFlow()

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    private val searchMatches = mutableFilters
        .map { it.query.trim() }
        .debounce(SEARCH_DELAY_MS)
        .mapLatest { query -> if (query.isEmpty()) null else annotationRepository.search(query) }

    val state = combine(
        annotationRepository.subscribeAll(),
        annotationRepository.subscribeDocuments(),
        mutableFilters,
        searchMatches,
    ) { annotations, documents, filters, matches ->
        val shown = annotations.filter { annotation ->
            val kindMatches = when (filters.kind) {
                AnnotationFilter.BOOKMARKS -> annotation.kind == AnnotationKind.BOOKMARK
                AnnotationFilter.HIGHLIGHTS -> annotation.kind == AnnotationKind.HIGHLIGHT
                AnnotationFilter.NOTES -> annotation.note != null
                AnnotationFilter.PAGES -> annotation.kind == AnnotationKind.PAGE
                null -> true
            }
            val colorMatches = filters.color == null ||
                (
                    annotation.kind == AnnotationKind.HIGHLIGHT &&
                        (annotation.color ?: DefaultHighlightColor) == filters.color
                    )
            val documentMatches = filters.fingerprint == null || annotation.fingerprint == filters.fingerprint
            val searchMatches = matches == null || annotation.syncId in matches
            kindMatches && colorMatches && documentMatches && searchMatches
        }
        State(annotations, shown, documents.associateBy { it.fingerprint })
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setFilters(filters: Filters) {
        mutableFilters.value = filters
    }

    /** Opens the book at the annotation, if the work it was last read from is still in the library. */
    fun open(annotation: DocumentAnnotation) {
        PageNoteKey.of(annotation)?.let {
            openPage(it)
            return
        }
        val document = state.value?.documents?.get(annotation.fingerprint)
        viewModelScope.launch {
            val chapter = document?.chapterId?.let { getChapter.await(it) }
            if (document == null || chapter == null || chapter.mangaId != document.mangaId) {
                events.send(Event.Message(context.stringResource(MR.strings.annotations_document_missing)))
                return@launch
            }
            events.send(Event.Open(document, annotation.locator))
        }
    }

    /** Page notes are found by the work's source and URL, which survive a restore unlike database ids. */
    private fun openPage(key: PageNoteKey) {
        viewModelScope.launch {
            val manga = getMangaByUrlAndSourceId.await(key.mangaUrl, key.sourceId)
            val chapter = manga?.let { getChapterByUrlAndMangaId.await(key.chapterUrl, it.id) }
            if (manga == null || chapter == null) {
                events.send(Event.Message(context.stringResource(MR.strings.annotations_document_missing)))
                return@launch
            }
            events.send(Event.OpenPage(manga.id, chapter.id, key.pageIndex))
        }
    }

    fun setNote(syncId: String, note: String) {
        viewModelScope.launch { annotationRepository.setNote(syncId, note, now()) }
    }

    fun setColor(syncId: String, color: Int) {
        viewModelScope.launch { annotationRepository.setColor(syncId, color, now()) }
    }

    fun delete(syncId: String) {
        viewModelScope.launch { annotationRepository.delete(syncId, now()) }
    }

    /** Writes the annotations being shown, so the filters also choose what's exported. */
    fun export(uri: Uri, format: AnnotationExportFormat) {
        val current = state.value ?: return
        val labels = AnnotationExportLabels(
            bookmark = context.stringResource(MR.strings.annotation_bookmark),
            note = context.stringResource(MR.strings.annotation_note),
            unknownDocument = context.stringResource(MR.strings.annotations_unknown_document),
            page = context.stringResource(MR.strings.annotation_page),
            pageNote = context.stringResource(MR.strings.annotation_page_note),
        )
        viewModelScope.launch {
            val message = try {
                withContext(Dispatchers.IO) {
                    val text = exportAnnotations(current.shown, current.documents, format, labels)
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
                }
                context.stringResource(MR.strings.annotations_exported)
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
                context.stringResource(MR.strings.annotations_export_failed, e.message ?: e.javaClass.simpleName)
            }
            events.send(Event.Message(message))
        }
    }

    private fun now() = Clock.System.now().toEpochMilliseconds()
}

@Composable
private fun AnnotationsScreen() {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val viewModel = metroViewModel<AnnotationsViewModel>()
    val state by viewModel.state.collectAsState()
    val filters by viewModel.filters.collectAsState()
    var editedAnnotationId by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        viewModel.eventFlow.collect { event ->
            when (event) {
                is AnnotationsViewModel.Event.Open -> context.startActivity(
                    DocumentReaderActivity.newIntent(
                        context,
                        mangaId = event.document.mangaId!!,
                        chapterId = event.document.chapterId!!,
                        locator = event.locator,
                    ),
                )
                is AnnotationsViewModel.Event.OpenPage -> context.startActivity(
                    ReaderActivity.newIntent(context, event.mangaId, event.chapterId, event.pageIndex),
                )
                is AnnotationsViewModel.Event.Message -> context.toast(event.text)
            }
        }
    }

    val exportMarkdown = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(AnnotationExportFormat.MARKDOWN.mimeType),
    ) { uri -> if (uri != null) viewModel.export(uri, AnnotationExportFormat.MARKDOWN) }
    val exportText = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(AnnotationExportFormat.TEXT.mimeType),
    ) { uri -> if (uri != null) viewModel.export(uri, AnnotationExportFormat.TEXT) }
    val exportName = stringResource(MR.strings.annotations)

    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.annotations),
                navigateUp = navigator::pop,
                scrollBehavior = scrollBehavior,
                actions = {
                    if (!state?.shown.isNullOrEmpty()) {
                        AppBarActions(
                            listOf(
                                AppBar.OverflowAction(
                                    title = stringResource(MR.strings.annotations_export_markdown),
                                    onClick = { exportMarkdown.launch("$exportName.md") },
                                ),
                                AppBar.OverflowAction(
                                    title = stringResource(MR.strings.annotations_export_text),
                                    onClick = { exportText.launch("$exportName.txt") },
                                ),
                            ),
                        )
                    }
                },
            )
        },
    ) { contentPadding ->
        val current = state ?: return@Scaffold
        if (current.all.isEmpty()) {
            EmptyScreen(MR.strings.annotations_empty, Modifier.padding(contentPadding))
            return@Scaffold
        }

        Column(Modifier.padding(contentPadding)) {
            AnnotationFilters(
                filters = filters,
                documents = current.all
                    .map { it.fingerprint }
                    .distinct()
                    .map { fingerprint -> fingerprint to current.documents[fingerprint]?.title }
                    .sortedBy { (_, title) -> title?.lowercase() },
                onFiltersChange = viewModel::setFilters,
            )
            if (current.shown.isEmpty()) {
                Text(
                    text = stringResource(MR.strings.annotations_no_results),
                    modifier = Modifier.padding(16.dp),
                )
            }
            LazyColumn {
                items(current.shown, key = { it.syncId }) { annotation ->
                    AnnotationRow(
                        annotation = annotation,
                        documentTitle = current.documents[annotation.fingerprint]?.title
                            ?: stringResource(MR.strings.annotations_unknown_document),
                        onClick = { viewModel.open(annotation) },
                        trailing = {
                            IconButton(onClick = { editedAnnotationId = annotation.syncId }) {
                                Icon(
                                    imageVector = MaterialSymbols.Rounded.Edit,
                                    contentDescription = stringResource(MR.strings.annotation_edit),
                                )
                            }
                        },
                    )
                }
            }
        }

        val editedAnnotation = current.all.firstOrNull { it.syncId == editedAnnotationId }
        if (editedAnnotation != null) {
            AnnotationEditorSheet(
                annotation = editedAnnotation,
                onColorChange = { viewModel.setColor(editedAnnotation.syncId, it) },
                onNoteChange = { viewModel.setNote(editedAnnotation.syncId, it) },
                onShare = {
                    context.shareAnnotation(editedAnnotation, current.documents[editedAnnotation.fingerprint])
                },
                onDelete = {
                    viewModel.delete(editedAnnotation.syncId)
                    editedAnnotationId = null
                },
                onDismiss = { editedAnnotationId = null },
            )
        }
    }
}

@Composable
private fun AnnotationFilters(
    filters: AnnotationsViewModel.Filters,
    documents: List<Pair<String, String?>>,
    onFiltersChange: (AnnotationsViewModel.Filters) -> Unit,
) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = filters.query,
            onValueChange = { onFiltersChange(filters.copy(query = it)) },
            placeholder = { Text(stringResource(MR.strings.annotations_search)) },
            singleLine = true,
            trailingIcon = if (filters.query.isNotEmpty()) {
                {
                    IconButton(onClick = { onFiltersChange(filters.copy(query = "")) }) {
                        Icon(
                            imageVector = MaterialSymbols.Rounded.Close,
                            contentDescription = stringResource(MR.strings.action_close),
                        )
                    }
                }
            } else {
                null
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val kinds = listOf(
                AnnotationFilter.BOOKMARKS to MR.strings.annotations_filter_bookmarks,
                AnnotationFilter.HIGHLIGHTS to MR.strings.annotations_filter_highlights,
                AnnotationFilter.NOTES to MR.strings.annotations_filter_notes,
                AnnotationFilter.PAGES to MR.strings.annotations_filter_pages,
            )
            kinds.forEach { (kind, label) ->
                FilterChip(
                    selected = filters.kind == kind,
                    onClick = { onFiltersChange(filters.copy(kind = kind.takeIf { filters.kind != kind })) },
                    label = { Text(stringResource(label)) },
                )
            }
            DocumentFilterChip(filters, documents, onFiltersChange)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HighlightColors.forEach { color ->
                ColorDot(
                    color = color,
                    size = 28,
                    selected = filters.color == color,
                    onClick = { onFiltersChange(filters.copy(color = color.takeIf { filters.color != color })) },
                )
            }
        }
    }
}

@Composable
private fun DocumentFilterChip(
    filters: AnnotationsViewModel.Filters,
    documents: List<Pair<String, String?>>,
    onFiltersChange: (AnnotationsViewModel.Filters) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val unknownTitle = stringResource(MR.strings.annotations_unknown_document)
    val selectedTitle = documents.firstOrNull { it.first == filters.fingerprint }?.let { it.second ?: unknownTitle }
    Box {
        FilterChip(
            selected = selectedTitle != null,
            onClick = { expanded = true },
            label = {
                Text(
                    text = selectedTitle ?: stringResource(MR.strings.annotations_all_documents),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(MR.strings.annotations_all_documents)) },
                onClick = {
                    expanded = false
                    onFiltersChange(filters.copy(fingerprint = null))
                },
            )
            documents.forEach { (fingerprint, title) ->
                DropdownMenuItem(
                    text = { Text(title ?: unknownTitle) },
                    onClick = {
                        expanded = false
                        onFiltersChange(filters.copy(fingerprint = fingerprint))
                    },
                )
            }
        }
    }
}
