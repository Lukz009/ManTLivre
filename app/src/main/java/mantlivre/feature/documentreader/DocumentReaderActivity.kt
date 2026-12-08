// Readium marks its preferences and input listeners experimental; the version is pinned (TD-007)
@file:OptIn(ExperimentalReadiumApi::class)

package mantlivre.feature.documentreader

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.FragmentFactory
import androidx.fragment.app.commitNow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.base.activity.BaseActivity
import eu.kanade.tachiyomi.util.system.openInBrowser
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.view.setComposeContent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import mantlivre.data.AnnotatedDocument
import mantlivre.data.AnnotationKind
import mantlivre.data.DocumentAnnotation
import mantlivre.feature.annotations.AnnotationEditorSheet
import mantlivre.feature.annotations.DefaultHighlightColor
import mantlivre.feature.annotations.shareAnnotation
import mihon.app.di.appGraph
import org.json.JSONObject
import org.readium.r2.navigator.DecorableNavigator
import org.readium.r2.navigator.Decoration
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.input.InputListener
import org.readium.r2.navigator.input.TapEvent
import org.readium.r2.navigator.preferences.Theme
import org.readium.r2.navigator.util.DirectionalNavigationAdapter
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.util.AbsoluteUrl
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR

/** The reader of text EPUBs, built on Readium and apart from the comic reader (TD-007). */
class DocumentReaderActivity : BaseActivity() {

    companion object {
        private const val NAVIGATOR_TAG = "navigator"

        private const val HIGHLIGHTS = "highlights"
        private const val MENU_HIGHLIGHT = 1
        private const val MENU_NOTE = 2

        /** Opens a book where it was left, or at [locator], a Readium locator in JSON. */
        fun newIntent(context: Context, mangaId: Long, chapterId: Long, locator: String? = null): Intent {
            return Intent(context, DocumentReaderActivity::class.java).apply {
                putExtra("manga", mangaId)
                putExtra("chapter", chapterId)
                locator?.let { putExtra("locator", it) }
            }
        }
    }

    private val viewModel by viewModels<DocumentReaderViewModel> { appGraph.viewModelFactory }

    private var menuVisible by mutableStateOf(false)

    /** The annotation being edited, by id, shown over the book with or without the menu. */
    private var editedAnnotationId by mutableStateOf<String?>(null)

    private val navigator: EpubNavigatorFragment?
        get() = supportFragmentManager.findFragmentByTag(NAVIGATOR_TAG) as? EpubNavigatorFragment

    private val navigatorListener = object : EpubNavigatorFragment.Listener {
        override fun onExternalLinkActivated(url: AbsoluteUrl) {
            openInBrowser(url.toString())
        }
    }

    private val paginationListener = object : EpubNavigatorFragment.PaginationListener {
        override fun onPageChanged(pageIndex: Int, totalPages: Int, locator: Locator) {
            viewModel.onPageChanged(pageIndex, totalPages, locator)
        }
    }

    /** Adds highlighting and noting to the actions shown over selected text. */
    private val selectionActionModeCallback = object : ActionMode.Callback {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            menu.add(Menu.NONE, MENU_HIGHLIGHT, 0, stringResource(MR.strings.document_highlight))
            menu.add(Menu.NONE, MENU_NOTE, 1, stringResource(MR.strings.document_add_note))
            return true
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
            val withNote = when (item.itemId) {
                MENU_HIGHLIGHT -> false
                MENU_NOTE -> true
                else -> return false
            }
            lifecycleScope.launch {
                val navigator = navigator ?: return@launch
                val selection = navigator.currentSelection()
                mode.finish()
                navigator.clearSelection()
                val highlightId = selection?.let { viewModel.addHighlight(it.locator) } ?: return@launch
                if (withNote) editedAnnotationId = highlightId
            }
            return true
        }

        override fun onDestroyActionMode(mode: ActionMode) {}
    }

    private val decorationListener = object : DecorableNavigator.Listener {
        override fun onDecorationActivated(event: DecorableNavigator.OnActivatedEvent): Boolean {
            editedAnnotationId = event.decoration.id
            return true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        registerSecureActivity(this)
        // A navigator restored in super.onCreate comes before the view model can be read, so it starts as a dummy
        // and is replaced once the book is open, at the position the view model kept
        supportFragmentManager.fragmentFactory = EpubNavigatorFragment.createDummyFactory()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val navigatorContainer = FragmentContainerView(this).apply { id = R.id.document_reader_navigator }
        ViewCompat.setOnApplyWindowInsetsListener(navigatorContainer) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = bars.bottom)
            insets
        }
        val menuView = ComposeView(this).apply { isVisible = false }
        setContentView(
            FrameLayout(this).apply {
                addView(navigatorContainer)
                addView(menuView)
            },
        )
        menuView.setComposeContent { Menu() }

        lifecycleScope.launch {
            // Gone while hidden, so touches reach the book
            snapshotFlow { menuVisible || editedAnnotationId != null }.collect { menuView.isVisible = it }
        }

        lifecycleScope.launch { showBook() }
    }

    private suspend fun showBook() {
        when (val state = viewModel.state.first { it !is DocumentReaderViewModel.State.Loading }) {
            is DocumentReaderViewModel.State.Failed -> {
                toast(stringResource(MR.strings.document_open_failed, state.message))
                finish()
            }
            is DocumentReaderViewModel.State.Ready -> {
                supportFragmentManager.fragmentFactory = navigatorFactory(state.book)
                supportFragmentManager.commitNow {
                    replace(R.id.document_reader_navigator, EpubNavigatorFragment::class.java, Bundle(), NAVIGATOR_TAG)
                }
                onNavigatorReady(navigator!!)
            }
            DocumentReaderViewModel.State.Loading -> {}
        }
    }

    private fun navigatorFactory(book: DocumentReaderViewModel.Book): FragmentFactory {
        return EpubNavigatorFactory(book.publication).createFragmentFactory(
            initialLocator = viewModel.locator ?: book.initialLocator,
            initialPreferences = withDefaultTheme(viewModel.epubPreferences.value),
            listener = navigatorListener,
            paginationListener = paginationListener,
            configuration = EpubNavigatorFragment.Configuration(
                selectionActionModeCallback = selectionActionModeCallback,
            ),
        )
    }

    private fun onNavigatorReady(navigator: EpubNavigatorFragment) {
        navigator.addInputListener(DirectionalNavigationAdapter(navigator))
        navigator.addDecorationListener(HIGHLIGHTS, decorationListener)
        navigator.addInputListener(
            object : InputListener {
                // Taps on the edges turn pages, so this one is in the middle
                override fun onTap(event: TapEvent): Boolean {
                    menuVisible = !menuVisible
                    return true
                }
            },
        )
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { navigator.currentLocator.collect(viewModel::onLocatorChanged) }
                launch {
                    viewModel.epubPreferences.collect { navigator.submitPreferences(withDefaultTheme(it)) }
                }
                launch {
                    viewModel.annotations.collect { annotations ->
                        navigator.applyDecorations(annotations.mapNotNull(::highlightDecoration), HIGHLIGHTS)
                    }
                }
            }
        }
    }

    /** A highlight drawn over its text, marked active when it has a note. */
    private fun highlightDecoration(annotation: DocumentAnnotation): Decoration? {
        if (annotation.kind != AnnotationKind.HIGHLIGHT) return null
        val locator = runCatching { Locator.fromJSON(JSONObject(annotation.locator)) }.getOrNull() ?: return null
        val style = Decoration.Style.Highlight(
            tint = annotation.color ?: DefaultHighlightColor,
            isActive = annotation.note != null,
        )
        return Decoration(id = annotation.syncId, locator = locator, style = style)
    }

    private fun goTo(annotation: DocumentAnnotation) {
        val locator = runCatching { Locator.fromJSON(JSONObject(annotation.locator)) }.getOrNull() ?: return
        menuVisible = false
        navigator?.go(locator, animated = false)
    }

    @Composable
    private fun Menu() {
        val state by viewModel.state.collectAsStateWithLifecycle()
        val book = (state as? DocumentReaderViewModel.State.Ready)?.book ?: return
        val annotations by viewModel.annotations.collectAsStateWithLifecycle()

        if (menuVisible) BookMenu(book, annotations)

        val editedAnnotation = annotations.firstOrNull { it.syncId == editedAnnotationId }
        if (editedAnnotation != null) {
            AnnotationEditorSheet(
                annotation = editedAnnotation,
                onColorChange = { viewModel.setAnnotationColor(editedAnnotation.syncId, it) },
                onNoteChange = { viewModel.setAnnotationNote(editedAnnotation.syncId, it) },
                onShare = {
                    val document = AnnotatedDocument(book.fingerprint, book.title, book.author, null, null)
                    shareAnnotation(editedAnnotation, document)
                },
                onDelete = {
                    viewModel.deleteAnnotation(editedAnnotation.syncId)
                    editedAnnotationId = null
                },
                onDismiss = { editedAnnotationId = null },
            )
        }
    }

    @Composable
    private fun BookMenu(book: DocumentReaderViewModel.Book, annotations: List<DocumentAnnotation>) {
        val preferences by viewModel.epubPreferences.collectAsStateWithLifecycle()
        val progress by viewModel.progress.collectAsStateWithLifecycle()
        val currentBookmark by viewModel.currentBookmark.collectAsStateWithLifecycle()

        BackHandler { menuVisible = false }

        DocumentReaderMenu(
            title = book.title,
            progress = progress,
            tableOfContents = book.publication.tableOfContents,
            preferences = withDefaultTheme(preferences),
            onPreferencesChange = viewModel::setEpubPreferences,
            annotations = annotations,
            bookmarked = currentBookmark != null,
            onToggleBookmark = viewModel::toggleBookmark,
            onOpenAnnotation = ::goTo,
            onEditAnnotation = { annotation ->
                menuVisible = false
                editedAnnotationId = annotation.syncId
            },
            onOpenLink = { link ->
                menuVisible = false
                navigator?.go(link, animated = false)
            },
            onHide = { menuVisible = false },
            onBack = ::finish,
        )
    }

    /** Until a theme is picked, the book follows the app's light or dark mode. */
    private fun withDefaultTheme(preferences: EpubPreferences): EpubPreferences {
        if (preferences.theme != null) return preferences
        val night =
            resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        return preferences.copy(theme = if (night) Theme.DARK else Theme.LIGHT)
    }

    override fun onResume() {
        super.onResume()
        viewModel.startReadTimer()
    }

    override fun onPause() {
        viewModel.saveHistory()
        super.onPause()
    }
}
