package com.orderafk.sadetv.ui

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.orderafk.sadetv.ui.theme.SadeTvDimens
import kotlinx.coroutines.delay

/** Hides the system bars while shown, and keeps the screen on while [keepScreenOn]. */
@Composable
internal fun FullscreenEffect(keepScreenOn: Boolean) {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars.show(WindowInsetsCompat.Type.systemBars()) }
    }
    DisposableEffect(window, keepScreenOn) {
        if (keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}

/** Every change of [interactions] starts the wait again. */
@Composable
internal fun AutoHideEffect(active: Boolean, interactions: Int, onHide: () -> Unit) {
    // Longer for people who use accessibility services or asked for more time.
    val timeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        originalTimeoutMillis = SadeTvDimens.OVERLAY_AUTO_HIDE_MS,
        containsIcons = true,
        containsText = true,
        containsControls = true,
    ) ?: SadeTvDimens.OVERLAY_AUTO_HIDE_MS
    LaunchedEffect(active, interactions) {
        if (active) {
            delay(timeout)
            onHide()
        }
    }
}
