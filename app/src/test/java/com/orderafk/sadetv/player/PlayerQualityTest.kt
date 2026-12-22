package com.orderafk.sadetv.player

import android.app.ActivityManager
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.orderafk.sadetv.data.settings.VideoQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Which video quality is fetched, per UI and device. */
@OptIn(UnstableApi::class)
class PlayerQualityTest : PlayerTestCase() {
    private val fullHd = QualityPolicy.touch(maxHeight = 1080, autoMaxHeight = 1080)

    // -------------------------------------------------------- Capable device

    @Test
    @Config(qualifiers = FULL_HD_PHONE)
    fun fullHdDevice_plays1080pAndNothingAbove() {
        controller.configure(PlaybackMode.TOUCH, VideoQuality.AUTO, fullHd)
        controller.play(channel(server.video("v", 360, 720, 1080, 1440, 2160)))
        assertEquals(setOf(360, 720, 1080), awaitSelectedHeights())

        controller.configure(PlaybackMode.TOUCH, VideoQuality.P1080, fullHd)
        pumpUntil("1080p") { selectedHeights() == setOf(1080) }
        assertFalse(server.paths().any { "1440" in it || "2160" in it })
    }

    @Test
    @Config(qualifiers = QUAD_HD_TABLET)
    fun quadHdTablet_plays1440pAndNothingAbove() {
        controller.configure(PlaybackMode.TOUCH, VideoQuality.AUTO, QualityPolicy.touch(1440, 1440))
        controller.play(channel(server.video("v", 720, 1080, 1440, 2160)))
        assertEquals(setOf(720, 1080, 1440), awaitSelectedHeights())
    }

    @Test
    @Config(qualifiers = FULL_HD_PHONE)
    fun littleMemory_limitsAutomaticButNotAManualChoice() {
        val policy = QualityPolicy.touch(maxHeight = 1080, autoMaxHeight = 720)
        controller.configure(PlaybackMode.TOUCH, VideoQuality.AUTO, policy)
        controller.play(channel(server.video("v", 720, 1080)))
        assertEquals(setOf(720), awaitSelectedHeights())
        controller.configure(PlaybackMode.TOUCH, VideoQuality.P1080, policy)
        pumpUntil("1080p") { selectedHeights() == setOf(1080) }
    }

    @Test
    @Config(qualifiers = FULL_HD_PHONE)
    fun meteredNetwork_keepsAutomaticAt720pButNotAManualChoice() {
        metered.value = true
        controller.configure(PlaybackMode.TOUCH, VideoQuality.AUTO, fullHd)
        controller.play(channel(server.video("v", 720, 1080)))
        assertEquals(setOf(720), awaitSelectedHeights())
        controller.configure(PlaybackMode.TOUCH, VideoQuality.P1080, fullHd)
        pumpUntil("1080p by choice") { selectedHeights() == setOf(1080) }

        controller.configure(PlaybackMode.TOUCH, VideoQuality.AUTO, fullHd)
        pumpUntil("720p again") { selectedHeights() == setOf(720) }
        metered.value = false
        pumpUntil("1080p on Wi-Fi") { selectedHeights() == setOf(720, 1080) }
    }

    @Test
    @Config(qualifiers = TV_SCREEN)
    fun meteredNetwork_doesNotChangeTheTv() {
        metered.value = true
        controller.configure(PlaybackMode.TV, VideoQuality.AUTO, QualityPolicy.TV)
        controller.play(channel(server.video("v", 720, 1080)))
        assertEquals(setOf(720, 1080), awaitSelectedHeights())
    }

    @Test
    @Config(qualifiers = FULL_HD_PHONE)
    fun systemShortOfMemory_startsAutomaticAt720p() {
        val memory = shadowOf(RuntimeEnvironment.getApplication().getSystemService(ActivityManager::class.java))
        memory.setMemoryInfo(ActivityManager.MemoryInfo().apply { lowMemory = true })
        controller.configure(PlaybackMode.TOUCH, VideoQuality.AUTO, fullHd)
        controller.play(channel(server.video("v", 720, 1080)))
        assertEquals(setOf(720), awaitSelectedHeights())

        memory.setMemoryInfo(ActivityManager.MemoryInfo())
        controller.retry()
        pumpUntil("1080p with the next start") { selectedHeights() == setOf(720, 1080) }
    }

    // ------------------------------------------------------- Weak decoder

    @Test
    @Config(qualifiers = FULL_HD_PHONE)
    fun decoderFailure_continuesTheSameStreamAt720p() {
        renderers.decoderFailsAbove = 720
        controller.configure(PlaybackMode.TOUCH, VideoQuality.P1080, fullHd)
        controller.play(channel(server.video("v", 720, 1080), server.audio("backup")))
        pumpUntil("720p") { selectedHeights() == setOf(720) }
        pump(1_000)
        assertEquals(setOf(720), selectedHeights())
        assertFalse(server.paths().contains("/backup.m3u8"))
    }

    @Test
    @Config(qualifiers = TV_SCREEN)
    fun decoderFailure_isForgottenUntilItHappensAgainAndAgain() {
        controller.configure(PlaybackMode.TV, VideoQuality.P1080, QualityPolicy.TV)
        val channel = channel(server.video("v", 720, 1080))
        repeat(3) {
            renderers.decoderFailsAbove = Int.MAX_VALUE
            controller.play(channel)
            controller.retry()
            pumpUntil("1080p, start $it") { selectedHeights() == setOf(1080) }
            renderers.decoderFailsAbove = 720 // A damaged broadcast, or a decoder that cannot.
            pumpUntil("720p") { selectedHeights() == setOf(720) }
        }
        server.requests.clear()
        controller.retry()
        pumpUntil("720p from the start") { selectedHeights() == setOf(720) }
        assertFalse(server.paths().contains("/v/1080.m3u8"))
    }

    @Test
    fun decoderFailureAt720p_triesTheNextStream() {
        renderers.decoderFailsAbove = 480
        controller.play(channel(server.video("v", 720), server.audio("backup")))
        awaitPlaying()
        assertEquals("/backup.m3u8", server.paths().last { it.endsWith(".m3u8") })
    }

    // ------------------------------------------------- Limits of each policy

    @Test
    fun basicPolicy_neverRequestsAbove720p() {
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
    fun basicPolicy_playsSingleOversizedRungAsLastResort() {
        controller.play(channel(server.video("big", 1080), server.audio("backup")))
        assertEquals(setOf(1080), awaitSelectedHeights())
        assertFalse("not treated as a failure", server.paths().contains("/backup.m3u8"))

        // The exception ends with that stream: the next one is capped again.
        controller.play(channel(server.video("multi", 720, 1080), id = "multi"))
        pumpUntil("720p") { selectedHeights() == setOf(720) }
    }

    @Test
    fun basicPolicy_picksTheSmallestOfSeveralOversizedRungs() {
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
}
