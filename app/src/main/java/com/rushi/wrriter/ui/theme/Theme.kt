package com.rushi.wrriter.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

private val LocalWrriterColors = staticCompositionLocalOf { LightWrriterColors }
private val LocalWrriterTextStyles = staticCompositionLocalOf { wrriterTextStyles(WrriterFontFamily) }

/**
 * The Wrriter design system, ported from the desktop app's tokens.css.
 *
 * Usage mirrors MaterialTheme itself:
 *   WrriterTheme {
 *       Text("Hello", style = WrriterTheme.textStyles.title, color = WrriterTheme.colors.tx)
 *   }
 *
 * Material3 components keep working as normal inside this wrapper (colorScheme and
 * typography are mapped from the same tokens), so you can mix stock Material
 * components with the exact Wrriter tokens as each screen needs.
 */
object WrriterTheme {
    val colors: WrriterColors
        @Composable get() = LocalWrriterColors.current

    val textStyles: WrriterTextStyles
        @Composable get() = LocalWrriterTextStyles.current

    val spacing = WrriterSpacing
    val dimens = WrriterDimens
    val radii = WrriterRadii
    val motion = WrriterMotion

    @Composable
    operator fun invoke(
        darkTheme: Boolean = isSystemInDarkTheme(),
        content: @Composable () -> Unit,
    ) {
        val wrriterColors = if (darkTheme) DarkWrriterColors else LightWrriterColors
        val textStyles = wrriterTextStyles(WrriterFontFamily)

        CompositionLocalProvider(
            LocalWrriterColors provides wrriterColors,
            LocalWrriterTextStyles provides textStyles,
        ) {
            MaterialTheme(
                colorScheme = wrriterMaterialColorScheme(wrriterColors, darkTheme),
                typography = wrriterMaterialTypography(textStyles),
                shapes = WrriterShapes,
                content = content,
            )
        }
    }
}
