package com.orderafk.sadetv.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.ColorScheme as TvColorScheme
import androidx.tv.material3.darkColorScheme as tvDarkColorScheme
import androidx.tv.material3.lightColorScheme as tvLightColorScheme

internal fun PaletteTokens.toMaterialScheme(dark: Boolean): ColorScheme {
    val p = this
    // Surface containers are mapped flat (surface / surfaceVariant) so no tonal
    // elevation tint ever lowers text contrast.
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = Color(p.primary),
        onPrimary = Color(p.onPrimary),
        primaryContainer = Color(p.primaryContainer),
        onPrimaryContainer = Color(p.onPrimaryContainer),
        inversePrimary = Color(p.primaryContainer),
        secondary = Color(p.secondary),
        onSecondary = Color(p.onSecondary),
        secondaryContainer = Color(p.secondaryContainer),
        onSecondaryContainer = Color(p.onSecondaryContainer),
        tertiary = Color(p.secondary),
        onTertiary = Color(p.onSecondary),
        tertiaryContainer = Color(p.secondaryContainer),
        onTertiaryContainer = Color(p.onSecondaryContainer),
        background = Color(p.background),
        onBackground = Color(p.onBackground),
        surface = Color(p.surface),
        onSurface = Color(p.onSurface),
        surfaceVariant = Color(p.surfaceVariant),
        onSurfaceVariant = Color(p.onSurfaceVariant),
        surfaceTint = Color(p.surface),
        inverseSurface = Color(p.onBackground),
        inverseOnSurface = Color(p.background),
        error = Color(p.error),
        onError = Color(p.onError),
        errorContainer = Color(p.errorContainer),
        onErrorContainer = Color(p.onErrorContainer),
        outline = Color(p.outline),
        outlineVariant = Color(p.outlineVariant),
        scrim = Color(p.scrim),
        surfaceBright = Color(p.surfaceVariant),
        surfaceDim = Color(p.surface),
        surfaceContainerLowest = Color(p.surface),
        surfaceContainerLow = Color(p.surface),
        surfaceContainer = Color(p.surfaceVariant),
        surfaceContainerHigh = Color(p.surfaceVariant),
        surfaceContainerHighest = Color(p.surfaceVariant),
    )
}

internal fun PaletteTokens.toTvScheme(dark: Boolean): TvColorScheme {
    val p = this
    return if (dark) {
        tvDarkColorScheme(
            primary = Color(p.primary),
            onPrimary = Color(p.onPrimary),
            primaryContainer = Color(p.primaryContainer),
            onPrimaryContainer = Color(p.onPrimaryContainer),
            secondary = Color(p.secondary),
            onSecondary = Color(p.onSecondary),
            secondaryContainer = Color(p.secondaryContainer),
            onSecondaryContainer = Color(p.onSecondaryContainer),
            background = Color(p.background),
            onBackground = Color(p.onBackground),
            surface = Color(p.surface),
            onSurface = Color(p.onSurface),
            surfaceVariant = Color(p.surfaceVariant),
            onSurfaceVariant = Color(p.onSurfaceVariant),
            surfaceTint = Color(p.surface),
            error = Color(p.error),
            onError = Color(p.onError),
            errorContainer = Color(p.errorContainer),
            onErrorContainer = Color(p.onErrorContainer),
            border = Color(p.focusBorder),
            borderVariant = Color(p.outline),
            scrim = Color(p.scrim),
        )
    } else {
        tvLightColorScheme(
            primary = Color(p.primary),
            onPrimary = Color(p.onPrimary),
            primaryContainer = Color(p.primaryContainer),
            onPrimaryContainer = Color(p.onPrimaryContainer),
            secondary = Color(p.secondary),
            onSecondary = Color(p.onSecondary),
            secondaryContainer = Color(p.secondaryContainer),
            onSecondaryContainer = Color(p.onSecondaryContainer),
            background = Color(p.background),
            onBackground = Color(p.onBackground),
            surface = Color(p.surface),
            onSurface = Color(p.onSurface),
            surfaceVariant = Color(p.surfaceVariant),
            onSurfaceVariant = Color(p.onSurfaceVariant),
            surfaceTint = Color(p.surface),
            error = Color(p.error),
            onError = Color(p.onError),
            errorContainer = Color(p.errorContainer),
            onErrorContainer = Color(p.onErrorContainer),
            border = Color(p.focusBorder),
            borderVariant = Color(p.outline),
            scrim = Color(p.scrim),
        )
    }
}
