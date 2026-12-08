package mantlivre.documentreader

import android.content.Context
import android.net.Uri
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.shared.util.toAbsoluteUrl
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser

/** Opens local EPUB files with Readium. Only content and file URIs reach it, so nothing is fetched online. */
class EpubOpener(context: Context) {

    private val httpClient = DefaultHttpClient()
    private val assetRetriever = AssetRetriever(context.contentResolver, httpClient)
    private val publicationOpener = PublicationOpener(
        publicationParser = DefaultPublicationParser(
            context,
            httpClient = httpClient,
            assetRetriever = assetRetriever,
            // PDFs stay with the comic reader (TD-007)
            pdfFactory = null,
        ),
    )

    /** The publication of [uri], which the caller must close. */
    suspend fun open(uri: Uri): Publication {
        val url = uri.toAbsoluteUrl() ?: throw EpubOpenException("Not an absolute URI: $uri")
        val asset = assetRetriever.retrieve(url)
            .getOrElse { throw EpubOpenException(it.message) }
        val publication = publicationOpener.open(asset, allowUserInteraction = false)
            .getOrElse {
                asset.close()
                throw EpubOpenException(it.message)
            }
        if (!publication.conformsTo(Publication.Profile.EPUB)) {
            publication.close()
            throw EpubOpenException("Not an EPUB: $uri")
        }
        return publication
    }
}

class EpubOpenException(message: String) : Exception(message)
