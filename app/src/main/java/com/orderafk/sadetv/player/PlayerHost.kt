package com.orderafk.sadetv.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.view.ViewGroup.LayoutParams
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.orderafk.sadetv.data.settings.AspectMode

/**
 * The single video surface. Recomposition never touches playback, and an
 * activity recreated by a configuration change attaches to the running player.
 * Playback stops only when the app actually leaves the screen.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerHost(
    controller: SadePlayerController,
    modifier: Modifier = Modifier,
    aspectMode: AspectMode = AspectMode.FIT,
) {
    val player by controller.player.collectAsStateWithLifecycle()
    val activity = LocalContext.current.findActivity()

    LifecycleStartEffect(controller) {
        controller.onForeground()
        onStopOrDispose {
            // Also runs when the host merely leaves the composition; the
            // activity is still started then and playback must go on.
            val stopped = !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            if (stopped && activity?.isChangingConfigurations != true) controller.onBackground()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            PlayerView(context).apply {
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
                useController = false // Each UI draws its own large controls.
                setShutterBackgroundColor(Color.BLACK)
                isFocusable = false // Must not steal D-pad focus from Compose.
            }
        },
        update = { view ->
            if (view.player !== player) view.player = player
            if (view.resizeMode != aspectMode.resizeMode) view.resizeMode = aspectMode.resizeMode
        },
        onRelease = { view -> view.player = null },
    )
}

private val AspectMode.resizeMode: Int
    @OptIn(UnstableApi::class)
    get() = when (this) {
        AspectMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        AspectMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        AspectMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    }

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
