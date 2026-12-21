package com.orderafk.sadetv.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource.MediaPeriodId
import androidx.media3.exoplayer.upstream.Allocator
import com.orderafk.sadetv.data.net.LOGO_DISK_BYTES
import com.orderafk.sadetv.data.net.createLogoImageLoader
import com.orderafk.sadetv.data.settings.UserPreferences
import com.orderafk.sadetv.data.settings.VideoQuality
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
class PlaybackPolicyTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun qualityLabels_matchTheSpec() {
        fun labels(mode: PlaybackMode) = mode.qualityOptions.map { context.getString(mode.labelFor(it)) }
        assertEquals(
            listOf("Otomatik (Maks. 720p)", "720p", "480p", "360p"),
            labels(PlaybackMode.TOUCH),
        )
        assertEquals(
            listOf("Otomatik (Maks. 1080p)", "1080p", "720p", "480p"),
            labels(PlaybackMode.TV),
        )
    }

    @Test
    fun hardCaps() {
        assertTrue(PlaybackMode.TOUCH.allows(1280, 720))
        assertFalse(PlaybackMode.TOUCH.allows(1920, 1080))
        assertTrue(PlaybackMode.TV.allows(1920, 1080))
        assertFalse(PlaybackMode.TV.allows(3840, 2160))
        assertTrue("size not known yet", PlaybackMode.TOUCH.allows(-1, -1))
    }

    @Test
    fun qualityPreference_isReadPerMode() {
        val prefs = UserPreferences(touchQuality = VideoQuality.P360, tvQuality = VideoQuality.P1080)
        assertEquals(VideoQuality.P360, prefs.qualityFor(PlaybackMode.TOUCH))
        assertEquals(VideoQuality.P1080, prefs.qualityFor(PlaybackMode.TV))
    }

    @Test
    fun loadControl_stopsAtTheByteBudgetOfEachMode() {
        assertEquals(24 * MIB, bytesUntilLoadingStops(PlaybackMode.TOUCH))
        assertEquals(40 * MIB, bytesUntilLoadingStops(PlaybackMode.TV))
    }

    @Test
    fun loadControl_usesTheSpecifiedDurations() {
        for (mode in PlaybackMode.entries) {
            val control = mode.prepared()
            assertTrue(control.shouldContinueLoading(parameters(bufferedMs = 9_999)))
            assertTrue("keeps filling", control.shouldContinueLoading(parameters(bufferedMs = 24_999)))
            assertFalse("full", control.shouldContinueLoading(parameters(bufferedMs = 25_000)))
            assertFalse("draining", control.shouldContinueLoading(parameters(bufferedMs = 10_001)))
            assertTrue("refill", control.shouldContinueLoading(parameters(bufferedMs = 9_999)))

            assertFalse(control.shouldStartPlayback(parameters(bufferedMs = 1_999)))
            assertTrue(control.shouldStartPlayback(parameters(bufferedMs = 2_000)))
            assertFalse(control.shouldStartPlayback(parameters(bufferedMs = 3_999, rebuffering = true)))
            assertTrue(control.shouldStartPlayback(parameters(bufferedMs = 4_000, rebuffering = true)))
        }
    }

    @Test
    fun logoCaches_areCapped() {
        val loader = createLogoImageLoader(context) { OkHttpClient() }
        val heapBytes = context.getSystemService(android.app.ActivityManager::class.java)
            .memoryClass * MIB.toLong()
        assertEquals((heapBytes * 0.10).toLong(), loader.memoryCache!!.maxSize)
        assertEquals(32L * MIB, LOGO_DISK_BYTES)
        assertEquals(LOGO_DISK_BYTES, loader.diskCache!!.maxSize)
        loader.shutdown()
    }

    private fun bytesUntilLoadingStops(mode: PlaybackMode): Int {
        val control = mode.prepared()
        val allocator: Allocator = control.allocator
        // Under a second is buffered, so only the byte budget can stop loading.
        while (control.shouldContinueLoading(parameters(bufferedMs = 900))) allocator.allocate()
        return allocator.totalBytesAllocated
    }

    private fun PlaybackMode.prepared(): LoadControl =
        createLoadControl().also { it.onPrepared(PlayerId.UNSET) }

    private fun parameters(bufferedMs: Long, rebuffering: Boolean = false) = LoadControl.Parameters(
        PlayerId.UNSET,
        Timeline.EMPTY,
        MediaPeriodId(Any()),
        /* playbackPositionUs = */ 0,
        /* bufferedDurationUs = */ bufferedMs * 1_000,
        /* playbackSpeed = */ 1f,
        /* playWhenReady = */ true,
        rebuffering,
        /* targetLiveOffsetUs = */ C.TIME_UNSET,
        /* lastRebufferRealtimeMs = */ C.TIME_UNSET,
    )

    private companion object {
        const val MIB = 1024 * 1024
    }
}
