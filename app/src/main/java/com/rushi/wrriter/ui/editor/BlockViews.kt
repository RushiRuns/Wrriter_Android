package com.rushi.wrriter.ui.editor

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.rushi.wrriter.domain.markdown.Block
import com.rushi.wrriter.domain.markdown.CellAlign
import com.rushi.wrriter.domain.markdown.CodeBlock
import com.rushi.wrriter.domain.markdown.InlineText
import com.rushi.wrriter.domain.markdown.MarkdownSpan
import com.rushi.wrriter.domain.markdown.MarkdownStyle
import com.rushi.wrriter.domain.markdown.ShownText
import com.rushi.wrriter.domain.markdown.TableBlock
import com.rushi.wrriter.ui.theme.WrriterColors
import com.rushi.wrriter.ui.theme.WrriterTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * Draws each block over the line of the text field that stands in for it, and
 * reports the height it took so the field can leave that much room. Goes in the
 * same box as the text field.
 */
@Composable
fun BlocksOverText(
    layout: TextLayoutResult,
    shown: ShownText,
    blocks: List<Block>,
    onHeight: (Block, Int) -> Unit,
    content: @Composable (Block) -> Unit,
) {
    blocks.forEach { block ->
        val at = shown.cursor(block.start)
        // The layout can be a frame behind the text.
        if (at > layout.layoutInput.text.length) return@forEach
        val top = layout.getLineTop(layout.getLineForOffset(at)).roundToInt()
        key(block.start) {
            Box(
                Modifier
                    .offset { IntOffset(0, top) }
                    .fillMaxWidth()
                    .wrapContentHeight(Alignment.Top, unbounded = true)
                    .onSizeChanged { onHeight(block, it.height) },
            ) { content(block) }
        }
    }
}

/**
 * The desktop's Copy button, at the top right of each ``` block. Goes in the
 * same box as the text field.
 */
@Composable
fun BoxScope.CopyButtons(layout: TextLayoutResult, shown: ShownText, blocks: List<CodeBlock>) {
    val colors = WrriterTheme.colors
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
    blocks.forEach { block ->
        val at = shown.cursor(block.start)
        if (at > layout.layoutInput.text.length) return@forEach
        val top = layout.getLineTop(layout.getLineForOffset(at)).roundToInt()
        key(block.start) {
            var copied by remember { mutableStateOf(false) }
            LaunchedEffect(copied) {
                if (copied) {
                    delay(1500)
                    copied = false
                }
            }
            // The space around the pill makes it easier to hit.
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(0, top) }
                    .clickable {
                        clipboard.setPrimaryClip(ClipData.newPlainText("Code", block.code))
                        copied = true
                    }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    if (copied) "Copied" else "Copy",
                    style = WrriterTheme.textStyles.small.copy(fontSize = 11.sp, lineHeight = 14.sp),
                    color = colors.tx3,
                    modifier = Modifier
                        .border(1.dp, colors.tx3, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}

/** A cell's words, styled as they are in the note. */
private fun styled(cell: String, colors: WrriterColors): AnnotatedString {
    val inline = InlineText.of(cell)
    val text = AnnotatedString.Builder(inline.text)
    inline.spans.forEach { span ->
        val style = when (span.style) {
            MarkdownStyle.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
            MarkdownStyle.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
            MarkdownStyle.CODE -> SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 0.9.em, background = colors.tile)
            MarkdownStyle.LINK -> SpanStyle(fontWeight = FontWeight.SemiBold)
            MarkdownStyle.WEB_LINK ->
                SpanStyle(fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline)
            else -> null
        }
        if (style != null) text.addStyle(style, span.start, span.end)
    }
    return text.toAnnotatedString()
}

private val MIN_COLUMN = 72.dp
private val MAX_COLUMN = 220.dp
private val CELL_PADDING = 12.dp

/**
 * A table as the desktop draws it. One wider than the screen scrolls sideways.
 * A tap on a cell calls [onEdit] with where that cell is written.
 */
@Composable
fun TableView(table: TableBlock, onEdit: (cursor: Int) -> Unit, onOpen: (MarkdownSpan) -> Unit) {
    val colors = WrriterTheme.colors
    val header = WrriterTheme.textStyles.ui.copy(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
        color = colors.tx2,
    )
    val body = WrriterTheme.textStyles.ui.copy(fontSize = 15.sp, lineHeight = 21.sp, color = colors.tx)
    val firstColumn = body.copy(fontWeight = FontWeight.SemiBold)
    fun styleAt(row: Int, column: Int): TextStyle = when {
        row == 0 -> header
        column == 0 -> firstColumn
        else -> body
    }

    val texts = remember(table, colors) { table.rows.map { row -> row.map { styled(it.text, colors) } } }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current

    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        val available = maxWidth - 2.dp
        val natural = remember(texts, density, available) {
            List(table.aligns.size) { column ->
                val widest = texts.indices.maxOf { row ->
                    measurer.measure(texts[row][column], styleAt(row, column)).size.width
                }
                (with(density) { widest.toDp() } + CELL_PADDING * 2 + 1.dp).coerceIn(MIN_COLUMN, MAX_COLUMN)
            }
        }
        // A narrow table is widened to fill the note.
        val total = natural.fold(0.dp) { sum, width -> sum + width }
        val widths: List<Dp> = if (total < available) natural.map { it * (available / total) } else natural

        val shape = RoundedCornerShape(8.dp)
        Column(
            Modifier
                .horizontalScroll(rememberScrollState())
                .border(1.dp, colors.line, shape)
                .padding(1.dp)
                .clip(shape),
        ) {
            table.rows.forEachIndexed { r, row ->
                Row(
                    Modifier
                        .height(IntrinsicSize.Min)
                        .then(if (r == 0) Modifier.background(colors.tile) else Modifier),
                ) {
                    row.forEachIndexed { c, cell ->
                        Box(
                            Modifier
                                .width(widths[c])
                                .fillMaxHeight()
                                .clickable { onEdit(cell.cursor) }
                                .drawBehind {
                                    val line = 1.dp.toPx()
                                    if (r > 0) drawLine(colors.line, Offset.Zero, Offset(size.width, 0f), line)
                                    if (c < row.lastIndex) {
                                        drawLine(colors.line, Offset(size.width, 0f), Offset(size.width, size.height), line)
                                    }
                                }
                                .padding(horizontal = CELL_PADDING, vertical = if (r == 0) 8.dp else 11.dp),
                        ) {
                            var cellLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
                            val links = remember(cell.text) { InlineText.of(cell.text).spans }
                            Text(
                                texts[r][c],
                                onTextLayout = { cellLayout = it },
                                style = styleAt(r, c),
                                textAlign = when (table.aligns[c]) {
                                    CellAlign.CENTER -> TextAlign.Center
                                    CellAlign.RIGHT -> TextAlign.End
                                    else -> TextAlign.Start
                                },
                                modifier = Modifier.fillMaxWidth().openLinksOnTap(
                                    linkAt = { position ->
                                        cellLayout?.let { linkUnder(it, links, ShownText(emptyList()), position) }
                                    },
                                    open = onOpen,
                                    hold = { onEdit(cell.cursor) },
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}
