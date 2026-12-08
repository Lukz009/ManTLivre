package mantlivre.feature.documentreader

/** Thrown by the comic reader's loader for a text book, which [DocumentReaderActivity] opens instead. */
class TextDocumentException : Exception("A text document opens in the document reader")
