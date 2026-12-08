// Readium marks its preferences and input listeners experimental; the version is pinned (TD-007)
@file:OptIn(ExperimentalReadiumApi::class)

package mantlivre.feature.documentreader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AppBar
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.FormatListBulleted
import mihon.icons.materialsymbols.rounded.Add
import mihon.icons.materialsymbols.rounded.Remove
import mihon.icons.materialsymbols.rounded.Settings
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.preferences.Theme
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Link
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import kotlin.math.roundToInt

private enum class Sheet { CONTENTS, APPEARANCE }

/** The bars over the book while the menu is shown, and the contents and appearance sheets they open. */
@Composable
fun DocumentReaderMenu(
    title: String,
    progress: Double?,
    tableOfContents: List<Link>,
    preferences: EpubPreferences,
    onPreferencesChange: (EpubPreferences) -> Unit,
    onOpenLink: (Link) -> Unit,
    onHide: () -> Unit,
    onBack: () -> Unit,
) {
    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember {
                    MutableInteractionSource()
                },
                indication = null,
                onClick = onHide,
            ),
    ) {
        AppBar(
            title = title,
            navigateUp = onBack,
            actions = {
                if (tableOfContents.isNotEmpty()) {
                    IconButton(onClick = { sheet = Sheet.CONTENTS }) {
                        Icon(
                            imageVector = MaterialSymbols.AutoMirroredRounded.FormatListBulleted,
                            contentDescription = stringResource(MR.strings.document_contents),
                        )
                    }
                }
                IconButton(onClick = { sheet = Sheet.APPEARANCE }) {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.Settings,
                        contentDescription = stringResource(MR.strings.document_appearance),
                    )
                }
            },
        )
        if (progress != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(MR.strings.document_progress, (progress * 100).roundToInt()),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(16.dp),
                )
            }
        }
    }

    when (sheet) {
        Sheet.CONTENTS -> ModalBottomSheet(onDismissRequest = { sheet = null }) {
            ContentsList(
                tableOfContents = tableOfContents,
                onOpenLink = {
                    sheet = null
                    onOpenLink(it)
                },
            )
        }
        Sheet.APPEARANCE -> ModalBottomSheet(onDismissRequest = { sheet = null }) {
            AppearanceSettings(preferences, onPreferencesChange)
        }
        null -> {}
    }
}

@Composable
private fun ContentsList(tableOfContents: List<Link>, onOpenLink: (Link) -> Unit) {
    val entries = remember(tableOfContents) { flatten(tableOfContents, depth = 0) }
    LazyColumn(modifier = Modifier.navigationBarsPadding()) {
        items(entries) { (link, depth) ->
            Text(
                text = link.title ?: link.href.toString(),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenLink(link) }
                    .padding(start = 24.dp + 16.dp * depth, end = 24.dp, top = 12.dp, bottom = 12.dp),
            )
        }
    }
}

private fun flatten(links: List<Link>, depth: Int): List<Pair<Link, Int>> {
    return links.flatMap { link -> listOf(link to depth) + flatten(link.children, depth + 1) }
}

private const val MIN_FONT_SIZE = 0.5
private const val MAX_FONT_SIZE = 2.5
private const val FONT_SIZE_STEP = 0.1

@Composable
private fun AppearanceSettings(preferences: EpubPreferences, onPreferencesChange: (EpubPreferences) -> Unit) {
    Column(
        modifier = Modifier
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(text = stringResource(MR.strings.pref_category_theme), style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val themes = listOf(
                Theme.LIGHT to MR.strings.theme_light,
                Theme.SEPIA to MR.strings.document_theme_sepia,
                Theme.DARK to MR.strings.theme_dark,
            )
            themes.forEach { (theme, label) ->
                FilterChip(
                    selected = preferences.theme == theme,
                    onClick = { onPreferencesChange(preferences.copy(theme = theme)) },
                    label = { Text(stringResource(label)) },
                )
            }
        }

        Text(text = stringResource(MR.strings.document_text_size), style = MaterialTheme.typography.titleSmall)
        val fontSize = preferences.fontSize ?: 1.0
        fun changeFontSize(steps: Int) {
            val newSize = ((fontSize + steps * FONT_SIZE_STEP) * 10).roundToInt() / 10.0
            onPreferencesChange(preferences.copy(fontSize = newSize.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE)))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { changeFontSize(-1) }, enabled = fontSize > MIN_FONT_SIZE) {
                Icon(imageVector = MaterialSymbols.Rounded.Remove, contentDescription = null)
            }
            Text(
                text = "${(fontSize * 100).roundToInt()}%",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            IconButton(onClick = { changeFontSize(1) }, enabled = fontSize < MAX_FONT_SIZE) {
                Icon(imageVector = MaterialSymbols.Rounded.Add, contentDescription = null)
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(MR.strings.document_scroll),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = preferences.scroll == true,
                onCheckedChange = { onPreferencesChange(preferences.copy(scroll = it)) },
            )
        }
    }
}
