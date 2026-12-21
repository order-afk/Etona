package com.orderafk.sadetv.ui.theme

/**
 * Raw ARGB tokens for the high-contrast palettes.
 *
 * Kept as plain [Long] values (no Compose types) so the WCAG contrast
 * guarantees can be verified in plain JVM unit tests. Every text/background
 * pairing below targets WCAG AAA (>= 7:1).
 */
data class PaletteTokens(
    val primary: Long,
    val onPrimary: Long,
    val primaryContainer: Long,
    val onPrimaryContainer: Long,
    val secondary: Long,
    val onSecondary: Long,
    val secondaryContainer: Long,
    val onSecondaryContainer: Long,
    val background: Long,
    val onBackground: Long,
    val surface: Long,
    val onSurface: Long,
    val surfaceVariant: Long,
    val onSurfaceVariant: Long,
    val error: Long,
    val onError: Long,
    val errorContainer: Long,
    val onErrorContainer: Long,
    val outline: Long,
    val outlineVariant: Long,
    /** Border drawn around the focused item on TV (3dp, see [SadeTvDimens]). */
    val focusBorder: Long,
    val scrim: Long,
) {
    /** Foreground/background pairs that must meet WCAG AAA (7:1). */
    fun textPairs(): Map<String, Pair<Long, Long>> = mapOf(
        "onPrimary/primary" to (onPrimary to primary),
        "onPrimaryContainer/primaryContainer" to (onPrimaryContainer to primaryContainer),
        "onSecondary/secondary" to (onSecondary to secondary),
        "onSecondaryContainer/secondaryContainer" to (onSecondaryContainer to secondaryContainer),
        "onBackground/background" to (onBackground to background),
        "onSurface/surface" to (onSurface to surface),
        "onSurfaceVariant/surfaceVariant" to (onSurfaceVariant to surfaceVariant),
        "onError/error" to (onError to error),
        "onErrorContainer/errorContainer" to (onErrorContainer to errorContainer),
        "primary/background" to (primary to background),
        "error/background" to (error to background),
    )

    /** Non-text indicators (focus ring) — must stand out strongly from surfaces. */
    fun focusPairs(): Map<String, Pair<Long, Long>> = mapOf(
        "focusBorder/background" to (focusBorder to background),
        "focusBorder/surface" to (focusBorder to surface),
        "focusBorder/surfaceVariant" to (focusBorder to surfaceVariant),
    )
}

object SadeTvPalette {
    val Light = PaletteTokens(
        primary = 0xFF0B3D91,
        onPrimary = 0xFFFFFFFF,
        primaryContainer = 0xFFD6E4FF,
        onPrimaryContainer = 0xFF001A41,
        secondary = 0xFF00483C,
        onSecondary = 0xFFFFFFFF,
        secondaryContainer = 0xFFCDEDE6,
        onSecondaryContainer = 0xFF00201A,
        background = 0xFFFFFFFF,
        onBackground = 0xFF000000,
        surface = 0xFFFFFFFF,
        onSurface = 0xFF000000,
        surfaceVariant = 0xFFEFEFEF,
        onSurfaceVariant = 0xFF1F1F1F,
        error = 0xFF8C0009,
        onError = 0xFFFFFFFF,
        errorContainer = 0xFFFFDAD6,
        onErrorContainer = 0xFF410002,
        outline = 0xFF3D3D3D,
        outlineVariant = 0xFF6B6B6B,
        focusBorder = 0xFF0B3D91,
        scrim = 0xFF000000,
    )

    val Dark = PaletteTokens(
        primary = 0xFFFFD54F,
        onPrimary = 0xFF000000,
        primaryContainer = 0xFF3A2E00,
        onPrimaryContainer = 0xFFFFE8A3,
        secondary = 0xFF80D8FF,
        onSecondary = 0xFF000000,
        secondaryContainer = 0xFF00344A,
        onSecondaryContainer = 0xFFD5F2FF,
        background = 0xFF000000,
        onBackground = 0xFFFFFFFF,
        surface = 0xFF121212,
        onSurface = 0xFFFFFFFF,
        surfaceVariant = 0xFF1E1E1E,
        onSurfaceVariant = 0xFFE6E6E6,
        error = 0xFFFF9E96,
        onError = 0xFF000000,
        errorContainer = 0xFF5C0006,
        onErrorContainer = 0xFFFFDAD6,
        outline = 0xFFC4C4C4,
        outlineVariant = 0xFF8F8F8F,
        focusBorder = 0xFFFFD54F,
        scrim = 0xFF000000,
    )
}
