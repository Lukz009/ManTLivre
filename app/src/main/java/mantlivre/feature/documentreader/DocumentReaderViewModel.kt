// Readium marks its preferences and input listeners experimental; the version is pinned (TD-007)
@file:OptIn(ExperimentalReadiumApi::class)

package mantlivre.feature.documentreader

import android.content.Context
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.domain.source.interactor.GetIncognitoState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import logcat.LogPriority
import mantlivre.data.AnnotatedDocument
import mantlivre.data.AnnotationKind
import mantlivre.data.AnnotationRepository
import mantlivre.data.DocumentAnnotation
import mantlivre.data.DocumentFileRepository
import mantlivre.data.DocumentProgressRepository
import mantlivre.documentreader.EpubOpener
import mantlivre.feature.annotations.DefaultHighlightColor
import mantlivre.feature.documents.DocumentSource
import mantlivre.feature.documents.documentFingerprintOf
import mihon.core.metro.AppCoroutineScope
import org.json.JSONObject
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.epub.EpubPreferencesSerializer
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.indexOfFirstWithHref
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.history.interactor.UpsertHistory
import tachiyomi.domain.history.model.HistoryUpdate
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.i18n.MR
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.io.Format
import java.util.UUID
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Opens a text EPUB of the document folders and writes where it was left: the Readium locator for this reader, and
 * the chapter's page and read state plus the history, so the library, history and status work as for comics.
 */
@AssistedInject
class DocumentReaderViewModel(
    @Assisted savedState: SavedStateHandle,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val context: Context,
    private val getManga: GetManga,
    private val getChapter: GetChapter,
    private val getIncognitoState: GetIncognitoState,
    private val updateChapter: UpdateChapter,
    private val upsertHistory: UpsertHistory,
    private val sourceManager: SourceManager,
    private val documentFileRepository: DocumentFileRepository,
    private val documentProgressRepository: DocumentProgressRepository,
    private val annotationRepository: AnnotationRepository,
    private val documentReaderPreferences: DocumentReaderPreferences,
) : ViewModel() {

    @AssistedFactory
    @ViewModelAssistedFactoryKey(DocumentReaderViewModel::class)
    @ContributesIntoMap(AppScope::class)
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): DocumentReaderViewModel {
            return create(extras.createSavedStateHandle())
        }

        fun create(@Assisted savedState: SavedStateHandle): DocumentReaderViewModel
    }

    sealed interface State {
        data object Loading : State
        data class Failed(val message: String) : State
        class Ready(val book: Book) : State
    }

    class Book(
        val title: String,
        val author: String?,
        val chapterId: Long,
        val fingerprint: String,
        val publication: Publication,
        val initialLocator: Locator?,
        val incognito: Boolean,
        read: Boolean,
    ) {
        var read: Boolean = read
            internal set
    }

    private val mangaId = savedState.get<Long>("manga") ?: -1L
    private val chapterId = savedState.get<Long>("chapter") ?: -1L

    /** A place to open at instead of where the book was left, such as an annotation picked from the list. */
    private val requestedLocator = savedState.get<String>("locator")

    private val mutableState = MutableStateFlow<State>(State.Loading)
    val state: StateFlow<State> = mutableState.asStateFlow()

    private val book: Book? get() = (state.value as? State.Ready)?.book

    private val serializer = EpubPreferencesSerializer()
    private val mutableEpubPreferences = MutableStateFlow(readEpubPreferences())
    val epubPreferences: StateFlow<EpubPreferences> = mutableEpubPreferences.asStateFlow()

    /** The latest position, which a recreated navigator starts at. */
    var locator: Locator? = null
        private set

    private val mutableProgress = MutableStateFlow<Double?>(null)
    val progress: StateFlow<Double?> = mutableProgress.asStateFlow()

    private val currentLocator = MutableStateFlow<Locator?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val annotations: StateFlow<List<DocumentAnnotation>> = state
        .map { (it as? State.Ready)?.book?.fingerprint }
        .distinctUntilChanged()
        .flatMapLatest { fingerprint ->
            if (fingerprint == null) flowOf(emptyList()) else annotationRepository.subscribeForDocument(fingerprint)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The bookmark on the page being read, if there's one. */
    val currentBookmark: StateFlow<DocumentAnnotation?> = combine(annotations, currentLocator) { annotations, locator ->
        locator ?: return@combine null
        annotations.firstOrNull { it.kind == AnnotationKind.BOOKMARK && isSamePage(it.locator, locator) }
    }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val progressWrites = Mutex()
    private var readStartTime: Instant? = null

    init {
        viewModelScope.launch(Dispatchers.IO) { open() }
    }

    private suspend fun open() {
        try {
            val manga = getManga.await(mangaId) ?: error("Requested manga of id $mangaId not found")
            val chapter = getChapter.await(chapterId) ?: error("Requested chapter of id $chapterId not found")
            val (uri, fingerprint) = when (val source = sourceManager.get(manga.source)) {
                is DocumentSource -> {
                    val file = documentFileRepository.get(chapter.url)
                        ?.takeIf { !it.missing }
                        ?: error(context.stringResource(MR.strings.document_missing))
                    file.uri.toUri() to file.fingerprint
                }
                // Keyed by content too, so the position follows the book if it later moves to a document folder
                is LocalSource -> {
                    val format = source.getFormat(chapter.toSChapter()) as? Format.Epub
                        ?: error("Chapter ${chapter.url} is not an EPUB")
                    val file = format.file
                    file.uri to context.documentFingerprintOf(file.uri, file.length())
                }
                else -> error("Source ${manga.source} has no document files")
            }

            val publication = EpubOpener(context).open(uri)
            val savedLocator = documentProgressRepository.get(fingerprint)
                ?.let { Locator.fromJSON(JSONObject(it)) }
            val startLocator = requestedLocator?.let { Locator.fromJSON(JSONObject(it)) } ?: savedLocator

            locator = startLocator
            // Refreshed on each opening, so the annotations list opens this book from where it's found now
            annotationRepository.putDocument(
                AnnotatedDocument(fingerprint, manga.title, manga.author, mangaId = manga.id, chapterId = chapter.id),
                updatedAt = Clock.System.now().toEpochMilliseconds(),
            )
            mutableState.value = State.Ready(
                Book(
                    title = manga.title,
                    author = manga.author,
                    chapterId = chapter.id,
                    fingerprint = fingerprint,
                    publication = publication,
                    initialLocator = startLocator,
                    incognito = getIncognitoState.await(manga.source),
                    read = chapter.read,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            mutableState.value = State.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    fun onLocatorChanged(newLocator: Locator) {
        val book = book ?: return
        locator = newLocator
        currentLocator.value = newLocator
        mutableProgress.value = newLocator.locations.totalProgression
        // Scrolled books have no pages, so reaching the end of the last resource is the end
        val endOfLastResource = isLastResource(book, newLocator) && (newLocator.locations.progression ?: 0.0) >= 0.99
        if (book.incognito) return

        // On the app scope, so the last position is written even when the reader is closing
        appScope.launch(Dispatchers.IO) {
            progressWrites.withLock {
                documentProgressRepository.put(
                    fingerprint = book.fingerprint,
                    locator = newLocator.toJSON().toString(),
                    updatedAt = Clock.System.now().toEpochMilliseconds(),
                )
                val position = newLocator.locations.position ?: 1
                updateChapter.await(
                    ChapterUpdate(book.chapterId) {
                        lastPageRead = position - 1
                        if (endOfLastResource) read = true
                    },
                )
                if (endOfLastResource) book.read = true
            }
        }
    }

    /** A turned page, whose index within its resource tells when the last page of the book is reached. */
    fun onPageChanged(pageIndex: Int, totalPages: Int, pageLocator: Locator) {
        val book = book ?: return
        if (book.incognito || book.read) return
        if (!isLastResource(book, pageLocator) || pageIndex < totalPages - 1) return

        book.read = true
        appScope.launch(Dispatchers.IO) {
            progressWrites.withLock { updateChapter.await(ChapterUpdate(book.chapterId) { read = true }) }
        }
    }

    /** Readium splits a book in positions of about a page; a bookmark marks the position it was added at. */
    private fun isSamePage(bookmarkLocator: String, here: Locator): Boolean {
        val bookmark = runCatching { Locator.fromJSON(JSONObject(bookmarkLocator)) }.getOrNull() ?: return false
        val position = here.locations.position ?: return false
        return bookmark.href == here.href && bookmark.locations.position == position
    }

    private fun isLastResource(book: Book, locator: Locator): Boolean {
        val readingOrder = book.publication.readingOrder
        return readingOrder.indexOfFirstWithHref(locator.href) == readingOrder.lastIndex
    }

    fun toggleBookmark() {
        val book = book ?: return
        val here = locator ?: return
        val bookmark = currentBookmark.value
        appScope.launch {
            if (bookmark != null) {
                annotationRepository.delete(bookmark.syncId, Clock.System.now().toEpochMilliseconds())
            } else {
                annotationRepository.add(newAnnotation(book, AnnotationKind.BOOKMARK, here, color = null))
            }
        }
    }

    /** Highlights the selected text and returns the new highlight's id, before it's written. */
    fun addHighlight(selection: Locator): String? {
        val book = book ?: return null
        // A selection has its place in its chapter but not always in the book; it's on the page being read
        val place = locator
        val selectionWithPlace = selection.copy(
            title = selection.title ?: place?.title,
            locations = selection.locations.copy(
                totalProgression = selection.locations.totalProgression ?: place?.locations?.totalProgression,
            ),
        )
        val highlight = newAnnotation(book, AnnotationKind.HIGHLIGHT, selectionWithPlace, DefaultHighlightColor)
        appScope.launch { annotationRepository.add(highlight) }
        return highlight.syncId
    }

    private fun newAnnotation(book: Book, kind: AnnotationKind, at: Locator, color: Int?): DocumentAnnotation {
        val now = Clock.System.now().toEpochMilliseconds()
        return DocumentAnnotation(
            syncId = UUID.randomUUID().toString(),
            fingerprint = book.fingerprint,
            kind = kind,
            locator = at.toJSON().toString(),
            progression = at.locations.totalProgression ?: 0.0,
            chapterTitle = at.title,
            selectedText = at.text.highlight?.takeIf { kind == AnnotationKind.HIGHLIGHT },
            note = null,
            color = color,
            createdAt = now,
            updatedAt = now,
        )
    }

    fun setAnnotationNote(syncId: String, note: String) {
        appScope.launch { annotationRepository.setNote(syncId, note, Clock.System.now().toEpochMilliseconds()) }
    }

    fun setAnnotationColor(syncId: String, color: Int) {
        appScope.launch { annotationRepository.setColor(syncId, color, Clock.System.now().toEpochMilliseconds()) }
    }

    fun deleteAnnotation(syncId: String) {
        appScope.launch { annotationRepository.delete(syncId, Clock.System.now().toEpochMilliseconds()) }
    }

    fun startReadTimer() {
        readStartTime = Clock.System.now()
    }

    /** Saves the reading session to the history, on the app scope so it's written even when the reader is closing. */
    fun saveHistory() {
        val book = book ?: return
        val startTime = readStartTime ?: return
        readStartTime = null
        if (book.incognito) return

        val endTime = Clock.System.now()
        val sessionReadDuration = (endTime - startTime).inWholeMilliseconds
        appScope.launch { upsertHistory.await(HistoryUpdate(book.chapterId, endTime, sessionReadDuration)) }
    }

    fun setEpubPreferences(preferences: EpubPreferences) {
        mutableEpubPreferences.value = preferences
        documentReaderPreferences.epubPreferences.set(serializer.serialize(preferences))
    }

    private fun readEpubPreferences(): EpubPreferences {
        val json = documentReaderPreferences.epubPreferences.get()
        if (json.isEmpty()) return EpubPreferences()
        return try {
            serializer.deserialize(json)
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Discarding unreadable EPUB settings" }
            EpubPreferences()
        }
    }

    override fun onCleared() {
        book?.publication?.close()
    }
}
