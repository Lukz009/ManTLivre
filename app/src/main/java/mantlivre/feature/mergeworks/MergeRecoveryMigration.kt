package mantlivre.feature.mergeworks

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import mihon.core.migration.Migration
import mihon.core.migration.MigrationContext
import tachiyomi.core.common.util.system.logcat

/** On every launch, finishes or rolls back a "Join works" the app was closed in the middle of. */
@Inject
@ContributesIntoSet(AppScope::class)
class MergeRecoveryMigration(
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val mergeWorks: MergeWorks,
) : Migration {
    override val version: Float = Migration.ALWAYS

    override suspend fun invoke(migrationContext: MigrationContext): Boolean {
        // Moving files can take a while, and the first screen waits on the migrations
        appScope.launch {
            try {
                mergeWorks.engine.recover()
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Couldn't recover an interrupted merge" }
            }
        }
        return true
    }
}
