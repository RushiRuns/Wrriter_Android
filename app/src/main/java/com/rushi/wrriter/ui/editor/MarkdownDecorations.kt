package com.rushi.wrriter.ui.editor

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.rushi.wrriter.domain.markdown.MarkdownSpan
import com.rushi.wrriter.domain.markdown.MarkdownStyle
import com.rushi.wrriter.ui.theme.WrriterColors

/** The parts of the look that text styles can't do: the rule over a heading, the
 *  bar beside a quote, the boxes behind code and the shapes behind links. */
fun DrawScope.drawMarkdownDecorations(layout: TextLayoutResult, spans: List<MarkdownSpan>, colors: WrriterColors) {
    val length = layout.layoutInput.text.length
    // The layout can be a frame behind the text, so anything past its end waits.
    val usable = spans.filter { it.end <= length }

    fun top(span: MarkdownSpan) = layout.getLineTop(layout.getLineForOffset(span.start))
    fun bottom(span: MarkdownSpan) =
        layout.getLineBottom(layout.getLineForOffset(maxOf(span.start, span.end - 1)))

    /** Runs of neighbouring lines with the same style, as one block each. */
    fun blocks(style: MarkdownStyle): List<Pair<MarkdownSpan, MarkdownSpan>> {
        val result = mutableListOf<Pair<MarkdownSpan, MarkdownSpan>>()
        usable.filter { it.style == style }.forEach { line ->
            val previous = result.lastOrNull()
            if (previous != null && line.start == previous.second.end + 1) {
                result[result.lastIndex] = previous.first to line
            } else {
                result += line to line
            }
        }
        return result
    }

    blocks(MarkdownStyle.CODE_BLOCK).forEach { (first, last) ->
        drawRoundRect(
            color = colors.tile,
            topLeft = Offset(0f, top(first)),
            size = Size(size.width, bottom(last) - top(first)),
            cornerRadius = CornerRadius(8.dp.toPx()),
        )
    }
    blocks(MarkdownStyle.QUOTE).forEach { (first, last) ->
        drawRect(
            color = colors.tx3,
            topLeft = Offset(0f, top(first)),
            size = Size(3.dp.toPx(), bottom(last) - top(first)),
        )
    }
    usable.forEach { span ->
        when (span.style) {
            MarkdownStyle.HEADING_2 -> drawRect(
                color = colors.tx,
                topLeft = Offset(0f, top(span) + 6.dp.toPx()),
                size = Size(size.width, 1.dp.toPx()),
            )
            MarkdownStyle.CODE, MarkdownStyle.LINK, MarkdownStyle.WEB_LINK -> {
                // One shape for each line the link runs across. Hidden brackets
                // have no width, so they don't widen it.
                var offset = span.start
                while (offset < span.end) {
                    val line = layout.getLineForOffset(offset)
                    val end = minOf(span.end, maxOf(layout.getLineEnd(line), offset + 1))
                    var left = Float.MAX_VALUE
                    var right = 0f
                    for (i in offset until end) {
                        val box = layout.getBoundingBox(i)
                        if (box.width <= 0f) continue
                        left = minOf(left, box.left)
                        right = maxOf(right, box.right)
                    }
                    if (right > left) {
                        val middle = (layout.getLineTop(line) + layout.getLineBottom(line)) / 2
                        if (span.style == MarkdownStyle.CODE) {
                            val height = 24.dp.toPx()
                            val pad = 3.dp.toPx()
                            drawRoundRect(
                                color = colors.tile,
                                topLeft = Offset(left - pad, middle - height / 2),
                                size = Size(right - left + pad * 2, height),
                                cornerRadius = CornerRadius(6.dp.toPx()),
                            )
                        } else if (span.style == MarkdownStyle.LINK) {
                            val height = 25.dp.toPx()
                            val pad = 5.dp.toPx()
                            drawRoundRect(
                                color = colors.tx.copy(alpha = 0.09f),
                                topLeft = Offset(left - pad, middle - height / 2),
                                size = Size(right - left + pad * 2, height),
                                cornerRadius = CornerRadius(height / 2),
                            )
                        } else {
                            drawRect(
                                color = colors.tx3.copy(alpha = 0.55f),
                                topLeft = Offset(left, middle + 8.dp.toPx()),
                                size = Size(right - left, 3.dp.toPx()),
                            )
                        }
                    }
                    offset = end
                }
            }
            else -> Unit
        }
    }
}
