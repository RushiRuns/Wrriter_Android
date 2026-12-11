package com.rushi.wrriter.ui.theme

import androidx.compose.animation.core.CubicBezierEasing

/** The four speeds and three curves from tokens.css (Features 8). Durations are
 *  milliseconds, ready to hand to Compose's tween(durationMillis = …). */
object WrriterMotion {
    const val instant = 0
    const val fast = 100
    const val base = 180
    const val slow = 280

    val easeArrive = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    val easeMove = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
    val easeLeave = CubicBezierEasing(0.4f, 0f, 1f, 1f)
}
