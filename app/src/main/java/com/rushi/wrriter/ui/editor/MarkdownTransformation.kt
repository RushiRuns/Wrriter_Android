package com.rushi.wrriter.ui.editor

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.sp
import com.rushi.wrriter.domain.markdown.MarkdownHighlighter
import com.rushi.wrriter.domain.markdown.MarkdownStyle
import com.rushi.wrriter.ui.theme.WrriterColors

/** Styles Markdown in the editor as you type. Only the look changes, never the
 *  characters, so cursor positions map one to one. */
class MarkdownTransformation(private val colors: WrriterColors) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val styled = AnnotatedString.Builder(text.text)
        MarkdownHighlighter.highlight(text.text).forEach { span ->
            styled.addStyle(styleFor(span.style), span.start, span.end)
        }
        return TransformedText(styled.toAnnotatedString(), OffsetMapping.Identity)
    }

    // Heading sizes stay under the editor's 30sp line height so they aren't clipped.
    private fun styleFor(style: MarkdownStyle): SpanStyle = when (style) {
        MarkdownStyle.HEADING_1 -> SpanStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold)
        MarkdownStyle.HEADING_2 -> SpanStyle(fontSize = 23.sp, fontWeight = FontWeight.Bold)
        MarkdownStyle.HEADING_3 -> SpanStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold)
        MarkdownStyle.HEADING_MINOR -> SpanStyle(fontWeight = FontWeight.Bold)
        MarkdownStyle.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
        MarkdownStyle.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
        MarkdownStyle.CODE -> SpanStyle(fontFamily = FontFamily.Monospace, background = colors.tile)
        MarkdownStyle.LIST_MARKER -> SpanStyle(color = colors.accent, fontWeight = FontWeight.Bold)
        MarkdownStyle.LINK -> SpanStyle(color = colors.accent, textDecoration = TextDecoration.Underline)
        MarkdownStyle.SYNTAX -> SpanStyle(color = colors.tx3)
    }
}
