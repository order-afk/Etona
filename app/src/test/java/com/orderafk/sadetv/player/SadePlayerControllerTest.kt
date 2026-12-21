package com.orderafk.sadetv.player

import android.media.AudioManager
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
import com.orderafk.sadetv.data.settings.VideoQuality
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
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
class SadePlayerControllerTest {
    @get:Rule val videoDecoder = VideoDecoderRule()

    private val server = HlsTestServer()
    private val renderers = TestRenderers(RuntimeEnvironment.getApplication())
    private val connectivity = MutableStateFlow(Connectivity.ONLINE)
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private val states = mutableListOf<PlaybackState>()
    private var rebufferingSince = 0L
    private lateinit var controller: SadePlayerController

    @Before
    fun setUp() {
        controller = SadePlayerController(
            RuntimeEnvironment.getApplication(), OkHttpClient(), connectivity, scope,
            renderers,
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

    // ------------------------------------------------------------ Fallback

    @Test
    fun workingStream_playsWithoutRetryMessage() {
        val channel = channel(server.audio("ok"))
        controller.play(channel)
        awaitPlaying()
        assertEquals(
            listOf(PlaybackState.Idle, PlaybackState.Connecting(channel), PlaybackState.Playing(channel)),
            states,
        )
        pump(5_000)
        assertTrue("really progresses", controller.player.value!!.currentPosition in 4_500..5_500)
    }

    @Test
    fun deadLinks_advanceSilentlyInOrderWithoutRepeats() {
        val channel = channel(
            server.status("/a.m3u8", 403),
            server.status("/b.m3u8", 404),
            server.status("/c.m3u8", 410),
            server.text("/d.m3u8", "<html>not a playlist</html>"),
            server.audio("ok"),
        )
        val startedAt = SystemClock.elapsedRealtime()
        controller.play(channel)
        awaitPlaying()

        assertEquals(
            listOf("/a.m3u8", "/b.m3u8", "/c.m3u8", "/d.m3u8", "/ok.m3u8"),
            server.paths().filter { it.endsWith(".m3u8") },
        )
        assertTrue("Dead links must not wait for the timeout", elapsedSince(startedAt) < 8_000)
        assertEquals(
            listOf(
                PlaybackState.Idle,
                PlaybackState.Connecting(channel),
                PlaybackState.Retrying(channel),
                PlaybackState.Playing(channel),
            ),
            states,
        )
    }

    @Test
    fun allStreamsFailed_offersRetryAndNextChannel() {
        val broken = channel(server.status("/a.m3u8", 404), server.status("/b.m3u8", 403), id = "broken")
        val good = channel(server.audio("ok"), id = "good")
        controller.play(broken, listOf(broken, good))
        val failed = awaitFailed()
        assertEquals(FailureReason.ALL_STREAMS_FAILED, failed.reason)
        assertEquals(listOf(PlaybackAction.RETRY, PlaybackAction.NEXT_CHANNEL), failed.actions)

        server.audio("a") // The first source comes back.
        controller.perform(PlaybackAction.RETRY)
        awaitPlaying()
        assertEquals("broken", controller.state.value.channel?.id)

        controller.perform(PlaybackAction.NEXT_CHANNEL)
        awaitPlaying()
        assertEquals("good", controller.state.value.channel?.id)
    }

    @Test
    fun emptyOrPlaceholderStreams_failWithoutTouchingThePlayer() {
        for (channel in listOf(channel(), channel("", "  "))) {
            controller.play(channel, listOf(channel))
            val failed = controller.state.value as PlaybackState.Failed
            assertEquals(FailureReason.ALL_STREAMS_FAILED, failed.reason)
            assertEquals("No other channel to offer", listOf(PlaybackAction.RETRY), failed.actions)
            controller.retry()
            assertTrue(controller.state.value is PlaybackState.Failed)
        }
        assertNull(controller.player.value)
        controller.play(channel(), emptyList())
        controller.next() // An empty channel list must not crash either.
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun invalidUrlOrHeader_fallsBackInsteadOfCrashing() {
        val streams = listOf(
            StreamSource("not a url"),
            StreamSource("ftp://host/x.m3u8"),
            StreamSource(server.url("/x.m3u8"), userAgent = "Kötü\nBaşlık"),
            StreamSource(server.audio("ok")),
        )
        controller.play(Channel("x", "X", "c", streams = streams))
        awaitPlaying()
    }

    // ------------------------------------------------------------- Timeout

    @Test
    fun silentServer_isAbandonedAfter8Seconds() {
        val channel = channel(server.hanging("/hang.m3u8"), server.audio("ok"))
        val startedAt = SystemClock.elapsedRealtime()
        controller.play(channel)
        pumpUntil("retrying") { states.any { it is PlaybackState.Retrying } }
        assertTrue("after ${elapsedSince(startedAt)} ms", elapsedSince(startedAt) in 8_000..8_200)
        awaitPlaying()
    }

    @Test
    fun everyStreamGetsItsOwn8Seconds() {
        controller.play(channel(server.hanging("/1.m3u8"), server.hanging("/2.m3u8")))
        val startedAt = SystemClock.elapsedRealtime()
        awaitFailed()
        assertTrue("after ${elapsedSince(startedAt)} ms", elapsedSince(startedAt) in 16_000..16_400)
    }

    @Test
    fun stallDuringPlayback_switchesStreamAfter8Seconds() {
        val hang = { MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE) }
        controller.play(channel(server.audio("bad", brokenFrom = 3, broken = hang), server.audio("ok")))
        awaitPlaying()
        pumpUntil("retrying") { states.any { it is PlaybackState.Retrying } }
        assertTrue("after ${elapsedSince(rebufferingSince)} ms", elapsedSince(rebufferingSince) in 7_900..8_200)
        awaitPlaying()
        assertTrue(server.paths().contains("/ok.m3u8"))
    }

    @Test
    fun singleStream_reconnectsAfterStablePlaybackBreaks() {
        // 32 seconds of content pass the stability threshold, then the source dies.
        controller.play(channel(server.audio("only", brokenFrom = 8)))
        awaitPlaying()
        pumpUntil("retrying") { states.any { it is PlaybackState.Retrying } }
        awaitPlaying()
        assertEquals(2, server.paths().count { it == "/only.m3u8" })
    }

    // ------------------------------------------------------------- Headers

    @Test
    fun headers_areSentOnEveryRequestOfTheirStreamOnly() {
        server.audio("ok")
        val streams = listOf(
            StreamSource(server.status("/a.m3u8", 403), "Agent-A", "https://a.example/"),
            StreamSource(server.status("/b.m3u8", 403), userAgent = "Agent-B"),
            StreamSource(server.status("/c.m3u8", 403), referer = "https://c.example/"),
            StreamSource(server.url("/ok.m3u8")),
        )
        controller.play(Channel("x", "X", "c", streams = streams))
        awaitPlaying()

        fun headers(prefix: String) = server.requests
            .filter { it.path!!.startsWith(prefix) }
            .map { it.getHeader("User-Agent") to it.getHeader("Referer") }
            .toSet()

        val default = server.requests.last().getHeader("User-Agent")
        assertTrue(default!!.startsWith("okhttp/"))
        assertEquals(setOf<Pair<String?, String?>>("Agent-A" to "https://a.example/"), headers("/a"))
        assertEquals(setOf<Pair<String?, String?>>("Agent-B" to null), headers("/b"))
        assertEquals(setOf<Pair<String?, String?>>(default to "https://c.example/"), headers("/c"))
        assertEquals(setOf<Pair<String?, String?>>(default to null), headers("/ok"))
    }

    @Test
    fun headers_coverSegmentsToo() {
        controller.play(
            Channel("x", "X", "c", streams = listOf(StreamSource(server.audio("ok"), "UA", "https://r/"))),
        )
        awaitPlaying()
        val segments = server.requests.filter { it.path!!.endsWith(".aac") }
        assertTrue(segments.isNotEmpty())
        assertTrue(segments.all { it.getHeader("User-Agent") == "UA" && it.getHeader("Referer") == "https://r/" })
    }

    // ------------------------------------------------------- Resolution cap

    @Test
    fun touchMode_neverRequestsAbove720p() {
        controller.play(channel(server.video("v", 360, 480, 720, 1080, 2160)))
        val selected = awaitSelectedHeights()
        assertEquals(setOf(360, 480, 720), selected)
        pump(3_000)
        assertFalse(server.paths().any { it.contains("1080") || it.contains("2160") })
    }

    @Test
    @Config(qualifiers = TV_SCREEN)
    fun tvMode_neverRequestsAbove1080p() {
        controller.configure(PlaybackMode.TV, VideoQuality.AUTO)
        controller.play(channel(server.video("v", 480, 720, 1080, 2160)))
        assertEquals(setOf(480, 720, 1080), awaitSelectedHeights())
        pump(3_000)
        assertFalse(server.paths().any { it.contains("2160") })
    }

    @Test
    fun touchMode_playsSingleOversizedRungAsLastResort() {
        controller.play(channel(server.video("big", 1080), server.audio("backup")))
        assertEquals(setOf(1080), awaitSelectedHeights())
        assertFalse("not treated as a failure", server.paths().contains("/backup.m3u8"))

        // The exception ends with that stream: the next one is capped again.
        controller.play(channel(server.video("multi", 720, 1080), id = "multi"))
        pumpUntil("720p") { selectedHeights() == setOf(720) }
    }

    @Test
    fun touchMode_picksTheSmallestOfSeveralOversizedRungs() {
        controller.configure(PlaybackMode.TOUCH, VideoQuality.P480)
        controller.play(channel(server.video("big", 2160, 1080, 1440)))
        assertEquals(setOf(1080), awaitSelectedHeights())
    }

    @Test
    fun undeclaredResolution_stepsDownOnlyIfThereIsALowerRung() {
        controller.play(channel(server.undeclaredVideo("v", 1_000_000, 5_000_000), server.audio("backup")))
        pumpUntil("both rungs") { selectedBitrates() == setOf(1_000_000, 5_000_000) }
        reportDecodedSize(bitrate = 5_000_000, width = 1920, height = 1080)
        pumpUntil("lower rung") { selectedBitrates() == setOf(1_000_000) }
        // Even the lowest rung is 1080p: play it rather than fail.
        reportDecodedSize(bitrate = 1_000_000, width = 1920, height = 1088)
        pump(1_000)
        assertEquals(setOf(1_000_000), selectedBitrates())
        assertFalse(server.paths().contains("/backup.m3u8"))
    }

    @Test
    @Config(qualifiers = TV_SCREEN)
    fun cap_holdsWhenTheHighestQualityIsListedFirst() {
        controller.play(channel(server.video("touch", 2160, 1080, 720, 480)))
        awaitSelectedHeights()
        pump(3_000)
        controller.configure(PlaybackMode.TV, VideoQuality.AUTO)
        controller.play(channel(server.video("tv", 2160, 1080, 720), id = "tv"))
        pumpUntil("tv selected") { 1080 in selectedHeights() }
        pump(3_000)
        val videos = server.paths().filter { it.endsWith(".ts") }
        assertTrue("$videos", videos.none { "2160" in it || it.startsWith("/touch/1080") })
    }

    @Test
    @Config(qualifiers = TV_SCREEN)
    fun tvMode_playsSingleOversizedRungAsLastResort() {
        controller.configure(PlaybackMode.TV, VideoQuality.AUTO)
        controller.play(channel(server.video("uhd", 2160), server.audio("backup")))
        assertEquals(setOf(2160), awaitSelectedHeights())
        assertFalse("not treated as a failure", server.paths().contains("/backup.m3u8"))

        // The exception ends with that stream: the next one is capped again.
        controller.play(channel(server.video("multi", 1080, 2160), id = "multi"))
        pumpUntil("1080p") { selectedHeights() == setOf(1080) }
        assertFalse(server.paths().contains("/multi/2160.m3u8"))

        // With several oversized rungs it is the smallest one.
        controller.play(channel(server.video("big", 2160, 1440), id = "big"))
        pumpUntil("1440p") { selectedHeights() == setOf(1440) }
    }

    @Test
    fun updatedList_restartsFailedChannelWithItsNewAddress() {
        val old = channel(server.status("/old.m3u8", 404))
        val other = channel(server.audio("other"), id = "other")
        controller.play(old, listOf(old, other))
        awaitFailed()
        controller.updateChannels(listOf(old, other))
        assertTrue("unchanged: no useless retry", controller.state.value is PlaybackState.Failed)

        controller.updateChannels(listOf(channel(server.audio("new")), other))
        awaitPlaying()
        assertTrue(server.paths().contains("/new.m3u8"))
    }

    @Test
    fun updatedList_leavesPlaybackAloneUntilTheNextStart() {
        val a = channel(server.audio("a1"), id = "a")
        val b = channel(server.audio("b1"), id = "b")
        controller.play(a, listOf(a, b))
        awaitPlaying()
        states.clear()
        controller.updateChannels(listOf(channel(server.audio("a2"), id = "a"), channel(server.audio("b2"), id = "b")))
        pump(2_000)
        assertTrue("undisturbed", states.isEmpty())

        controller.next()
        awaitPlaying()
        assertTrue(server.paths().contains("/b2.m3u8"))
        assertFalse(server.paths().contains("/b1.m3u8"))
        controller.previous()
        awaitPlaying()
        assertTrue(server.paths().contains("/a2.m3u8"))
    }

    @Test
    fun manualQuality_pinsThatRungAndSwitchesInPlace() {
        controller.play(channel(server.video("v", 360, 480, 720)))
        awaitSelectedHeights()
        val player = controller.player.value
        controller.configure(PlaybackMode.TOUCH, VideoQuality.P480)
        pumpUntil("480p") { selectedHeights() == setOf(480) }
        assertSame(player, controller.player.value)
    }

    @Test
    @Config(qualifiers = "w320dp-h470dp-mdpi")
    fun smallScreen_limitsAutomaticButNotManualQuality() {
        controller.play(channel(server.video("v", 360, 720)))
        assertEquals(setOf(360), awaitSelectedHeights())
        controller.configure(PlaybackMode.TOUCH, VideoQuality.P720)
        pumpUntil("720p") { selectedHeights() == setOf(720) }
    }

    @Test
    fun manualQuality_missingFromStream_usesTheClosestOne() {
        controller.configure(PlaybackMode.TOUCH, VideoQuality.P360)
        controller.play(channel(server.video("high", 576, 720, 1080)))
        assertEquals("Lowest rung above the choice", setOf(576), awaitSelectedHeights())

        controller.configure(PlaybackMode.TOUCH, VideoQuality.P720)
        controller.play(channel(server.video("low", 360, 480), id = "low"))
        pumpUntil("480p") { selectedHeights() == setOf(480) }
    }

    @Test
    fun configure_rejectsQualityOutsideTheMode() {
        assertThrows(IllegalArgumentException::class.java) {
            controller.configure(PlaybackMode.TOUCH, VideoQuality.P1080)
        }
    }

    @Test
    @Config(qualifiers = TV_SCREEN)
    fun modeSwitch_rebuildsThePlayerAndResumesTheChannel() {
        val channel = channel(server.video("v", 720, 1080))
        controller.play(channel)
        assertEquals(setOf(720), awaitSelectedHeights())
        val touchPlayer = controller.player.value

        controller.configure(PlaybackMode.TV, VideoQuality.AUTO)
        assertNotSame(touchPlayer, controller.player.value)
        assertEquals(channel, controller.state.value.channel)
        assertEquals(setOf(720, 1080), awaitSelectedHeights())

        controller.configure(PlaybackMode.TOUCH, VideoQuality.AUTO)
        assertEquals(setOf(720), awaitSelectedHeights())
    }

    // ------------------------------------------------- Network & lifecycle

    @Test
    fun offline_isReportedAtOnceAndRecoversByItself() {
        connectivity.value = Connectivity.OFFLINE
        controller.play(channel(server.audio("ok")))
        assertEquals(FailureReason.OFFLINE, (controller.state.value as PlaybackState.Failed).reason)
        assertTrue(server.requests.isEmpty())

        connectivity.value = Connectivity.ONLINE
        awaitPlaying()
    }

    @Test
    fun networkLossDuringPlayback_isOfflineNotAChannelFault() {
        controller.play(channel(server.audio("bad", brokenFrom = 3), server.audio("ok")))
        awaitPlaying()
        connectivity.value = Connectivity.OFFLINE
        assertEquals(FailureReason.OFFLINE, awaitFailed().reason)
        assertFalse(server.paths().contains("/ok.m3u8"))
    }

    @Test
    fun wifiWithoutInternet_isReportedAsOffline() {
        connectivity.value = Connectivity.UNVERIFIED
        controller.play(channel(server.status("/a.m3u8", 404)))
        assertEquals(FailureReason.OFFLINE, awaitFailed().reason)
    }

    @Test
    fun background_stopsTrafficAndForegroundResumes() {
        controller.play(channel(server.audio("ok")))
        awaitPlaying()
        controller.onBackground()
        pump(500)
        val before = server.requests.size
        pump(60_000, stepMs = 500)
        assertEquals(before, server.requests.size)

        controller.onForeground()
        awaitPlaying()
        assertEquals(2, server.paths().count { it == "/ok.m3u8" })
    }

    @Test
    fun losingAudioToAnotherApp_pausesAndResumesOnRequest() {
        controller.play(channel(server.audio("ok")))
        awaitPlaying()
        val audio = RuntimeEnvironment.getApplication().getSystemService(AudioManager::class.java)
        shadowOf(audio).lastAudioFocusRequest.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        pumpUntil("paused") { controller.state.value is PlaybackState.Paused }
        assertEquals(listOf(PlaybackAction.RESUME), controller.state.value.actions)

        controller.perform(PlaybackAction.RESUME)
        awaitPlaying()
    }

    @Test
    fun nextAndPrevious_wrapAround() {
        val channels = listOf("a", "b", "c").map { channel(server.audio(it), id = it) }
        controller.play(channels[0], channels)
        controller.previous()
        assertEquals("c", controller.state.value.channel?.id)
        controller.next()
        assertEquals("a", controller.state.value.channel?.id)
        controller.next()
        assertEquals("b", controller.state.value.channel?.id)
        awaitPlaying()
        assertEquals("b", controller.state.value.channel?.id)
    }

    @Test
    fun reselectingTheCurrentChannel_keepsPlaying() {
        val channel = channel(server.audio("ok"))
        controller.play(channel)
        awaitPlaying()
        controller.play(channel.copy())
        pump(1_000)
        assertEquals(1, server.paths().count { it == "/ok.m3u8" })
    }

    // ------------------------------------------------------------- Helpers

    private fun channel(vararg urls: String, id: String = "x") =
        Channel(id, id.uppercase(), "c", streams = urls.map { StreamSource(it) })

    private fun awaitPlaying() = pumpUntil("playing") { controller.state.value is PlaybackState.Playing }

    private fun awaitFailed(): PlaybackState.Failed {
        pumpUntil("failed") { controller.state.value is PlaybackState.Failed }
        return controller.state.value as PlaybackState.Failed
    }

    private fun selectedHeights(): Set<Int> = controller.player.value?.currentTracks?.groups.orEmpty()
        .filter { it.type == C.TRACK_TYPE_VIDEO }
        .flatMap { group ->
            (0 until group.length).filter(group::isTrackSelected).map { group.getTrackFormat(it).height }
        }
        .toSet()

    private fun selectedBitrates(): Set<Int> = controller.player.value?.currentTracks?.groups.orEmpty()
        .filter { it.type == C.TRACK_TYPE_VIDEO }
        .flatMap { group ->
            (0 until group.length).filter(group::isTrackSelected).map { group.getTrackFormat(it).bitrate }
        }
        .toSet()

    /** Plays the part of the video decoder, which does not run under Robolectric. */
    private fun reportDecodedSize(bitrate: Int, width: Int, height: Int) {
        val events = renderers.videoEvents!!
        events.onVideoEnabled(DecoderCounters())
        events.onVideoInputFormatChanged(Format.Builder().setAverageBitrate(bitrate).build(), null)
        events.onVideoSizeChanged(VideoSize(width, height))
    }

    private fun awaitSelectedHeights(): Set<Int> {
        pumpUntil("video selected") { selectedHeights().isNotEmpty() }
        return selectedHeights()
    }

    private fun elapsedSince(start: Long) = SystemClock.elapsedRealtime() - start

    private fun pump(virtualMs: Long, stepMs: Long = 20) {
        val end = SystemClock.elapsedRealtime() + virtualMs
        while (SystemClock.elapsedRealtime() < end) step(stepMs)
    }

    private fun pumpUntil(what: String, condition: () -> Boolean) {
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

    private companion object {
        const val TV_SCREEN = "w1920dp-h1080dp-land-television-mdpi"
    }
}
