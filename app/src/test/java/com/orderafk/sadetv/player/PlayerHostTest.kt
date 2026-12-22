package com.orderafk.sadetv.player

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.orderafk.sadetv.data.channels.Channel
import com.orderafk.sadetv.data.channels.StreamSource
import com.orderafk.sadetv.data.settings.VideoQuality
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
class PlayerHostTest {
    @get:Rule val videoDecoder = VideoDecoderRule()

    private val server = HlsTestServer()
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private val controller = SadePlayerController(
        RuntimeEnvironment.getApplication(),
        ::OkHttpClient,
        MutableStateFlow(Connectivity.ONLINE),
        MutableStateFlow(false),
        scope,
        TestRenderers(RuntimeEnvironment.getApplication()),
    )

    /** Changing it recomposes the host. */
    private var padding by mutableIntStateOf(0)

    class HostActivity : ComponentActivity() {
        override fun onCreate(savedInstanceState: android.os.Bundle?) {
            super.onCreate(savedInstanceState)
            content?.let { it(this) }
        }
    }

    @After
    fun tearDown() {
        content = null
        controller.release()
        scope.cancel()
        server.close()
    }

    @Test
    fun playbackSurvivesRecompositionAndRecreation_andStopsInBackground() {
        content = { activity ->
            activity.setContent { PlayerHost(controller, Modifier.padding(padding.dp)) }
        }
        val activity = Robolectric.buildActivity(HostActivity::class.java).setup()
        controller.play(Channel("x", "X", "c", streams = listOf(StreamSource(server.audio("ok")))))
        awaitPlaying()
        pumpUntil { activity.get().playerView()?.player != null }
        val view = activity.get().playerView()
        val player: Player? = controller.player.value
        assertSame(player, view!!.player)

        repeat(3) {
            padding++
            pump()
        }
        assertSame("same view after recomposition", view, activity.get().playerView())
        assertSame(player, view.player)

        activity.recreate()
        pumpUntil { activity.get().playerView()?.player != null }
        val newView = activity.get().playerView()
        assertNotSame(view, newView)
        assertSame("new activity adopts the running player", player, newView!!.player)
        assertNull("old view lets go", view.player)
        assertTrue(controller.state.value is PlaybackState.Playing)
        assertEquals("never reloaded", 1, manifestRequests())

        controller.configure(PlaybackMode.TV, VideoQuality.AUTO)
        awaitPlaying()
        pumpUntil { newView.player === controller.player.value }
        assertNotSame(player, newView.player)

        activity.pause().stop()
        pump()
        assertEquals(Player.STATE_IDLE, controller.player.value!!.playbackState)
        val before = manifestRequests()
        activity.restart().start().resume()
        awaitPlaying()
        assertEquals(before + 1, manifestRequests())
        assertNotNull(activity.get().playerView()!!.player)
        activity.pause().stop().destroy()
    }

    private fun manifestRequests() = server.paths().count { it == "/ok.m3u8" }

    private fun ComponentActivity.playerView(): PlayerView? = window.decorView.findPlayerView()

    private fun View.findPlayerView(): PlayerView? = when (this) {
        is PlayerView -> this
        is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).findPlayerView() }
        else -> null
    }

    private fun awaitPlaying() = pumpUntil { controller.state.value is PlaybackState.Playing }

    private fun pump() = repeat(10) { step() }

    private fun pumpUntil(condition: () -> Boolean) {
        repeat(3_000) {
            if (condition()) return
            step()
        }
        throw AssertionError("Not reached; state=${controller.state.value}, requests=${server.paths()}")
    }

    private fun step() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        Thread.sleep(2)
    }

    private companion object {
        var content: ((ComponentActivity) -> Unit)? = null
    }
}
