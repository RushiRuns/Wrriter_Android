package com.rushi.wrriter.ui.editor

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.text.TextLayoutResult
import com.rushi.wrriter.domain.markdown.MarkdownSpan
import com.rushi.wrriter.domain.markdown.MarkdownStyle
import com.rushi.wrriter.domain.markdown.ShownText

/** The link drawn at [position], to the web or to a note, if there is one. */
fun linkUnder(layout: TextLayoutResult, spans: List<MarkdownSpan>, shown: ShownText, position: Offset): MarkdownSpan? {
    val length = layout.layoutInput.text.length
    return spans.firstOrNull { span ->
        val isLink = span.style == MarkdownStyle.WEB_LINK || span.style == MarkdownStyle.LINK
        if (!isLink || span.url == null) return@firstOrNull false
        // From the icon, where there is one, to the last letter.
        val from = shown.cursor(span.start)
        val to = shown.cursor(span.end).coerceAtMost(length)
        (from until to).any { layout.getBoundingBox(it).contains(position) }
    }
}

/**
 * Follows a link that is tapped, and calls [hold] for one pressed and held,
 * which is how to get the cursor into it. The text field below sees neither as
 * a tap of its own. A drag is left to it, to scroll.
 */
fun Modifier.openLinksOnTap(
    linkAt: (Offset) -> MarkdownSpan?,
    open: (MarkdownSpan) -> Unit,
    hold: (Offset) -> Unit,
): Modifier = composed {
    val currentLinkAt by rememberUpdatedState(linkAt)
    val currentOpen by rememberUpdatedState(open)
    val currentHold by rememberUpdatedState(hold)
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val link = currentLinkAt(down.position) ?: return@awaitEachGesture
            var moved = false
            val early = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                waitForUpOrCancellation(PointerEventPass.Initial).also { moved = it == null }
            }
            if (early != null) {
                early.consume()
                currentOpen(link)
            } else if (!moved) {
                // Once the finger lifts, so that this cursor is the one that stays:
                // the field picks out the word as the hold begins.
                val up = waitForUpOrCancellation(PointerEventPass.Initial) ?: return@awaitEachGesture
                up.consume()
                currentHold(down.position)
            }
        }
    }
}
