package mantlivre.feature.documentreader

import android.content.Context
import mantlivre.feature.detection.EpubClassifier
import mantlivre.feature.detection.ReaderEngine
import mantlivre.feature.documents.EpubBook
import mihon.core.archive.epubReader
import tachiyomi.core.common.util.system.logcat
import tachiyomi.source.local.io.Format

/**
 * The format for the comic reader, which only shows books of pictures: a text EPUB, from the document folders or
 * the local source, goes to the document reader instead.
 */
fun Format.requireComic(context: Context): Format {
    if (this !is Format.Epub) return this

    val classification = file.epubReader(context).use { EpubClassifier.classify(EpubBook(it).signals()) }
    logcat { "${file.name} opens as ${classification.engine}: ${classification.evidence}" }
    if (classification.engine == ReaderEngine.BOOK) throw TextDocumentException()
    return this
}
