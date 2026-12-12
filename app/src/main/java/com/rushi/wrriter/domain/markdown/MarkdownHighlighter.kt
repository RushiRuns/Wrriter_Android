package com.rushi.wrriter.domain.markdown

import com.rushi.wrriter.domain.markdown.MarkdownStyle.BOLD
import com.rushi.wrriter.domain.markdown.MarkdownStyle.CODE
import com.rushi.wrriter.domain.markdown.MarkdownStyle.HEADING_1
import com.rushi.wrriter.domain.markdown.MarkdownStyle.HEADING_2
import com.rushi.wrriter.domain.markdown.MarkdownStyle.HEADING_3
import com.rushi.wrriter.domain.markdown.MarkdownStyle.HEADING_MINOR
import com.rushi.wrriter.domain.markdown.MarkdownStyle.ITALIC
import com.rushi.wrriter.domain.markdown.MarkdownStyle.LINK
import com.rushi.wrriter.domain.markdown.MarkdownStyle.LIST_MARKER
import com.rushi.wrriter.domain.markdown.MarkdownStyle.SYNTAX

enum class MarkdownStyle {
    HEADING_1,
    HEADING_2,
    HEADING_3,
    HEADING_MINOR,
    BOLD,
    ITALIC,
    CODE,
    LIST_MARKER,

    /** A `[[link]]` to another note. */
    LINK,

    /** The `#`, `*` and `_` characters that do the formatting. */
    SYNTAX,
}

/** [style] applies from [start] up to, but not including, [end]. */
data class MarkdownSpan(val start: Int, val end: Int, val style: MarkdownStyle)

/**
 * Finds what to style in a note's Markdown. It only reports ranges and never
 * changes the text, so what is on screen is exactly what is in the file.
 *
 * Covers headings, bold, italic, code and list markers, one line at a time. It
 * is not a full Markdown parser.
 */
object MarkdownHighlighter {
    private val fence = Regex("""^ {0,3}(```|~~~)""")
    private val heading = Regex("""^ {0,3}(#{1,6})(?=\s|$)""")
    private val listMarker = Regex("""^\s*([-*+]|\d{1,9}[.)])(?=\s)""")
    private val inlineCode = Regex("""`[^`]+`""")
    private val wikiLink = Regex("""\[\[[^\[\]]+?]]""")

    private data class Emphasis(val pattern: Regex, val delimiterLength: Int, val styles: List<MarkdownStyle>)

    // Longest delimiter first. Delimiters have to touch the text ("2 * 3 * 4" is
    // not italic), and underscores don't count inside a word (snake_case_name).
    private val emphasis = listOf(
        Emphasis(Regex("""(?<![\\*])\*\*\*(?![\s*])(.+?)(?<![\s\\*])\*\*\*(?!\*)"""), 3, listOf(BOLD, ITALIC)),
        Emphasis(Regex("""(?<![\\*])\*\*(?![\s*])(.+?)(?<![\s\\])\*\*(?!\*)"""), 2, listOf(BOLD)),
        Emphasis(Regex("""(?<![\\\p{L}\p{N}_])__(?![\s_])(.+?)(?<![\s\\])__(?![\p{L}\p{N}_])"""), 2, listOf(BOLD)),
        Emphasis(Regex("""(?<![\\*])\*(?![\s*])(.+?)(?<![\s\\*])\*(?!\*)"""), 1, listOf(ITALIC)),
        Emphasis(Regex("""(?<![\\\p{L}\p{N}_])_(?![\s_])(.+?)(?<![\s\\_])_(?![\p{L}\p{N}_])"""), 1, listOf(ITALIC)),
    )

    fun highlight(text: String): List<MarkdownSpan> {
        val spans = mutableListOf<MarkdownSpan>()
        var lineStart = 0
        var openFence: String? = null

        for (line in text.split('\n')) {
            val fenceMark = fence.find(line)?.groupValues?.get(1)
            if (openFence != null || fenceMark != null) {
                // Inside a ``` block everything is literal.
                if (line.isNotEmpty()) spans += MarkdownSpan(lineStart, lineStart + line.length, CODE)
                openFence = when (openFence) {
                    null -> fenceMark
                    fenceMark -> null
                    else -> openFence
                }
            } else {
                highlightLine(line, lineStart, spans)
            }
            lineStart += line.length + 1
        }
        return spans
    }

    private fun highlightLine(line: String, offset: Int, spans: MutableList<MarkdownSpan>) {
        fun add(range: IntRange, style: MarkdownStyle) {
            spans += MarkdownSpan(offset + range.first, offset + range.last + 1, style)
        }

        // Characters already dealt with are blanked in this copy, so a later
        // pattern can't read them as its own delimiters.
        val remaining = StringBuilder(line)
        fun blank(range: IntRange, filler: Char = '.') {
            for (i in range) remaining.setCharAt(i, filler)
        }

        heading.find(line)?.let { match ->
            val hashes = match.groups[1]!!.range
            val style = when (hashes.count()) {
                1 -> HEADING_1
                2 -> HEADING_2
                3 -> HEADING_3
                else -> HEADING_MINOR
            }
            add(line.indices, style)
            add(hashes, SYNTAX)
        }

        listMarker.find(line)?.let { match ->
            val marker = match.groups[1]!!.range
            add(marker, LIST_MARKER)
            blank(marker, ' ')
        }

        for (match in inlineCode.findAll(remaining.toString())) {
            add(match.range, CODE)
            blank(match.range)
        }

        // Links come before emphasis so a name like [[snake_case_name]] stays whole.
        for (match in wikiLink.findAll(remaining.toString())) {
            add(match.range, LINK)
            blank(match.range)
        }

        for ((pattern, delimiterLength, styles) in emphasis) {
            for (match in pattern.findAll(remaining.toString())) {
                val opening = match.range.first until match.range.first + delimiterLength
                val closing = match.range.last - delimiterLength + 1..match.range.last
                styles.forEach { add(match.range, it) }
                add(opening, SYNTAX)
                add(closing, SYNTAX)
                blank(opening)
                blank(closing)
            }
        }
    }
}
