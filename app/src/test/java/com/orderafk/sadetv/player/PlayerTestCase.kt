package com.orderafk.sadetv.player

import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderCounters
import com.orderafk.sadetv.data.channels.Channel
import com.orderafk.sadetv.data.channels.StreamSource
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Drives the real ExoPlayer against a local HLS server. Only decoding is
 * faked. Player time is virtual and advances in [pumpUntil]; the network is real.
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-land-mdpi") // MatePad T8 screen, in pixels
abstract class PlayerTestCase internal constructor() {
    @get:Rule val videoDecoder = VideoDecoderRule()

    internal val server = HlsTestServer()
    internal val renderers = TestRenderers(RuntimeEnvironment.getApplication())
    protected val connectivity = MutableStateFlow(Connectivity.ONLINE)
    protected val metered = MutableStateFlow(false)
    protected val scope = CoroutineScope(Dispatchers.Main.immediate)
    protected val states = mutableListOf<PlaybackState>()
    protected var rebufferingSince = 0L
    protected lateinit var controller: SadePlayerController

    @Before
    fun setUp() {
        controller = SadePlayerController(
            RuntimeEnvironment.getApplication(), ::OkHttpClient, connectivity, metered, scope, renderers,
        )
        scope.launch {
            controller.state.collect {
                states += it
                if (it is PlaybackState.Rebuffering) rebufferingSince = SystemClock.elapsedRealtime()
            }
        }
    }

    @After
    fun tearDown() {
        controller.release()
        scope.cancel()
        server.close()
    }

    protected fun channel(vararg urls: String, id: String = "x") =
        Channel(id, id.uppercase(), "c", streams = urls.map { StreamSource(it) })

    protected fun awaitPlaying() = pumpUntil("playing") { controller.state.value is PlaybackState.Playing }

    protected fun awaitFailed(): PlaybackState.Failed {
        pumpUntil("failed") { controller.state.value is PlaybackState.Failed }
        return controller.state.value as PlaybackState.Failed
    }

    protected fun selectedHeights(): Set<Int> = controller.player.value?.currentTracks?.groups.orEmpty()
        .filter { it.type == C.TRACK_TYPE_VIDEO }
        .flatMap { group ->
            (0 until group.length).filter(group::isTrackSelected).map { group.getTrackFormat(it).height }
        }
        .toSet()

    protected fun selectedBitrates(): Set<Int> = controller.player.value?.currentTracks?.groups.orEmpty()
        .filter { it.type == C.TRACK_TYPE_VIDEO }
        .flatMap { group ->
            (0 until group.length).filter(group::isTrackSelected).map { group.getTrackFormat(it).bitrate }
        }
        .toSet()

    /** Plays the part of the video decoder, which does not run under Robolectric. */
    protected fun reportDecodedSize(bitrate: Int, width: Int, height: Int) {
        val events = renderers.videoEvents!!
        events.onVideoEnabled(DecoderCounters())
        events.onVideoInputFormatChanged(Format.Builder().setAverageBitrate(bitrate).build(), null)
        events.onVideoSizeChanged(VideoSize(width, height))
    }

    protected fun awaitSelectedHeights(): Set<Int> {
        pumpUntil("video selected") { selectedHeights().isNotEmpty() }
        return selectedHeights()
    }

    protected fun elapsedSince(start: Long) = SystemClock.elapsedRealtime() - start

    protected fun pump(virtualMs: Long, stepMs: Long = 20) {
        val end = SystemClock.elapsedRealtime() + virtualMs
        while (SystemClock.elapsedRealtime() < end) step(stepMs)
    }

    protected fun pumpUntil(what: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 60_000
        while (!condition()) {
            if (SystemClock.elapsedRealtime() > deadline) {
                throw AssertionError("Not reached: $what; states=$states; requests=${server.paths()}")
            }
            step(20)
        }
    }

    /** Lets virtual time pass, plus a little real time for the loader threads. */
    private fun step(ms: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
        Thread.sleep(2)
    }

    protected companion object {
        const val TV_SCREEN = "w1920dp-h1080dp-land-television-mdpi"
        const val FULL_HD_PHONE = "w360dp-h800dp-port-xxhdpi"
        const val QUAD_HD_TABLET = "w1280dp-h800dp-land-xhdpi"
    }
}
