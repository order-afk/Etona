package com.orderafk.sadetv.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.tv.material3.MaterialTheme as TvMaterialTheme

/** User-selectable theme (Settings → Tema). */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

fun paletteFor(dark: Boolean): PaletteTokens =
    if (dark) SadeTvPalette.Dark else SadeTvPalette.Light

/**
 * Material 3 theme for the phone/tablet UI. Dynamic color is intentionally
 * not used: wallpaper-derived palettes cannot guarantee AAA contrast.
 */
@Composable
fun SadeTvTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val dark = themeMode.isDark()
    val scheme = remember(dark) { paletteFor(dark).toMaterialScheme(dark) }
    MaterialTheme(
        colorScheme = scheme,
        typography = SadeTvTypography,
        content = content,
    )
}

/**
 * Theme for the TV UI. Provides both the Compose-for-TV theme (tv-material
 * components) and the Material 3 theme (shared widgets such as dialogs), built
 * from the same palette so both look identical.
 */
@Composable
fun SadeTvTvTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val dark = themeMode.isDark()
    val palette = paletteFor(dark)
    val tvScheme = remember(dark) { palette.toTvScheme(dark) }
    val m3Scheme = remember(dark) { palette.toMaterialScheme(dark) }
    TvMaterialTheme(colorScheme = tvScheme, typography = SadeTvTvTypography) {
        MaterialTheme(colorScheme = m3Scheme, typography = SadeTvTypography, content = content)
    }
}
