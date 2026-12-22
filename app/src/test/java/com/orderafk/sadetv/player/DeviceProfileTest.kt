package com.orderafk.sadetv.player

import android.app.ActivityManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class DeviceProfileTest {
    @get:Rule val decoders = VideoDecoderRule(install = false)

    private val app = RuntimeEnvironment.getApplication()

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun readsPanelAndMemory() {
        val activityManager = app.getSystemService(ActivityManager::class.java)
        shadowOf(activityManager).setMemoryInfo(ActivityManager.MemoryInfo().apply { totalMem = 1_900_000_000 })
        shadowOf(activityManager).setIsLowRamDevice(true)
        val profile = DeviceProfile.detect(app)
        assertEquals(1280 to 800, profile.longSide to profile.shortSide)
        assertTrue(profile.isTablet)
        assertEquals(1_900_000_000, profile.memoryBytes)
        assertTrue(profile.isLowMemory)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xxhdpi")
    fun phone_isMeasuredInPixels() {
        val profile = DeviceProfile.detect(app)
        assertEquals(2400 to 1080, profile.longSide to profile.shortSide)
        assertFalse(profile.isTablet)
    }

    // One decoder query per test: the platform's codec list is fixed after the first.

    private fun decoderHeight() = DeviceProfile.detect(app).decoderHeight

    @Test
    fun decoderHeight_isZeroWithoutHardware() {
        decoders.add("c2.soft.avc", maxSize = 4096, hardware = false)
        assertEquals(0, decoderHeight())
    }

    @Test
    fun decoderHeight_countsOnlyWhatRunsAtBroadcastFrameRate() {
        decoders.add("c2.weak.avc", maxSize = 1920, blocksPerSecond = 120 * 68 * 30) // 1080p30
        assertEquals(720, decoderHeight())
    }

    @Test
    fun decoderHeight_fullHd() {
        decoders.add("c2.soft.avc", maxSize = 4096, hardware = false)
        decoders.add("c2.good.avc", maxSize = 1920, blocksPerSecond = 120 * 68 * 60) // 1080p60
        assertEquals(1080, decoderHeight())
    }

    @Test
    fun decoderHeight_endsAtTheHighestQualityOnOffer() {
        decoders.add("c2.best.avc", maxSize = 4096)
        assertEquals(1440, decoderHeight())
    }
}
