package com.rushi.wrriter.ui.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.rushi.wrriter.domain.markdown.Block
import com.rushi.wrriter.domain.markdown.Links
import com.rushi.wrriter.domain.markdown.MarkdownSpan
import com.rushi.wrriter.domain.markdown.MarkdownStyle
import com.rushi.wrriter.domain.markdown.Replacement
import com.rushi.wrriter.domain.markdown.ShownText
import com.rushi.wrriter.ui.theme.WrriterColors
import com.rushi.wrriter.ui.theme.tagColor

/**
 * Styles Markdown in the editor as you type, to look like the desktop app. The
 * note's characters are never changed. What is shown differs only where a
 * character is added before a web link, for its icon, and where one stands in
 * for a block that is drawn over it (see [shownText]).
 *
 * Formatting characters are shrunk to nothing, except on the lines inside
 * [revealed] (the ones being typed on).
 */
/** A no-break space, stretched to the width of the icon. */
private const val ICON_SPACE = '\u00A0'

/** Stands in for a block's text, on a line as tall as the block is drawn. */
private const val BLOCK_SPACE = '\u00A0'

/** A block drawn in place of its text, and the height it needs. */
data class Collapsed(val block: Block, val height: TextUnit)

/** Where links that open in the browser start; each gets the globe icon. */
private fun linkStarts(spans: List<MarkdownSpan>): List<Int> = spans
    .filter { it.style == MarkdownStyle.WEB_LINK && it.url != null && Links.webAddress(it.url) != null }
    .map { it.start }

/** The styles that are not inside a block, whose text isn't shown. */
fun List<MarkdownSpan>.outside(blocks: List<Block>): List<MarkdownSpan> =
    if (blocks.isEmpty()) this else filter { span -> blocks.none { span.start >= it.start && span.start < it.end } }

/** An empty line at [at] of the note, this tall, for the tag row to be drawn over. */
data class TagRowSpace(val at: Int, val height: TextUnit)

/** Where the shown text differs from the note's text. [spans] are those outside [blocks]. */
fun shownText(spans: List<MarkdownSpan>, blocks: List<Block>, tagRow: Int? = null): ShownText = ShownText(
    // The tag row first, so it stays ahead of anything else at its place.
    (
        listOfNotNull(tagRow?.let { Replacement(it, it, 1, cursorAfter = true) }) +
            linkStarts(spans).map { Replacement(it, it, 1) } +
            blocks.map { Replacement(it.start, it.end, 1) }
        ).sortedBy { it.start },
)

class MarkdownTransformation(
    private val colors: WrriterColors,
    private val spans: List<MarkdownSpan>,
    private val revealed: IntRange?,
    private val collapsed: List<Collapsed>,
    private val tagRow: TagRowSpace? = null,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val source = text.text
        fun withNewline(end: Int) = if (end < source.length && source[end] == '\n') end + 1 else end

        // Headings, quotes, code and blocks need their own line height or indent,
        // which makes each of those lines a paragraph of its own.
        val lineParagraphs = spans.mapNotNull { span ->
            val style = paragraphFor(span.style) ?: return@mapNotNull null
            val end = withNewline(span.end)
            if (end > source.length || span.start >= end) null else Triple(span.start, end, style)
        }
        val blocks = collapsed.filter { it.block.end <= source.length }
        val blockParagraphs = blocks.map { (block, height) ->
            val style = ParagraphStyle(
                lineHeight = height,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            )
            Triple(block.start, withNewline(block.end), style)
        }
        val paragraphs = (lineParagraphs + blockParagraphs).sortedBy { it.first }.distinctBy { it.first }

        // A paragraph already ends its line, so the newline there would add an
        // empty one. An invisible character keeps every position where it was.
        val row = tagRow?.takeIf { it.at in 1..source.length }
        val shown = StringBuilder(source)
        val bounds = paragraphs.map { it.first to it.second } + listOfNotNull(row?.let { it.at to it.at })
        bounds.forEach { (start, end) ->
            for (newline in intArrayOf(start - 1, end - 1)) {
                if (newline >= 0 && newline + 1 < source.length && source[newline] == '\n') {
                    shown.setCharAt(newline, '\u200B')
                }
            }
        }

        val places = shownText(spans.filter { it.start < source.length }, blocks.map { it.block }, row?.at)
        // From the end, so earlier places don't move.
        places.replacements.asReversed().forEach { r ->
            shown.replace(r.start, r.end, (if (r.start == r.end) ICON_SPACE else BLOCK_SPACE).toString())
        }

        val styled = AnnotatedString.Builder(shown.toString())
        paragraphs.forEach { (start, end, style) ->
            // Up to its last character, so the tag row's line is not taken in.
            styled.addStyle(style, places.cursor(start), places.character(end - 1) + 1)
        }
        row?.let { space ->
            val at = places.cursor(space.at) - 1
            val style = ParagraphStyle(
                lineHeight = space.height,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            )
            styled.addStyle(style, at, at + 1)
        }
        places.replacements.filter { it.start == it.end && !it.cursorAfter }.forEach { r ->
            val at = places.character(r.start) - 1
            styled.addStyle(SpanStyle(textGeometricTransform = TextGeometricTransform(scaleX = 4.6f)), at, at + 1)
        }
        // Syntax goes last so it wins over the heading or bold around it.
        spans.sortedBy { it.style == MarkdownStyle.SYNTAX }.forEach { span ->
            if (span.end <= source.length && span.start < span.end) {
                styled.addStyle(styleFor(span), places.character(span.start), places.cursor(span.end))
            }
        }
        return TransformedText(
            styled.toAnnotatedString(),
            object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int = places.cursor(offset)

                override fun transformedToOriginal(offset: Int): Int = places.original(offset)
            },
        )
    }

    private fun paragraphFor(style: MarkdownStyle): ParagraphStyle? = when (style) {
        MarkdownStyle.HEADING_1 -> lines(48)
        // Room for the rule drawn along the top of the line.
        MarkdownStyle.HEADING_2 -> lines(58)
        MarkdownStyle.HEADING_3 -> lines(40)
        MarkdownStyle.QUOTE -> lines(30, indent = TextIndent(firstLine = 16.sp, restLine = 16.sp))
        MarkdownStyle.CODE_BLOCK -> lines(22, indent = TextIndent(firstLine = 14.sp, restLine = 14.sp))
        else -> null
    }

    private fun lines(height: Int, indent: TextIndent? = null) = ParagraphStyle(
        lineHeight = height.sp,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        textIndent = indent,
    )

    private fun styleFor(span: MarkdownSpan): SpanStyle = when (span.style) {
        MarkdownStyle.HEADING_1 -> SpanStyle(fontSize = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.03).em)
        MarkdownStyle.HEADING_2 -> SpanStyle(fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.04).em)
        MarkdownStyle.HEADING_3 -> SpanStyle(fontSize = 23.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.025).em)
        MarkdownStyle.HEADING_MINOR -> SpanStyle(fontWeight = FontWeight.Bold)
        MarkdownStyle.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
        MarkdownStyle.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
        MarkdownStyle.CODE -> SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 0.86.em)
        MarkdownStyle.CODE_BLOCK -> SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp)
        MarkdownStyle.CODE_LABEL -> SpanStyle(color = colors.tx3, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        MarkdownStyle.QUOTE -> SpanStyle(color = colors.tx2)
        MarkdownStyle.LIST_MARKER -> SpanStyle(color = colors.tx3, fontWeight = FontWeight.Bold)
        MarkdownStyle.TAG -> SpanStyle(color = colors.tagColor(span.url.orEmpty()), fontWeight = FontWeight.SemiBold)
        MarkdownStyle.LINK -> SpanStyle(color = colors.tx, fontWeight = FontWeight.SemiBold)
        MarkdownStyle.WEB_LINK -> SpanStyle(color = colors.tx, fontWeight = FontWeight.Bold)
        MarkdownStyle.SYNTAX ->
            if (revealed != null && span.start in revealed) {
                SpanStyle(color = colors.tx3)
            } else {
                SpanStyle(color = Color.Transparent, fontSize = 0.01.sp, background = Color.Transparent)
            }
    }
}
