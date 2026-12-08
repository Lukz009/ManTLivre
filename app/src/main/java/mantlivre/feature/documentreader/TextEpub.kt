package mantlivre.feature.documentreader

import android.content.Context
import mantlivre.feature.documents.EpubBook
import mihon.core.archive.epubReader
import tachiyomi.source.local.io.Format

/**
 * The format for the comic reader, which only shows books of pictures: a text EPUB, from the document folders or
 * the local source, goes to the document reader instead.
 */
fun Format.requireComic(context: Context): Format {
    if (this is Format.Epub && file.epubReader(context).use { EpubBook(it).isText() }) {
        throw TextDocumentException()
    }
    return this
}
