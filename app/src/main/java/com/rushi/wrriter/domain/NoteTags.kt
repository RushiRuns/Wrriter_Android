package com.rushi.wrriter.domain

/**
 * The tags of whole notes. A properties block is changed only in its `tags` key,
 * written the way the desktop app writes it; every other line stays as it is.
 * A "header" here is [FrontMatter.Parts.header].
 */
object NoteTags {
    private val tagsKey = Regex("""^[ \t]*tags[ \t]*:""")
    private val item = Regex("""^([ \t]*)-[ \t]+(.*)$""")

    /** The header's lines, and which of them closes the block. */
    private fun lines(header: String): Pair<List<String>, Int>? {
        val lines = header.split('\n')
        val close = (1..lines.lastIndex).firstOrNull { lines[it].trimEnd() == "---" } ?: return null
        return lines to close
    }

    /** A block the desktop would not touch either, such as an unclosed list. */
    fun isBroken(header: String): Boolean {
        if (header.isEmpty()) return false
        val (lines, close) = lines(header) ?: return true
        return lines.subList(1, close).any { line ->
            val text = line.trim()
            val continues = line.startsWith(" ") || line.startsWith("\t") || line.startsWith("-")
            text.isNotEmpty() && !text.startsWith("#") && !continues &&
                (('[' in text && ']' !in text) || ':' !in line)
        }
    }

    private fun unquoted(value: String) = value.trim().trim('"', '\'')

    /** The tags the properties block lists. */
    fun listed(header: String): List<String> {
        if (header.isEmpty() || isBroken(header)) return emptyList()
        val (lines, close) = lines(header) ?: return emptyList()
        val at = (1 until close).firstOrNull { tagsKey.containsMatchIn(lines[it]) } ?: return emptyList()
        val value = lines[at].substringAfter(':').trim()
        return when {
            value.startsWith("[") && value.endsWith("]") ->
                value.drop(1).dropLast(1).split(',').map(::unquoted).filter { it.isNotEmpty() }
            value.isNotEmpty() -> listOf(unquoted(value))
            else -> (at + 1 until close)
                .asSequence()
                .map { item.find(lines[it]) }
                .takeWhile { it != null }
                .map { unquoted(it!!.groupValues[2]) }
                .toList()
        }
    }

    /** [header] listing [tags], or null if it can't be safely changed. */
    fun withListed(header: String, tags: List<String>): String? {
        if (header.isEmpty()) {
            if (tags.isEmpty()) return header
            return "---\ntags:\n" + tags.joinToString("") { "  - $it\n" } + "---\n"
        }
        if (isBroken(header)) return null
        val (found, close) = lines(header) ?: return null
        val lines = found.toMutableList()
        val at = (1 until close).firstOrNull { tagsKey.containsMatchIn(lines[it]) }
        if (at == null) {
            if (tags.isNotEmpty()) lines.addAll(close, listOf("tags:") + tags.map { "  - $it" })
        } else if (lines[at].substringAfter(':').isNotBlank()) {
            // A list item under a one-line value would not be valid.
            lines[at] = "tags: [${tags.joinToString(", ")}]"
        } else {
            var end = at + 1
            while (end < close && item.containsMatchIn(lines[end])) end++
            val indent = if (end > at + 1) item.find(lines[at + 1])!!.groupValues[1] else "  "
            val old = lines.subList(at + 1, end)
            old.clear()
            old.addAll(tags.map { "$indent- $it" })
        }
        return lines.joinToString("\n")
    }

    /** Every tag of a note: those listed, then those typed. */
    fun of(content: String): List<String> = InlineTags.unique(
        listed(FrontMatter.split(content).header) + InlineTags.find(content).map { it.tag },
    )

    private fun changed(
        content: String,
        inList: (List<String>) -> List<String>,
        inText: (String) -> String?,
    ): String {
        // The block is left alone by this, so it is split off afterwards.
        val parts = FrontMatter.split(InlineTags.rewrite(content, inText))
        val tags = listed(parts.header)
        val next = inList(tags)
        val header = if (next == tags) parts.header else withListed(parts.header, next) ?: parts.header
        return header + parts.body
    }

    /** [content] with the tag [from], and those inside it, called [to]. */
    fun rename(content: String, from: String, to: String): String = changed(
        content,
        inList = { tags ->
            if (tags.none { InlineTags.isUnder(it, from) }) {
                tags
            } else {
                InlineTags.unique(tags.map { InlineTags.renamed(it, from, to) })
            }
        },
        inText = { InlineTags.renamed(it, from, to) },
    )

    /** [content] without the tag [tag] or those inside it. Typed words stay. */
    fun delete(content: String, tag: String): String = changed(
        content,
        inList = { tags -> tags.filterNot { InlineTags.isUnder(it, tag) } },
        inText = { if (InlineTags.isUnder(it, tag)) null else it },
    )
}
