package mantlivre.feature.documents

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import mihon.core.navigation.LocalNavigator
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Add
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.Folder
import mihon.icons.materialsymbols.rounded.Refresh
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen

@Serializable
data object DocumentFoldersRoute : NavKey

fun EntryProviderScope<NavKey>.documentFoldersEntries() {
    entry<DocumentFoldersRoute> { DocumentFoldersScreen() }
}

/** Returns an action that opens the document folders. */
@Composable
fun rememberDocumentFoldersAction(): () -> Unit {
    val navigator = LocalNavigator.current
    return { navigator.push(DocumentFoldersRoute) }
}

/** Looks for new documents the first time the library is shown after the app starts. */
@Composable
fun ScanDocumentFoldersOnLaunch() {
    val viewModel = metroViewModel<DocumentFoldersViewModel>()
    LaunchedEffect(Unit) { viewModel.scanOnLaunch() }
}

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class)
class DocumentFoldersViewModel(
    private val context: Context,
    private val documentFolders: DocumentFolders,
    private val documentScanner: DocumentScanner,
) : ViewModel() {

    val folders = documentFolders.subscribe()
        .map { uris -> uris.map { DocumentFolder(it, nameOf(it)) }.sortedBy { it.name.lowercase() } }
        .flowOn(Dispatchers.IO)

    val isScanning = documentScanner.isScanning

    fun add(treeUri: Uri) {
        documentFolders.add(treeUri)
        documentScanner.scanInBackground()
    }

    /** Scans again, so the folder's files are marked missing instead of lingering as present. */
    fun remove(folder: DocumentFolder) {
        documentFolders.remove(folder.uri)
        documentScanner.scanInBackground()
    }

    fun scan() = documentScanner.scanInBackground()

    fun scanOnLaunch() = documentScanner.scanOnLaunch()

    private fun nameOf(uri: String): String = UniFile.fromUri(context, uri.toUri())?.name ?: uri
}

data class DocumentFolder(val uri: String, val name: String)

@Composable
private fun DocumentFoldersScreen() {
    val navigator = LocalNavigator.current
    val viewModel = metroViewModel<DocumentFoldersViewModel>()
    val folders by viewModel.folders.collectAsState(initial = null)
    val isScanning by viewModel.isScanning.collectAsState()

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.add(uri)
    }

    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.document_folders),
                navigateUp = navigator::pop,
                scrollBehavior = scrollBehavior,
                actions = {
                    AppBarActions(
                        listOf(
                            AppBar.Action(
                                title = stringResource(MR.strings.document_folders_scan),
                                icon = MaterialSymbols.Rounded.Refresh,
                                onClick = viewModel::scan,
                                enabled = !isScanning && !folders.isNullOrEmpty(),
                            ),
                        ),
                    )
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                text = { Text(stringResource(MR.strings.document_folders_add)) },
                icon = { Icon(imageVector = MaterialSymbols.Rounded.Add, contentDescription = null) },
                onClick = { pickFolder.launch(null) },
            )
        },
    ) { contentPadding ->
        val currentFolders = folders ?: return@Scaffold
        if (currentFolders.isEmpty()) {
            EmptyScreen(MR.strings.document_folders_empty, Modifier.padding(contentPadding))
            return@Scaffold
        }

        Column(Modifier.padding(contentPadding)) {
            if (isScanning) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            Text(
                text = stringResource(MR.strings.document_folders_summary),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyColumn {
                items(currentFolders, key = { it.uri }) { folder ->
                    ListItem(
                        leadingContent = {
                            Icon(imageVector = MaterialSymbols.Rounded.Folder, contentDescription = null)
                        },
                        trailingContent = {
                            IconButton(onClick = { viewModel.remove(folder) }) {
                                Icon(
                                    imageVector = MaterialSymbols.Rounded.Delete,
                                    contentDescription = stringResource(MR.strings.action_delete),
                                )
                            }
                        },
                    ) {
                        Text(folder.name)
                    }
                }
            }
        }
    }
}
