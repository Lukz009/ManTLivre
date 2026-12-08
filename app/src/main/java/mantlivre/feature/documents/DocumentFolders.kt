package mantlivre.feature.documents

import android.content.Context
import android.content.Intent
import android.net.Uri
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import tachiyomi.core.common.preference.PreferenceStore

/** The folders the user picked for documents, read through a lasting permission on each. */
@Inject
@SingleIn(AppScope::class)
class DocumentFolders(
    private val context: Context,
    preferenceStore: PreferenceStore,
) {

    private val folders = preferenceStore.getStringSet("mantlivre_document_folders", emptySet())

    /** Category new documents go to, created on the first scan. Null once the user deletes it. */
    internal val categoryId = preferenceStore.getLong("mantlivre_documents_category_id", NO_CATEGORY)

    fun subscribe(): Flow<Set<String>> = folders.changes()

    fun get(): Set<String> = folders.get()

    fun add(treeUri: Uri) {
        context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        folders.set(folders.get() + treeUri.toString())
    }

    // The permission is kept, since the same folder may also be the app's storage location
    fun remove(treeUri: String) {
        folders.set(folders.get() - treeUri)
    }

    internal companion object {
        const val NO_CATEGORY = -1L
    }
}
