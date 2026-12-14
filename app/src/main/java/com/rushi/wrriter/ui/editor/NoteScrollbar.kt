package com.rushi.wrriter.ui.editor

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.rushi.wrriter.ui.theme.WrriterTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long the bar stays after the note stops moving. */
private const val LINGER_MS = 1500L

/** Wide enough for a thumb to catch, though the bar drawn in it is slim. */
private val GRAB_WIDTH = 32.dp
private val MIN_LENGTH = 48.dp

/**
 * The bar at the right of a note longer than the screen: where you are in it
 * and, by its length, how much there is. It shows as the note opens, while it
 * moves and for a moment after, and can be held and dragged. Hidden, it takes
 * no touches.
 */
@Composable
fun NoteScrollbar(
    scroll: ScrollState,
    /** Called when the bar is taken hold of. */
    onGrab: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Before the note is first measured, maxValue is as large as it can be.
    val isLong by remember(scroll) { derivedStateOf { scroll.maxValue in 1 until Int.MAX_VALUE } }
    var isHeld by remember { mutableStateOf(false) }
    var isShown by remember { mutableStateOf(false) }
    val isMoving = scroll.isScrollInProgress
    LaunchedEffect(isLong, isMoving, isHeld) {
        if (!isLong) return@LaunchedEffect
        isShown = true
        if (!isMoving && !isHeld) {
            delay(LINGER_MS)
            isShown = false
        }
    }
    val opacity by animateFloatAsState(
        targetValue = if (isShown) 1f else 0f,
        animationSpec = tween(if (isShown) 100 else 300),
        label = "scrollbar",
    )

    val density = LocalDensity.current
    val minLength = with(density) { MIN_LENGTH.roundToPx() }
    // How tall the bar is, and how far it can travel.
    val size by remember(scroll, minLength) {
        derivedStateOf {
            val screen = scroll.viewportSize
            val whole = screen.toLong() + scroll.maxValue
            val length = if (whole <= 0) 0 else (screen.toLong() * screen / whole).toInt()
            val bar = length.coerceAtLeast(minLength).coerceAtMost(screen)
            bar to screen - bar
        }
    }
    val current by rememberUpdatedState(size)
    val grabbed by rememberUpdatedState(onGrab)
    val scope = rememberCoroutineScope()
    var place by remember { mutableStateOf<LayoutCoordinates?>(null) }

    if (!isLong || opacity == 0f) return
    val colors = WrriterTheme.colors
    Box(
        modifier
            // Read while placing, so scrolling doesn't redraw the note.
            .offset {
                val (_, travel) = size
                IntOffset(0, (scroll.value.toFloat() / scroll.maxValue * travel).roundToInt())
            }
            .width(GRAB_WIDTH)
            .height(with(density) { size.first.toDp() })
            // Or a drag from the edge of the screen would go back.
            .systemGestureExclusion()
            .onGloballyPositioned { place = it }
            .pointerInput(scroll) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    // The finger is followed on the screen, as the bar moves under it.
                    fun onScreen(y: Float) =
                        place?.localToRoot(down.position.copy(y = y))?.y ?: y
                    val from = onScreen(down.position.y)
                    val start = scroll.value
                    isHeld = true
                    grabbed()
                    scope.launch { scroll.stopScroll() }
                    try {
                        drag(down.id) { change ->
                            change.consume()
                            val travel = current.second
                            if (travel > 0) {
                                val moved = onScreen(change.position.y) - from
                                val target = start + moved * scroll.maxValue / travel
                                scroll.dispatchRawDelta(target - scroll.value)
                            }
                        }
                    } finally {
                        isHeld = false
                    }
                }
            }
            .alpha(opacity),
    ) {
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 3.dp)
                .width(if (isHeld) 8.dp else 4.dp)
                .fillMaxHeight()
                .background(if (isHeld) colors.tx2 else colors.tx3, CircleShape),
        )
    }
}
