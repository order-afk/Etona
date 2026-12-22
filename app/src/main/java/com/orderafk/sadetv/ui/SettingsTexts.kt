package com.orderafk.sadetv.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.orderafk.sadetv.R
import com.orderafk.sadetv.data.settings.AspectMode
import com.orderafk.sadetv.data.settings.ThemeMode
import com.orderafk.sadetv.data.settings.UiMode
import com.orderafk.sadetv.data.settings.VideoQuality
import com.orderafk.sadetv.player.QualityPolicy

// Labels shared by the Touch and TV UIs, so both always offer the same.

internal val THEME_OPTIONS = listOf(
    ThemeMode.LIGHT to R.string.theme_light,
    ThemeMode.DARK to R.string.theme_dark,
    ThemeMode.SYSTEM to R.string.theme_system,
)

internal val UI_MODE_OPTIONS = listOf(
    UiMode.AUTO to R.string.ui_mode_auto,
    UiMode.TOUCH to R.string.ui_mode_touch,
    UiMode.TV to R.string.ui_mode_tv,
)

@Composable
internal fun VideoQuality.label(policy: QualityPolicy): String =
    maxHeight?.let { stringResource(R.string.quality_height, it) }
        ?: stringResource(R.string.quality_auto, policy.autoMaxHeight)

@get:StringRes
internal val AspectMode.label: Int
    get() = when (this) {
        AspectMode.FIT -> R.string.aspect_fit
        AspectMode.ZOOM -> R.string.aspect_zoom
        AspectMode.FILL -> R.string.aspect_fill
    }

@StringRes
internal fun RefreshStatus.message(): Int? = when (this) {
    RefreshStatus.NONE -> null
    RefreshStatus.RUNNING -> R.string.refresh_running
    RefreshStatus.UPDATED -> R.string.refresh_updated
    RefreshStatus.FAILED -> R.string.refresh_failed
}

@Composable
internal fun ExternalStatus.message(): String = when (this) {
    ExternalStatus.Off -> stringResource(R.string.external_missing)
    ExternalStatus.Loading -> stringResource(R.string.external_loading)
    is ExternalStatus.Loaded -> stringResource(R.string.external_loaded, channelCount)
    ExternalStatus.Failed -> stringResource(R.string.external_failed)
}
