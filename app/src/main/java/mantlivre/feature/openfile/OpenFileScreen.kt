package mantlivre.feature.openfile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.more.settings.screen.SettingsDataScreen
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.serialization.Serializable
import mantlivre.feature.detection.IdentifiedFormat
import mihon.core.navigation.LocalNavigator
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Folder
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen

@Serializable
data class OpenFileRoute(val uri: String) : NavKey

fun EntryProviderScope<NavKey>.openFileEntries() {
    entry<OpenFileRoute> { route ->
        OpenFileScreen(route.uri)
    }
}

/**
 * MIME types offered in the picker. File managers often report comic archives as octet-stream, so that is offered
 * too and the extension decides afterwards.
 */
private val PICKABLE_MIME_TYPES = arrayOf(
    "application/pdf",
    "application/epub+zip",
    "application/zip",
    "application/vnd.comicbook+zip",
    "application/vnd.comicbook-rar",
    "application/x-cbr",
    "application/vnd.rar",
    "application/x-rar-compressed",
    "application/x-7z-compressed",
    "application/x-tar",
    "application/octet-stream",
)

/** Returns an action that lets the user pick a file and then opens it in the reader. */
@Composable
fun rememberOpenFileAction(): () -> Unit {
    val navigator = LocalNavigator.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) navigator.push(OpenFileRoute(uri.toString()))
    }
    return { launcher.launch(PICKABLE_MIME_TYPES) }
}

@Composable
private fun OpenFileScreen(uri: String) {
    val context = LocalContext.current
    val navigator = LocalNavigator.current

    val viewModel = assistedMetroViewModel<OpenFileViewModel, OpenFileViewModel.Factory> { create(uri = uri) }
    val state by viewModel.state.collectAsState()

    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.action_open_file),
                navigateUp = navigator::pop,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { contentPadding ->
        val modifier = Modifier.padding(contentPadding)
        when (val result = state) {
            null, is ImportLocalFile.Result.Opened -> LoadingScreen(modifier)
            is ImportLocalFile.Result.Unsupported -> {
                val named = result.identified as? IdentifiedFormat.Unsupported
                val message = listOfNotNull(
                    named?.let { stringResource(MR.strings.document_format_unsupported, it.formatName) },
                    stringResource(MR.strings.open_file_unsupported),
                ).joinToString("\n")
                EmptyScreen(message = message, modifier = modifier)
            }
            ImportLocalFile.Result.NoStorage -> EmptyScreen(
                stringRes = MR.strings.open_file_no_storage,
                modifier = modifier,
                actions = listOf(
                    EmptyScreenAction(
                        stringRes = MR.strings.pref_storage_location,
                        icon = MaterialSymbols.Rounded.Folder,
                        onClick = { navigator.replace(SettingsDataScreen) },
                    ),
                ),
            )
            is ImportLocalFile.Result.Failed -> EmptyScreen(
                message = listOfNotNull(
                    stringResource(MR.strings.open_file_failed),
                    result.error.message,
                ).joinToString("\n\n"),
                modifier = modifier,
            )
        }
    }

    LaunchedEffect(state) {
        val opened = state as? ImportLocalFile.Result.Opened ?: return@LaunchedEffect
        navigator.pop()
        opened.addedTo?.let { context.toast(context.stringResource(MR.strings.open_file_added_to_work, it)) }
        context.startActivity(ReaderActivity.newIntent(context, opened.mangaId, opened.chapterId))
    }
}
