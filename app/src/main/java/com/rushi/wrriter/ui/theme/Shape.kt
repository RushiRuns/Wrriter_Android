package com.rushi.wrriter.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** The two radii from tokens.css (--r-s, --r-l) plus full/circular (--r-full). */
object WrriterRadii {
    val small = RoundedCornerShape(8.dp)
    val large = RoundedCornerShape(16.dp)
    val full = CircleShape
}

val WrriterShapes = Shapes(
    extraSmall = WrriterRadii.small,
    small = WrriterRadii.small,
    medium = WrriterRadii.large,
    large = WrriterRadii.large,
    extraLarge = WrriterRadii.large,
)
