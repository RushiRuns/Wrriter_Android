package com.rushi.wrriter.domain.markdown

import java.net.URLDecoder

/**
 * A part of a note that is shown as something other than its text, such as a
 * table. The text itself is left as it is; the editor shows it again when the
 * cursor goes into it.
 */
sealed interface Block {
    /** The block's first character. */
    val start: Int

    /** The character after its last, which is never one of the block's own newlines. */
    val end: Int
}

enum class CellAlign { LEFT, CENTER, RIGHT }

/** [text] is the cell as written; [cursor] is where in the note to go to edit it. */
data class TableCell(val text: String, val cursor: Int)

/** The first of [rows] is the header. Every row has as many cells as [aligns]. */
data class TableBlock(
    override val start: Int,
    override val end: Int,
    val rows: List<List<TableCell>>,
    val aligns: List<CellAlign?>,
) : Block

/**
 * A picture on a line of its own: `![alt|width|align](path)`. [path] is as it
 * reads once decoded, from the note's folder or a web address.
 */
data class ImageBlock(
    override val start: Int,
    override val end: Int,
    val alt: String,
    val path: String,
    /** In the desktop's pixels; null for the picture's own width. */
    val width: Int?,
    val align: CellAlign,
) : Block

/** A ``` block: where its opening line starts, and the code between the fences. */
data class CodeBlock(val start: Int, val code: String)

/** Finds the blocks in a note, by the desktop app's rules. */
object Blocks {
    private val fence = Regex("""^ {0,3}(```|~~~)""")
    private val row = Regex("""^ {0,3}\|""")
    private val delimiter = Regex("""^ {0,3}\|[ \t]*:?-+:?[ \t]*(?:\|[ \t]*:?-+:?[ \t]*)*\|?[ \t]*$""")

    /** The comment the desktop keeps dragged column widths in, above its table. */
    private val widths = Regex("""^ {0,3}<!--[ \t]*wr-cols:[ \t]*\d+(?:[ \t]+\d+)*[ \t]*-->[ \t]*$""")

    private val image = Regex(
        """ {0,3}!\[((?:\\.|\[[^\[\]|]*\]|[^\[\]\\|])*)(?:\|(\d*))?(?:\|(left|center|right))?\]""" +
            """\((<[^<>]*>|(?:\((?:[^()\s]|\([^()\s]*\))*\)|[^()\s])+)(?:\s+"[^"]*")?\)\s*""",
    )

    /** The endings the desktop shows as pictures; other files stay as text. */
    private val pictures = setOf("png", "jpg", "jpeg", "gif", "webp", "svg", "bmp", "avif")
    private val webAddress = Regex("""(?i)https?://.*""")

    private data class Line(val start: Int, val text: String)

    /** The ``` blocks, which stay as text. One left open runs to the end. */
    fun code(text: String): List<CodeBlock> {
        val result = mutableListOf<CodeBlock>()
        var openFence: String? = null
        var openedAt = 0
        val inside = mutableListOf<String>()
        var offset = 0
        for (line in text.split('\n')) {
            val mark = fence.find(line)?.groupValues?.get(1)
            if (openFence == null) {
                if (mark != null) {
                    openFence = mark
                    openedAt = offset
                    inside.clear()
                }
            } else if (mark == openFence) {
                result += CodeBlock(openedAt, inside.joinToString("\n"))
                openFence = null
            } else {
                inside += line.removeSuffix("\r")
            }
            offset += line.length + 1
        }
        if (openFence != null) result += CodeBlock(openedAt, inside.joinToString("\n"))
        return result
    }

    fun find(text: String): List<Block> {
        var offset = 0
        val lines = text.split('\n').map { line ->
            // A file written on Windows ends its lines with \r\n.
            Line(offset, line.removeSuffix("\r")).also { offset += line.length + 1 }
        }
        val blocks = mutableListOf<Block>()
        var openFence: String? = null
        var i = 0
        while (i < lines.size) {
            val mark = fence.find(lines[i].text)?.groupValues?.get(1)
            if (openFence != null || mark != null) {
                openFence = when (openFence) {
                    null -> mark
                    mark -> null
                    else -> openFence
                }
                i++
                continue
            }
            val head = if (widths.matches(lines[i].text)) i + 1 else i
            if (head + 1 < lines.size && row.containsMatchIn(lines[head].text) && delimiter.matches(lines[head + 1].text)) {
                var after = head + 2
                while (after < lines.size && row.containsMatchIn(lines[after].text)) after++
                val last = lines[after - 1]
                blocks += table(lines[i].start, last.start + last.text.length, lines.subList(head, after))
                i = after
                continue
            }
            picture(lines[i])?.let { blocks += it }
            i++
        }
        return blocks
    }

    private fun picture(line: Line): ImageBlock? {
        val match = image.matchEntire(line.text) ?: return null
        val (alt, width, align, destination) = match.destructured
        val written = destination.removeSurrounding("<", ">")
        val isWeb = webAddress.matches(written)
        val path = if (isWeb) written else decoded(written)
        val ending = path.substringAfterLast('/').substringAfterLast('.', "").lowercase()
        if (!isWeb && ending.isNotEmpty() && ending !in pictures) return null
        return ImageBlock(
            line.start,
            line.start + line.text.length,
            alt.replace(Regex("""\\(.)"""), "$1"),
            path,
            width.toIntOrNull()?.takeIf { it > 0 },
            when (align) {
                "center" -> CellAlign.CENTER
                "right" -> CellAlign.RIGHT
                else -> CellAlign.LEFT
            },
        )
    }

    // %20 and the like. A + is a plus in a path, not a space.
    private fun decoded(path: String): String =
        runCatching { URLDecoder.decode(path.replace("+", "%2B"), "UTF-8") }.getOrDefault(path)

    private fun table(start: Int, end: Int, lines: List<Line>): TableBlock {
        val aligns = cells(lines[1]).map { cell ->
            val left = cell.text.startsWith(':')
            val right = cell.text.endsWith(':')
            when {
                left && right -> CellAlign.CENTER
                right -> CellAlign.RIGHT
                left -> CellAlign.LEFT
                else -> null
            }
        }
        val rows = lines.filterIndexed { index, _ -> index != 1 }.map(::cells)
        val columns = maxOf(aligns.size, rows.maxOf { it.size })
        return TableBlock(
            start,
            end,
            rows.map { cells ->
                // A short row is filled out, and editing an added cell goes to the row's end.
                cells + List(columns - cells.size) { TableCell("", cells.lastOrNull()?.cursor ?: start) }
            },
            aligns + List(columns - aligns.size) { null },
        )
    }

    /** The cells of a row. The outer bars are optional, and \| is a bar inside a cell. */
    private fun cells(line: Line): List<TableCell> {
        val text = line.text
        val bars = text.indices.filter { text[it] == '|' && text.getOrNull(it - 1) != '\\' }
        val parts = (listOf(-1) + bars + text.length).zipWithNext { a, b -> a + 1 to b }.toMutableList()
        val trimmed = text.trim()
        if (trimmed.startsWith('|')) parts.removeAt(0)
        if (parts.isNotEmpty() && trimmed.endsWith('|') && !trimmed.endsWith("\\|")) parts.removeAt(parts.lastIndex)
        return parts.map { (from, to) ->
            val part = text.substring(from, to)
            // After the last letter, or after the space that leads an empty cell.
            val at = if (part.isBlank()) from + minOf(1, part.length) else from + part.trimEnd().length
            TableCell(part.trim().replace("\\|", "|"), line.start + at)
        }
    }
}

/** A cell's words without their formatting characters, and where each style goes. */
data class InlineText(val text: String, val spans: List<MarkdownSpan>) {
    companion object {
        private val lineBreak = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)

        /** Stops a line being read as a heading, list or quote, and is then dropped. */
        private const val GUARD = '⁠'
        private val blockStyles = setOf(MarkdownStyle.SYNTAX, MarkdownStyle.QUOTE, MarkdownStyle.LIST_MARKER)

        fun of(source: String): InlineText {
            val text = StringBuilder()
            val spans = mutableListOf<MarkdownSpan>()
            source.split(lineBreak).forEachIndexed { index, line ->
                if (index > 0) text.append('\n')
                val guarded = "$GUARD$line"
                val found = MarkdownHighlighter.highlight(guarded)
                val hidden = BooleanArray(guarded.length)
                hidden[0] = true
                found.filter { it.style == MarkdownStyle.SYNTAX }.forEach { span ->
                    for (i in span.start until span.end) hidden[i] = true
                }
                // Where each character of the line ends up.
                val at = IntArray(guarded.length + 1)
                for (i in guarded.indices) {
                    at[i] = text.length
                    if (!hidden[i]) text.append(guarded[i])
                }
                at[guarded.length] = text.length
                found.filter { it.style !in blockStyles }.forEach { span ->
                    spans += span.copy(start = at[span.start], end = at[span.end])
                }
            }
            return InlineText(text.toString(), spans.filter { it.start < it.end })
        }
    }
}
