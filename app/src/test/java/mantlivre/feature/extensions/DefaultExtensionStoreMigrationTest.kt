package mantlivre.feature.extensions

import eu.kanade.tachiyomi.extension.model.Extension
import io.kotest.matchers.collections.shouldContainExactly
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import mihon.core.migration.MigrationContext
import mihon.domain.extension.interactor.AddExtensionStore
import mihon.domain.extension.model.ExtensionStore
import mihon.domain.extension.repository.ExtensionStoreRepository
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import java.io.IOException

class DefaultExtensionStoreMigrationTest {

    private val context = MigrationContext(dryrun = false, previousVersion = 0)
    private var added = false
    private val preferences = mockk<PreferenceStore> {
        every { getBoolean(Preference.appStateKey(DefaultExtensionStoreMigration.ADDED_KEY), false) } returns
            mockk<Preference<Boolean>> {
                every { get() } answers { added }
                every { set(any()) } answers { added = firstArg() }
            }
    }
    private val repository = FakeStoreRepository()

    private suspend fun TestScope.launchApp() {
        DefaultExtensionStoreMigration(this, preferences, AddExtensionStore(repository))(context)
        advanceUntilIdle()
    }

    @Test
    fun `the store is added once and not again after the user removes it`() = runTest {
        launchApp()
        // The user removes the store; later launches leave it removed
        launchApp()

        repository.inserted shouldContainExactly listOf(DefaultExtensionStoreMigration.KEIYOUSHI_INDEX_URL)
    }

    @Test
    fun `a failed attempt, as when offline, is tried again on the next launch`() = runTest {
        repository.result = Result.failure(IOException("offline"))
        launchApp()
        repository.result = Result.success(Unit)
        launchApp()
        launchApp()

        repository.inserted shouldContainExactly List(2) { DefaultExtensionStoreMigration.KEIYOUSHI_INDEX_URL }
    }

    private class FakeStoreRepository : ExtensionStoreRepository {
        var result: Result<Unit> = Result.success(Unit)
        val inserted = mutableListOf<String>()

        override suspend fun insert(indexUrl: String): Result<Unit> {
            inserted += indexUrl
            return result
        }

        override suspend fun insertFromPreference(indexUrl: String, name: String) = unused()
        override suspend fun upsert(store: ExtensionStore) = unused()
        override suspend fun refreshAll() = unused()
        override suspend fun fetchExtensions(): List<Extension.Available> = unused()
        override suspend fun getAll(): List<ExtensionStore> = unused()
        override fun getAllAsFlow(): Flow<List<ExtensionStore>> = unused()
        override fun getCountAsFlow(): Flow<Long> = unused()
        override suspend fun remove(indexUrl: String) = unused()

        private fun unused(): Nothing = error("Not used by the migration")
    }
}
