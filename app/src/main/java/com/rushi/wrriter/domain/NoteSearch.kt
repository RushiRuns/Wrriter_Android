package com.rushi.wrriter.domain

/** One note that matched a search. [note]'s preview holds the [snippet]. */
data class SearchHit(
    val note: Note,
    /** The folders between the vault's top folder and the note, like "Journal / 2026". Empty at the top. */
    val folderPath: String,
    val snippet: String,
    /** True if every search word is in the note's name, which ranks it higher. */
    val inTitle: Boolean,
)

/** What a search has found so far. [finished] is false while it is still going. */
data class SearchResults(
    val hits: List<SearchHit>,
    val finished: Boolean,
    /** True if there were more matches than were kept. */
    val limited: Boolean = false,
)

data class NoteMatch(val snippet: String, val inTitle: Boolean)

/**
 * Finds notes by name and text. A note matches when every word of the query is
 * somewhere in its name or text, in any order, ignoring case.
 */
object NoteSearch {
    const val MAX_RESULTS = 100
    const val MIN_QUERY_LENGTH = 2

    private const val BEFORE = 40
    private const val AFTER = 80

    private val spaces = Regex("\\s+")

    fun words(query: String): List<String> =
        query.trim().split(spaces).filter { it.isNotEmpty() }.distinct()

    /** Null if [title] and [content] don't have every word. */
    fun match(title: String, content: String, words: List<String>): NoteMatch? {
        if (words.isEmpty()) return null
        if (!words.all { title.contains(it, ignoreCase = true) || content.contains(it, ignoreCase = true) }) {
            return null
        }
        val inTitle = words.all { title.contains(it, ignoreCase = true) }
        // The line shown comes from the text, not the hidden properties block.
        val body = FrontMatter.split(content).body
        val first = words.map { body.indexOf(it, ignoreCase = true) }.filter { it >= 0 }.minOrNull()
        val snippet = if (first != null) around(body, first) else opening(body)
        return NoteMatch(snippet, inTitle)
    }

    /** Where each word is in [text], for highlighting. */
    fun ranges(text: String, words: List<String>): List<IntRange> = words.flatMap { word ->
        buildList {
            var from = 0
            while (true) {
                val at = text.indexOf(word, from, ignoreCase = true)
                if (at < 0) break
                add(at until at + word.length)
                from = at + word.length
            }
        }
    }

    private fun around(content: String, at: Int): String {
        var start = (at - BEFORE).coerceAtLeast(0)
        var end = (at + AFTER).coerceAtMost(content.length)
        // Don't cut an emoji or other surrogate pair in half.
        if (start > 0 && content[start].isLowSurrogate()) start++
        if (end < content.length && content[end].isLowSurrogate()) end--
        val text = content.substring(start, end).replace(spaces, " ").trim()
        return (if (start > 0) "…" else "") + text + (if (end < content.length) "…" else "")
    }

    private fun opening(content: String): String =
        content.lineSequence()
            .map { it.trim().trimStart('#').trim() }
            .firstOrNull { it.isNotEmpty() }
            .orEmpty()
            .take(AFTER + BEFORE)
}
