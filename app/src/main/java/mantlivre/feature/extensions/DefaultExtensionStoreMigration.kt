package mantlivre.feature.extensions

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import mihon.core.migration.Migration
import mihon.core.migration.MigrationContext
import mihon.domain.extension.interactor.AddExtensionStore
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.util.system.logcat

/**
 * Adds the Keiyoushi extension store once, so a new install can browse sources right away (TD-011). Once added it's
 * never added again, so a user who removes it keeps it removed; while offline it retries on the next launch.
 */
@Inject
@ContributesIntoSet(AppScope::class)
class DefaultExtensionStoreMigration(
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val preferenceStore: PreferenceStore,
    private val addExtensionStore: AddExtensionStore,
) : Migration {
    override val version: Float = Migration.ALWAYS

    private val added get() = preferenceStore.getBoolean(Preference.appStateKey(ADDED_KEY), false)

    override suspend fun invoke(migrationContext: MigrationContext): Boolean {
        if (added.get()) return true
        // Off the migration chain, which the app waits on before showing its first screen
        appScope.launch {
            addExtensionStore(KEIYOUSHI_INDEX_URL)
                .onSuccess { added.set(true) }
                .onFailure { logcat(LogPriority.WARN, it) { "Couldn't add the default extension store" } }
        }
        return true
    }

    companion object {
        const val KEIYOUSHI_INDEX_URL = "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.min.json"
        internal const val ADDED_KEY = "mantlivre_default_extension_store_added"
    }
}
