package mantlivre.feature.documentreader

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

@Inject
@SingleIn(AppScope::class)
class DocumentReaderPreferences(
    preferenceStore: PreferenceStore,
) {
    /** Readium's own JSON of the EPUB settings, so settings it adds later need no migration. */
    val epubPreferences: Preference<String> = preferenceStore.getString("mantlivre_epub_preferences")
}
