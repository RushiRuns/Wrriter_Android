package com.rushi.wrriter.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.rushi.wrriter.domain.InlineTags

/**
 * Every value here is ported 1:1 from the desktop app's tokens.css
 * (C:\Dev\Wrriter\src\renderer\styles\tokens.css). Keep the two in sync by hand:
 * there is no shared source of truth between the web/Electron tokens and this file.
 */
data class WrriterColors(
    val bar: Color,
    val side: Color,
    val list: Color,
    val ed: Color,
    val field: Color,
    val line: Color,
    val divider: Color,
    val tx: Color,
    val tx2: Color,
    val tx3: Color,
    val hover: Color,
    val popover: Color,
    val accent: Color,
    val soft: Color,
    val selectionBg: Color,
    val onAccent: Color,
    val link: Color,
    val tile: Color,
    val vaultPersonal: Color,
    val vaultWork: Color,
    val ok: Color,
    val danger: Color,
    val tag1: Color,
    val tag2: Color,
    val tag3: Color,
    val tag4: Color,
    val tag5: Color,
    val highlightCoral: Color,
    val highlightLilac: Color,
    val highlightAmber: Color,
    val highlightMint: Color,
    val highlightSky: Color,
    /** Fill of the selected note row and the active tile (desktop --pick). */
    val pick: Color,
    /** Fill of the selected folder row (desktop --pick-f). */
    val pickFolder: Color,
    /** Title text on a selected row (desktop --pick-1). */
    val onPick: Color,
    /** Secondary text on a selected row (desktop --pick-2). */
    val onPick2: Color,
    /** Search-match highlight behind text (desktop --mk1). */
    val mark: Color,
    /** Folder icons (desktop --fold). */
    val fold: Color,
)

val LightWrriterColors = WrriterColors(
    bar = Color(0xFFEEEDEB),
    side = Color(0xFFF5F4F2),
    list = Color(0xFFFFFFFF),
    ed = Color(0xFFFFFFFF),
    field = Color(0xFFFFFFFF),
    line = Color(0x14000000),
    divider = Color(0x24000000),
    tx = Color(0xFF1D1D1F),
    tx2 = Color(0xFF5E5E5E),
    tx3 = Color(0xFF6B6B6B),
    hover = Color(0x0D000000),
    popover = Color(0xFFFFFFFF),
    accent = Color(0xFFFFE066),
    soft = Color(0x6BFFE066),
    selectionBg = Color(0xB3FFE066),
    onAccent = Color(0xFF2A2208),
    link = Color(0xFF1D1D1F),
    tile = Color(0x0D000000),
    vaultPersonal = Color(0xFF456EB8),
    vaultWork = Color(0xFF2F7A62),
    ok = Color(0xFF2E8B57),
    danger = Color(0xFFC42B1C),
    tag1 = Color(0xFFC15343),
    tag2 = Color(0xFF2A836F),
    tag3 = Color(0xFF2B7BB6),
    tag4 = Color(0xFF7F66C2),
    tag5 = Color(0xFF9B6B1C),
    highlightCoral = Color(0xFFE8604C),
    highlightLilac = Color(0xFF8B6FD6),
    highlightAmber = Color(0xFFD9921B),
    highlightMint = Color(0xFF2FA58A),
    highlightSky = Color(0xFF2F96E0),
    pick = Color(0xFFFFE066),
    pickFolder = Color(0xFFFFE066),
    onPick = Color(0xFF1D1D1F),
    onPick2 = Color(0xC21D1D1F),
    mark = Color(0xFFFFEB99),
    fold = Color(0xFFAD8500),
)

val DarkWrriterColors = WrriterColors(
    bar = Color(0xFF323232),
    side = Color(0xFF2B2B2B),
    list = Color(0xFF232323),
    ed = Color(0xFF1E1E1E),
    field = Color(0x12FFFFFF),
    line = Color(0x14FFFFFF),
    divider = Color(0x24FFFFFF),
    tx = Color(0xFFF2F2F2),
    tx2 = Color(0xFFA6A6A6),
    tx3 = Color(0xFF9C9C9C),
    hover = Color(0x0FFFFFFF),
    popover = Color(0xFF353535),
    accent = Color(0xFFFFE27A),
    soft = Color(0x33FFE27A),
    selectionBg = Color(0x57FFE27A),
    onAccent = Color(0xFF1D1700),
    link = Color(0xFFF2F2F2),
    tile = Color(0x0FFFFFFF),
    vaultPersonal = Color(0xFF456EB8),
    vaultWork = Color(0xFF2F7A62),
    ok = Color(0xFF2E8B57),
    danger = Color(0xFFFF8A75),
    tag1 = Color(0xFFEE8879),
    tag2 = Color(0xFF63BCA7),
    tag3 = Color(0xFF63B0E8),
    tag4 = Color(0xFFA893E0),
    tag5 = Color(0xFFE2AD54),
    highlightCoral = Color(0xFFFF8A75),
    highlightLilac = Color(0xFFB6A0F7),
    highlightAmber = Color(0xFFF0BE55),
    highlightMint = Color(0xFF52CDAA),
    highlightSky = Color(0xFF66BDF5),
    pick = Color(0xFF8C6D1C),
    pickFolder = Color(0xFF6A5418),
    onPick = Color(0xFFFFFFFF),
    onPick2 = Color(0xF2FFFFFF),
    mark = Color(0x52FFD646),
    fold = Color(0xFFFFE27A),
)

/** One of the five tag colours, the same for a tag everywhere. */
fun WrriterColors.tagColor(tag: String): Color =
    listOf(tag1, tag2, tag3, tag4, tag5)[InlineTags.colorIndex(tag)]

/** Material3 slots mapped from the tokens above, so stock Material components (Scaffold, TopAppBar, …) pick up the Wrriter palette automatically. */
fun wrriterMaterialColorScheme(colors: WrriterColors, isDark: Boolean) =
    if (isDark) {
        darkColorScheme(
            // Yellow is a fill colour, never a text colour: text buttons and rings use the ink colour, like the desktop app.
            primary = colors.tx,
            onPrimary = colors.ed,
            primaryContainer = colors.accent,
            onPrimaryContainer = colors.onAccent,
            background = colors.ed,
            onBackground = colors.tx,
            surface = colors.list,
            onSurface = colors.tx,
            surfaceVariant = colors.side,
            onSurfaceVariant = colors.tx2,
            outline = colors.divider,
            outlineVariant = colors.line,
            error = colors.danger,
            // Without these, cards, menus and dialogs fall back to Material's purple-grey.
            secondaryContainer = colors.soft,
            onSecondaryContainer = colors.tx,
            surfaceTint = colors.tx,
            surfaceContainerLowest = colors.ed,
            surfaceContainerLow = colors.popover,
            surfaceContainer = colors.popover,
            surfaceContainerHigh = colors.popover,
            surfaceContainerHighest = colors.side,
        )
    } else {
        lightColorScheme(
            // Yellow is a fill colour, never a text colour: text buttons and rings use the ink colour, like the desktop app.
            primary = colors.tx,
            onPrimary = colors.ed,
            primaryContainer = colors.accent,
            onPrimaryContainer = colors.onAccent,
            background = colors.ed,
            onBackground = colors.tx,
            surface = colors.list,
            onSurface = colors.tx,
            surfaceVariant = colors.side,
            onSurfaceVariant = colors.tx2,
            outline = colors.divider,
            outlineVariant = colors.line,
            error = colors.danger,
            // Without these, cards, menus and dialogs fall back to Material's purple-grey.
            secondaryContainer = colors.soft,
            onSecondaryContainer = colors.tx,
            surfaceTint = colors.tx,
            surfaceContainerLowest = colors.ed,
            surfaceContainerLow = colors.popover,
            surfaceContainer = colors.popover,
            surfaceContainerHigh = colors.popover,
            surfaceContainerHighest = colors.side,
        )
    }
