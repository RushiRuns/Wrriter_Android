package com.rushi.wrriter.domain

/** A `[[link]]` in a note. [start] to [end] covers the brackets too. */
data class WikiLink(val start: Int, val end: Int, val target: String)

/**
 * Links between notes, written like `[[Note name]]`. A link may have a label
 * (`[[Note name|shown text]]`) or point at a heading (`[[Note name#Heading]]`)
 * or include a folder (`[[Folder/Note name]]`); only the note name is used to
 * find the note, ignoring case, so those forms still open the right note.
 */
object WikiLinks {
    private val link = Regex("""\[\[([^\[\]\n]+?)]]""")

    fun find(text: String): List<WikiLink> =
        link.findAll(text).mapNotNull { match ->
            val target = targetOf(match.groupValues[1]) ?: return@mapNotNull null
            WikiLink(match.range.first, match.range.last + 1, target)
        }.toList()

    /** The link the cursor is in or touching, if any. */
    fun linkAt(text: String, offset: Int): WikiLink? =
        find(text).firstOrNull { offset in it.start..it.end }

    /** The note name a link's inside text points at, or null if it is empty. */
    fun targetOf(inside: String): String? =
        inside.substringBefore('|').substringBefore('#')
            .substringAfterLast('/')
            .trim()
            .removeSuffix(".md")
            .trim()
            .ifEmpty { null }

    /** True if [text] links to a note called [title]. */
    fun links(text: String, title: String): Boolean = firstLinkTo(text, title) != null

    /** The first line of [text] that links to [title], trimmed, or null. */
    fun firstLinkTo(text: String, title: String): String? {
        val hit = find(text).firstOrNull { it.target.equals(title, ignoreCase = true) } ?: return null
        val lineStart = text.lastIndexOf('\n', hit.start - 1) + 1
        val lineEnd = text.indexOf('\n', hit.end).let { if (it < 0) text.length else it }
        return text.substring(lineStart, lineEnd).trim().take(160)
    }
}
