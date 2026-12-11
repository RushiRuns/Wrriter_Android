package com.rushi.wrriter.ui.theme

import androidx.compose.ui.unit.dp

/** The 4/8/12/16/24/32/48/64 spacing scale from tokens.css (--s-1 … --s-8). */
object WrriterSpacing {
    val s1 = 4.dp
    val s2 = 8.dp
    val s3 = 12.dp
    val s4 = 16.dp
    val s5 = 24.dp
    val s6 = 32.dp
    val s7 = 48.dp
    val s8 = 64.dp
}

/** Control sizing shared with the desktop app (--ctl, --tile-size). Pane-geometry tokens
 *  like --sidew / --listw are deliberately left out: those describe the desktop's
 *  multi-pane layout, which the phone UI does not reuse. */
object WrriterDimens {
    val controlHeight = 32.dp
    val tileSize = 48.dp
}
