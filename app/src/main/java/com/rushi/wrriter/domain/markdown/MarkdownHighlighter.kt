package com.rushi.wrriter.domain.markdown

import com.rushi.wrriter.domain.markdown.MarkdownStyle.BOLD
import com.rushi.wrriter.domain.markdown.MarkdownStyle.CODE
import com.rushi.wrriter.domain.markdown.MarkdownStyle.CODE_BLOCK
import com.rushi.wrriter.domain.markdown.MarkdownStyle.CODE_LABEL
import com.rushi.wrriter.domain.markdown.MarkdownStyle.HEADING_1
import com.rushi.wrriter.domain.markdown.MarkdownStyle.HEADING_2
import com.rushi.wrriter.domain.markdown.MarkdownStyle.HEADING_3
import com.rushi.wrriter.domain.markdown.MarkdownStyle.HEADING_MINOR
import com.rushi.wrriter.domain.markdown.MarkdownStyle.ITALIC
import com.rushi.wrriter.domain.markdown.MarkdownStyle.LINK
import com.rushi.wrriter.domain.markdown.MarkdownStyle.LIST_MARKER
import com.rushi.wrriter.domain.markdown.MarkdownStyle.QUOTE
import com.rushi.wrriter.domain.markdown.MarkdownStyle.SYNTAX
import com.rushi.wrriter.domain.markdown.MarkdownStyle.WEB_LINK

enum class MarkdownStyle {
    HEADING_1,
    HEADING_2,
    HEADING_3,
    HEADING_MINOR,
    BOLD,
    ITALIC,
    CODE,
    LIST_MARKER,

    /** A typed `#tag`; its span's url is the tag. */
    TAG,

    /** A `[[link]]` to another note. */
    LINK,

    /** A web address, or the words of a `[link](address)`. */
    WEB_LINK,

    /** A whole `>` line. */
    QUOTE,

    /** A whole line of a ``` block, including the ``` lines. */
    CODE_BLOCK,

    /** The language named after the ``` that opens a block. */
    CODE_LABEL,

    /** The characters that do the formatting, such as `#`, `**` and `[[`. The
     *  editor hides them on every line but the one being typed on. */
    SYNTAX,
}

/** [style] applies from [start] up to, but not including, [end]. A
 *  [MarkdownStyle.WEB_LINK] also says which [url] it points at. */
data class MarkdownSpan(val start: Int, val end: Int, val style: MarkdownStyle, val url: String? = null)

/**
 * Finds what to style in a note's Markdown. It only reports ranges and never
 * changes the text, so what is on screen is exactly what is in the file.
 *
 * Covers headings, quotes, bold, italic, code, links and list markers, one line
 * at a time. It is not a full Markdown parser.
 */
object MarkdownHighlighter {
    private val fence = Regex("""^ {0,3}(```|~~~)""")
    private val heading = Regex("""^ {0,3}(#{1,6})(?=\s|$)""")
    private val listMarker = Regex("""^\s*([-*+]|\d{1,9}[.)])(?=\s)""")
    private val inlineCode = Regex("""`[^`]+`""")
    private val wikiLink = Regex("""\[\[[^\[\]]+?]]""")
    // The address may hold brackets in pairs, as Wikipedia's do.
    private val webLink = Regex("""(?<![!\\])\[([^\[\]]+)]\(((?:\((?:[^()\s]|\([^()\s]*\))*\)|[^()\s])+)\)""")
    private val quoteMarker = Regex("""^ {0,3}>(?: ?>)* ?""")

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
                spans += MarkdownSpan(lineStart, lineStart + line.length, CODE_BLOCK)
                // The ``` that opens or closes the block, and the language beside it.
                if (fenceMark != null && (openFence == null || openFence == fenceMark)) {
                    val mark = line.indexOf(fenceMark)
                    spans += MarkdownSpan(lineStart + mark, lineStart + mark + fenceMark.length, SYNTAX)
                    if (openFence == null && line.length > mark + fenceMark.length) {
                        spans += MarkdownSpan(lineStart + mark + fenceMark.length, lineStart + line.length, CODE_LABEL)
                    }
                }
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
        fun add(range: IntRange, style: MarkdownStyle, url: String? = null) {
            spans += MarkdownSpan(offset + range.first, offset + range.last + 1, style, url)
        }

        // Characters already dealt with are blanked in this copy, so a later
        // pattern can't read them as its own delimiters.
        val remaining = StringBuilder(line)
        fun blank(range: IntRange, filler: Char = '.') {
            for (i in range) remaining.setCharAt(i, filler)
        }

        quoteMarker.find(line)?.let { match ->
            add(line.indices, QUOTE)
            add(match.range, SYNTAX)
            blank(match.range, ' ')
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
            // The space after the #s goes with them.
            add(hashes.first..minOf(hashes.last + 1, line.lastIndex), SYNTAX)
        }

        listMarker.find(line)?.let { match ->
            val marker = match.groups[1]!!.range
            add(marker, LIST_MARKER)
            blank(marker, ' ')
        }

        for (match in inlineCode.findAll(remaining.toString())) {
            add(match.range, CODE)
            add(match.range.first..match.range.first, SYNTAX)
            add(match.range.last..match.range.last, SYNTAX)
            blank(match.range)
        }

        // Links come before emphasis so a name like [[snake_case_name]] stays whole.
        for (match in wikiLink.findAll(remaining.toString())) {
            add(match.range, LINK, match.value.removeSurrounding("[[", "]]"))
            // [[Note|words]] reads as "words", so the name and the bar are syntax too.
            val bar = match.value.indexOf('|')
            val opening = if (bar >= 0 && bar < match.value.length - 3) bar + 1 else 2
            add(match.range.first until match.range.first + opening, SYNTAX)
            add(match.range.last - 1..match.range.last, SYNTAX)
            blank(match.range)
        }

        for (match in webLink.findAll(remaining.toString())) {
            val label = match.groups[1]!!.range
            add(label, WEB_LINK, match.groupValues[2])
            val opening = match.range.first..match.range.first
            val address = label.last + 1..match.range.last
            add(opening, SYNTAX)
            add(address, SYNTAX)
            // Blanked so underscores in an address aren't read as italic.
            blank(opening)
            blank(address)
        }

        for (range in Links.findBare(remaining)) {
            add(range, WEB_LINK, line.substring(range))
            // <address> reads as just the address.
            if (line.getOrNull(range.first - 1) == '<' && line.getOrNull(range.last + 1) == '>') {
                add(range.first - 1 until range.first, SYNTAX)
                add(range.last + 1..range.last + 1, SYNTAX)
            }
            // Blanked so underscores in it aren't read as italic.
            blank(range)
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
