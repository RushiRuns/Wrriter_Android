package com.rushi.wrriter.ui.editor

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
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
 *
 * Only blocks on or near the screen are built. A table is a great many parts,
 * and building every table in a long note at once made it stutter as it opened
 * and closed. The others keep the room the text has left for them. While the
 * note is still sliding in, only what shows is built.
 */
@Composable
fun BlocksOverText(
    layout: TextLayoutResult,
    shown: ShownText,
    blocks: List<Block>,
    scroll: ScrollState,
    onHeight: (Block, Int) -> Unit,
    content: @Composable (Block) -> Unit,
) {
    // No less than what shows of the note, keyboard or not.
    val screen = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.roundToPx() }
    // A screen is resumed once it has finished arriving.
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    var hasArrived by remember { mutableStateOf(false) }
    if (state.isAtLeast(Lifecycle.State.RESUMED)) hasArrived = true
    // Half a screen to spare each way, so a block is there before it is seen.
    val spare = if (hasArrived) screen / 2 else 0
    blocks.forEach { block ->
        val at = shown.cursor(block.start)
        // The layout can be a frame behind the text.
        if (at > layout.layoutInput.text.length) return@forEach
        val line = layout.getLineForOffset(at)
        val top = layout.getLineTop(line).roundToInt()
        val bottom = layout.getLineBottom(line).roundToInt()
        key(block.start) {
            // Worked out this way so scrolling redraws only when the answer changes.
            val isNear by remember(top, bottom, screen, spare) {
                derivedStateOf { top < scroll.value + screen + spare && bottom > scroll.value - spare }
            }
            if (isNear) Box(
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
private val HEADER_PADDING = 8.dp
private val BODY_PADDING = 11.dp

/** Above and below a table. */
private val TABLE_MARGIN = 8.dp
private val BORDER = 1.dp

/** The type a table is set in. */
data class TableStyles(val header: TextStyle, val body: TextStyle, val firstColumn: TextStyle) {
    fun at(row: Int, column: Int): TextStyle = when {
        row == 0 -> header
        column == 0 -> firstColumn
        else -> body
    }
}

@Composable
fun tableStyles(): TableStyles {
    val colors = WrriterTheme.colors
    val header = WrriterTheme.textStyles.ui.copy(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
        color = colors.tx2,
    )
    val body = WrriterTheme.textStyles.ui.copy(fontSize = 15.sp, lineHeight = 21.sp, color = colors.tx)
    return TableStyles(header, body, body.copy(fontWeight = FontWeight.SemiBold))
}

/**
 * A table worked out before it is drawn, in pixels: how wide each column is,
 * how tall each row and the whole, and each cell's words as they are styled.
 * The note leaves exactly this room, so nothing moves when the table appears.
 */
class TableSize(
    val texts: List<List<AnnotatedString>>,
    val columns: List<Int>,
    val rows: List<Int>,
    val height: Int,
)

/** Sizes [table] for a note [width] pixels wide. It only reads, so it can run off the main thread. */
fun measureTable(
    table: TableBlock,
    colors: WrriterColors,
    styles: TableStyles,
    measurer: TextMeasurer,
    density: Density,
    width: Int,
): TableSize = with(density) {
    val texts = table.rows.map { row -> row.map { styled(it.text, colors) } }
    val side = CELL_PADDING.roundToPx()
    val line = BORDER.roundToPx()
    val natural = List(table.aligns.size) { column ->
        val widest = texts.indices.maxOf { row ->
            measurer.measure(texts[row][column], styles.at(row, column)).size.width
        }
        (widest + side * 2 + line).coerceIn(MIN_COLUMN.roundToPx(), MAX_COLUMN.roundToPx())
    }
    // A narrow table is widened to fill the note.
    val available = width - line * 2
    val total = natural.sum()
    val columns = if (total < available) natural.map { (it.toLong() * available / total).toInt() } else natural
    val rows = texts.mapIndexed { r, row ->
        val tallest = row.indices.maxOf { c ->
            val inside = (columns[c] - side * 2).coerceAtLeast(0)
            val words = Constraints(minWidth = inside, maxWidth = inside)
            measurer.measure(row[c], styles.at(r, c), constraints = words).size.height
        }
        tallest + (if (r == 0) HEADER_PADDING else BODY_PADDING).roundToPx() * 2
    }
    TableSize(texts, columns, rows, rows.sum() + line * 2 + TABLE_MARGIN.roundToPx() * 2)
}

/**
 * A table as the desktop draws it. One wider than the screen scrolls sideways.
 * A tap on a cell calls [onEdit] with where that cell is written.
 */
@Composable
fun TableView(table: TableBlock, sizes: TableSize, onEdit: (cursor: Int) -> Unit, onOpen: (MarkdownSpan) -> Unit) {
    val colors = WrriterTheme.colors
    val styles = tableStyles()
    val density = LocalDensity.current

    Box(Modifier.fillMaxWidth().padding(vertical = TABLE_MARGIN)) {
        val shape = RoundedCornerShape(8.dp)
        Column(
            Modifier
                .horizontalScroll(rememberScrollState())
                .border(1.dp, colors.line, shape)
                .padding(BORDER)
                .clip(shape),
        ) {
            table.rows.forEachIndexed { r, row ->
                Row(
                    Modifier
                        .height(with(density) { sizes.rows[r].toDp() })
                        .then(if (r == 0) Modifier.background(colors.tile) else Modifier),
                ) {
                    row.forEachIndexed { c, cell ->
                        Box(
                            Modifier
                                .width(with(density) { sizes.columns[c].toDp() })
                                .fillMaxHeight()
                                .clickable { onEdit(cell.cursor) }
                                .drawBehind {
                                    val line = 1.dp.toPx()
                                    if (r > 0) drawLine(colors.line, Offset.Zero, Offset(size.width, 0f), line)
                                    if (c < row.lastIndex) {
                                        drawLine(colors.line, Offset(size.width, 0f), Offset(size.width, size.height), line)
                                    }
                                }
                                .padding(horizontal = CELL_PADDING, vertical = if (r == 0) HEADER_PADDING else BODY_PADDING),
                        ) {
                            var cellLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
                            val links = remember(cell.text) { InlineText.of(cell.text).spans }
                            Text(
                                sizes.texts[r][c],
                                onTextLayout = { cellLayout = it },
                                style = styles.at(r, c),
                                textAlign = when (table.aligns[c]) {
                                    CellAlign.CENTER -> TextAlign.Center
                                    CellAlign.RIGHT -> TextAlign.End
                                    else -> TextAlign.Start
                                },
                                modifier = Modifier.fillMaxWidth().then(
                                    if (links.isEmpty()) {
                                        Modifier
                                    } else {
                                        Modifier.openLinksOnTap(
                                            linkAt = { position ->
                                                cellLayout?.let {
                                                    linkUnder(it, links, ShownText(emptyList()), position)
                                                }
                                            },
                                            open = onOpen,
                                            hold = { onEdit(cell.cursor) },
                                        )
                                    },
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}
