package com.rushi.wrriter.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.rushi.wrriter.R

/**
 * The desktop app bundles Inter (@fontsource-variable/inter) for visual parity.
 * Wrriter must stay fully offline (see ARCHITECTURE.md), so this must be a font
 * bundled in res/font/, never a Google Fonts "downloadable font" fetched at runtime.
 *
 * To switch this on:
 *  1. Drop static Inter weights (Regular/Medium/SemiBold/Bold/ExtraBold .ttf) into
 *     app/src/main/res/font/ as inter_regular.ttf, inter_medium.ttf, inter_semibold.ttf,
 *     inter_bold.ttf, inter_extrabold.ttf (get them from fonts.google.com/specimen/Inter,
 *     or copy the same files the desktop app already ships in node_modules).
 *  2. Replace the line below with:
 *       val WrriterFontFamily = FontFamily(
 *           Font(R.font.inter_regular, FontWeight.Normal),
 *           Font(R.font.inter_medium, FontWeight.Medium),
 *           Font(R.font.inter_semibold, FontWeight.SemiBold),
 *           Font(R.font.inter_bold, FontWeight.Bold),
 *           Font(R.font.inter_extrabold, FontWeight.ExtraBold),
 *       )
 */
val WrriterFontFamily: FontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_extrabold, FontWeight.ExtraBold),
)

/** The 11/13/15/18/24/38 type scale from tokens.css, with its matching line heights,
 *  weights and letter-spacing. This covers app chrome (lists, bars, titles); the
 *  in-note heading/quote/code scale (--fs-sec, --fs-sub, --fs-quote, --fs-code) belongs
 *  to the editor and will be added alongside it. */
data class WrriterTextStyles(
    val label: TextStyle,
    val small: TextStyle,
    val ui: TextStyle,
    val read: TextStyle,
    val h2: TextStyle,
    val title: TextStyle,
)

fun wrriterTextStyles(fontFamily: FontFamily): WrriterTextStyles = WrriterTextStyles(
    label = TextStyle(
        fontFamily = fontFamily,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.06.em,
    ),
    small = TextStyle(
        fontFamily = fontFamily,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal,
    ),
    ui = TextStyle(
        fontFamily = fontFamily,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
    ),
    read = TextStyle(
        fontFamily = fontFamily,
        fontSize = 18.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.Normal,
    ),
    h2 = TextStyle(
        fontFamily = fontFamily,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.02).em,
    ),
    title = TextStyle(
        fontFamily = fontFamily,
        fontSize = 38.sp,
        lineHeight = 48.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.03).em,
    ),
)

/** Material3 Typography slots mapped onto the same scale, so stock components
 *  (TopAppBar title, ListItem text, …) use Inter and the right sizes automatically. */
fun wrriterMaterialTypography(styles: WrriterTextStyles): Typography = Typography(
    // Dialog titles use headlineSmall, menus and small headings titleSmall: unmapped slots would stay in Roboto.
    headlineSmall = styles.h2,
    titleSmall = styles.small.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = styles.h2,
    titleMedium = styles.ui.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = styles.read,
    bodyMedium = styles.ui,
    bodySmall = styles.small,
    labelLarge = styles.ui.copy(fontWeight = FontWeight.Medium),
    labelMedium = styles.small.copy(fontWeight = FontWeight.Medium),
    labelSmall = styles.label,
)
