package com.rushi.wrriter.domain.markdown

/** Web addresses in a note, found by the same rules as the desktop app. */
object Links {
    // Not in the middle of a word, an email address or a path.
    private val bare = Regex("""(?<![\p{L}\p{N}/@.\-])(?:https?://|www\.)[^\s<>"'`]+""", RegexOption.IGNORE_CASE)

    // Signs that end a sentence or close formatting, not an address.
    private const val TRAILING = "?!.,:;*_~'\""

    private val scheme = Regex("""^[a-zA-Z][a-zA-Z0-9+.\-]*:""")
    private val openable = Regex("""^(https?://|mailto:)""", RegexOption.IGNORE_CASE)

    /** Where the bare addresses in [line] are. */
    fun findBare(line: CharSequence): List<IntRange> = bare.findAll(line).mapNotNull { match ->
        var end = match.value.length
        while (end > 0) {
            val last = match.value[end - 1]
            val cut = when (last) {
                in TRAILING -> true
                ')' -> isUnopened(match.value, end, '(', ')')
                ']' -> isUnopened(match.value, end, '[', ']')
                '}' -> isUnopened(match.value, end, '{', '}')
                else -> false
            }
            if (!cut) break
            end--
        }
        val url = match.value.substring(0, end)
        // "http://" or "www." with nothing after it isn't an address yet.
        val rest = if (url.startsWith("www.", ignoreCase = true)) url.drop(4) else url.substringAfter("://", "")
        if (rest.isEmpty()) null else match.range.first until match.range.first + end
    }.toList()

    private fun isUnopened(url: String, end: Int, open: Char, close: Char): Boolean {
        var depth = 0
        for (i in 0 until end) {
            if (url[i] == open) depth++ else if (url[i] == close) depth--
        }
        return depth < 0
    }

    /** What to hand the browser for [address], or null if it isn't one to open
     *  outside the app: a file in the vault, or a scheme that could do harm. */
    fun webAddress(address: String): String? = when {
        openable.containsMatchIn(address) -> address
        address.startsWith("www.", ignoreCase = true) -> "https://$address"
        else -> null
    }

    /** The name of the note a `[text](folder/Note.md)` link points at, or null. */
    fun noteTarget(address: String): String? {
        if (scheme.containsMatchIn(address)) return null
        val path = address.substringBefore('#').trim('<', '>')
        if (!path.endsWith(".md", ignoreCase = true)) return null
        return decodePercent(path.substringAfterLast('/').dropLast(3)).ifBlank { null }
    }

    private fun decodePercent(text: String): String = runCatching {
        // A plus sign is itself in a path.
        java.net.URLDecoder.decode(text.replace("+", "%2B"), "UTF-8")
    }.getOrDefault(text)
}
