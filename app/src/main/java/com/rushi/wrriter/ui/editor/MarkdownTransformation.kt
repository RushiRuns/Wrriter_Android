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
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.rushi.wrriter.domain.markdown.MarkdownSpan
import com.rushi.wrriter.domain.markdown.MarkdownStyle
import com.rushi.wrriter.ui.theme.WrriterColors

/**
 * Styles Markdown in the editor as you type, to look like the desktop app. The
 * characters are never added or removed, so cursor positions map one to one.
 *
 * Formatting characters are shrunk to nothing, except on the lines inside
 * [revealed] (the ones being typed on).
 */
class MarkdownTransformation(
    private val colors: WrriterColors,
    private val spans: List<MarkdownSpan>,
    private val revealed: IntRange?,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val source = text.text
        // Headings, quotes and code need their own line height or indent, which
        // makes each of those lines a paragraph of its own.
        val paragraphs = spans.mapNotNull { span ->
            val style = paragraphFor(span.style) ?: return@mapNotNull null
            val end = if (span.end < source.length && source[span.end] == '\n') span.end + 1 else span.end
            if (end > source.length || span.start >= end) null else Triple(span.start, end, style)
        }.distinctBy { it.first }

        // A paragraph already ends its line, so the newline there would add an
        // empty one. An invisible character keeps every position where it was.
        val shown = StringBuilder(source)
        paragraphs.forEach { (start, end, _) ->
            for (newline in intArrayOf(start - 1, end - 1)) {
                if (newline >= 0 && newline + 1 < source.length && source[newline] == '\n') {
                    shown.setCharAt(newline, '\u200B')
                }
            }
        }

        val styled = AnnotatedString.Builder(shown.toString())
        paragraphs.forEach { (start, end, style) -> styled.addStyle(style, start, end) }
        // Syntax goes last so it wins over the heading or bold around it.
        spans.sortedBy { it.style == MarkdownStyle.SYNTAX }.forEach { span ->
            if (span.end <= source.length && span.start < span.end) {
                styled.addStyle(styleFor(span), span.start, span.end)
            }
        }
        return TransformedText(styled.toAnnotatedString(), OffsetMapping.Identity)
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
