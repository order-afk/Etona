package com.orderafk.sadetv.player

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.orderafk.sadetv.data.channels.Channel
import com.orderafk.sadetv.data.channels.StreamSource
import com.orderafk.sadetv.data.settings.AspectMode
import com.orderafk.sadetv.ui.onEmptyActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Apart from [PlayerHostTest], because only the first test of a process
 * recomposes without the Compose test rule.
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
class PlayerHostAspectTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule val rules: RuleChain = compose.onEmptyActivity()

    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private val controller = SadePlayerController(
        RuntimeEnvironment.getApplication(),
        ::OkHttpClient,
        MutableStateFlow(Connectivity.ONLINE),
        MutableStateFlow(false),
        scope,
        TestRenderers(RuntimeEnvironment.getApplication()),
    )

    @After
    fun tearDown() {
        controller.release()
        scope.cancel()
    }

    @Test
    fun aspectMode_changesThePictureButNeitherViewNorPlayer() {
        var aspectMode by mutableStateOf(AspectMode.FIT)
        // Creates the player; whether the address answers does not matter here.
        controller.play(Channel("x", "X", "c", streams = listOf(StreamSource("http://localhost:1/x.m3u8"))))
        compose.setContent { PlayerHost(controller, aspectMode = aspectMode) }
        compose.waitForIdle()
        val view = playerView()
        val player = view.player
        assertNotNull(player)
        assertEquals(AspectRatioFrameLayout.RESIZE_MODE_FIT, view.resizeMode)

        val expected = mapOf(
            AspectMode.ZOOM to AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
            AspectMode.FILL to AspectRatioFrameLayout.RESIZE_MODE_FILL,
            AspectMode.FIT to AspectRatioFrameLayout.RESIZE_MODE_FIT,
        )
        for ((mode, resizeMode) in expected) {
            aspectMode = mode
            compose.waitForIdle()
            assertEquals("$mode", resizeMode, view.resizeMode)
            assertSame(view, playerView())
            assertSame(player, view.player)
        }
    }

    private fun playerView(): PlayerView = checkNotNull(compose.activity.window.decorView.findPlayerView())

    private fun View.findPlayerView(): PlayerView? = when (this) {
        is PlayerView -> this
        is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).findPlayerView() }
        else -> null
    }
}
