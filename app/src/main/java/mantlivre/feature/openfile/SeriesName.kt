package mantlivre.feature.openfile

/**
 * Finds the series a volume or chapter file belongs to from its name without extension, so
 * `Vagabond - Volume 20 - Takehiko Inoue` and `Vagabond - Volume 21 - Takehiko Inoue` land in one work, `Vagabond`.
 * Returns null when the name carries no volume or chapter number, or nothing is left before it.
 */
fun seriesNameOf(fileBaseName: String): String? {
    val name = fileBaseName.replace(LEADING_TAGS, "").trim()
    val marker = NUMBER_MARKER.find(name) ?: TRAILING_NUMBER.find(name) ?: return null
    val series = name.substring(0, marker.range.first).trim(*SEPARATORS)
    return series.ifEmpty { null }
}

/** Folder names that differ only in case or spacing are the same series. */
fun sameSeries(a: String, b: String): Boolean = normalize(a) == normalize(b)

private fun normalize(name: String): String = name.trim().replace(WHITESPACE, " ").lowercase()

/** Release group tags such as `[Group]` that some files start with. */
private val LEADING_TAGS = Regex("""^(\s*\[[^]]*]\s*)+""")

private val NUMBER_MARKER = Regex(
    """(?<![\p{L}\d])(volume|vol\.?|tomo|v|cap[ií]tulo|cap\.?|chapter|ch\.?|#)[\s_]*\d+""",
    RegexOption.IGNORE_CASE,
)

/** A bare number closing the name, as in `Fullmetal Alchemist 03`. */
private val TRAILING_NUMBER = Regex("""[\s\-_]+\d+(\.\d+)?\s*$""")

private val WHITESPACE = Regex("""\s+""")

private val SEPARATORS = charArrayOf(' ', '-', '_', ',', ':', '.', '(', '[')
