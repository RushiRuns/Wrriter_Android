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

/** The web link drawn at [position], if there is one. */
fun linkUnder(layout: TextLayoutResult, spans: List<MarkdownSpan>, shown: ShownText, position: Offset): MarkdownSpan? {
    val length = layout.layoutInput.text.length
    return spans.firstOrNull { span ->
        if (span.style != MarkdownStyle.WEB_LINK || span.url == null) return@firstOrNull false
        // From the icon, where there is one, to the last letter.
        val from = shown.cursor(span.start)
        val to = shown.cursor(span.end).coerceAtMost(length)
        (from until to).any { layout.getBoundingBox(it).contains(position) }
    }
}

/**
 * Follows a link that is tapped, before the text field below sees the tap. A
 * long press or a drag is left to the field, to select text or scroll.
 */
fun Modifier.openLinksOnTap(linkAt: (Offset) -> String?, open: (String) -> Unit): Modifier = composed {
    val currentLinkAt by rememberUpdatedState(linkAt)
    val currentOpen by rememberUpdatedState(open)
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val url = currentLinkAt(down.position) ?: return@awaitEachGesture
            val up = waitForUpOrCancellation(PointerEventPass.Initial) ?: return@awaitEachGesture
            if (up.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) {
                up.consume()
                currentOpen(url)
            }
        }
    }
}
