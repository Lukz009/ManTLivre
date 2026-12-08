package mantlivre.feature.openfile

/** Whether a file name's number is a volume, a chapter, or could be either, as with `#98` or a bare `03`. */
enum class NumberKind { VOLUME, CHAPTER, UNKNOWN }

/** What a file name says: its series, what its number counts and the number as written, such as `03` or `12.5`. */
data class FileNameParts(val series: String, val kind: NumberKind, val number: String)

/**
 * Reads a volume or chapter file's name without extension, so `Vagabond - Volume 20 - Takehiko Inoue` and
 * `Vagabond v.21` both belong to `Vagabond`; what follows the number, such as the author, is left out.
 * Returns null when the name carries no volume or chapter number, or nothing is left before it.
 */
fun parseFileName(fileBaseName: String): FileNameParts? {
    val name = fileBaseName.replace(LEADING_TAGS, "").trim()
    val marked = NUMBER_MARKER.find(name)?.let { match ->
        NumberMatch(match.range.first, kindOf(match.groupValues[1]), match.groupValues[2])
    }
    val number = marked
        ?: TRAILING_NUMBER.find(name)?.let { NumberMatch(it.range.first, NumberKind.UNKNOWN, it.groupValues[1]) }
        ?: return null
    val series = name.substring(0, number.start).trim(*SEPARATORS)
    if (series.isEmpty()) return null
    return FileNameParts(series, number.kind, number.text)
}

private data class NumberMatch(val start: Int, val kind: NumberKind, val text: String)

/** The series a volume or chapter file belongs to; see [parseFileName]. */
fun seriesNameOf(fileBaseName: String): String? = parseFileName(fileBaseName)?.series

private fun kindOf(marker: String): NumberKind {
    val lowercase = marker.lowercase()
    return when {
        lowercase == "#" -> NumberKind.UNKNOWN
        lowercase.startsWith("v") || lowercase == "tomo" -> NumberKind.VOLUME
        else -> NumberKind.CHAPTER
    }
}

/** Folder names that differ only in case or spacing are the same series. */
fun sameSeries(a: String, b: String): Boolean = normalize(a) == normalize(b)

private fun normalize(name: String): String = name.trim().replace(WHITESPACE, " ").lowercase()

/** Release group tags such as `[Group]` that some files start with. */
private val LEADING_TAGS = Regex("""^(\s*\[[^]]*]\s*)+""")

private val NUMBER_MARKER = Regex(
    """(?<![\p{L}\d])(volume|vol|tomo|v|cap[ií]tulo|cap|chapter|ch|#)\.?[\s_]*(\d+(?:\.\d+)?)""",
    RegexOption.IGNORE_CASE,
)

/** A bare number closing the name, as in `Fullmetal Alchemist 03`. */
private val TRAILING_NUMBER = Regex("""[\s\-_]+(\d+(?:\.\d+)?)\s*$""")

private val WHITESPACE = Regex("""\s+""")

private val SEPARATORS = charArrayOf(' ', '-', '_', ',', ':', '.', '(', '[')
