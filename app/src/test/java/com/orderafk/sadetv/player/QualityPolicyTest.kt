package com.orderafk.sadetv.player

import com.orderafk.sadetv.data.settings.VideoQuality.AUTO
import com.orderafk.sadetv.data.settings.VideoQuality.P1080
import com.orderafk.sadetv.data.settings.VideoQuality.P1440
import com.orderafk.sadetv.data.settings.VideoQuality.P360
import com.orderafk.sadetv.data.settings.VideoQuality.P480
import com.orderafk.sadetv.data.settings.VideoQuality.P720
import org.junit.Assert.assertEquals
import org.junit.Test

/** What each class of device is offered (SPEC §3.2). */
class QualityPolicyTest {
    private val basic = listOf(AUTO, P720, P480, P360)
    private val fullHd = listOf(AUTO, P1080, P720, P480, P360)

    /** Panel size in pixels, memory as Android reports it (less than printed on the box). */
    private fun device(
        long: Int,
        short: Int,
        gigabytes: Double,
        tablet: Boolean = false,
        decoder: Int = 1440,
        lowRam: Boolean = false,
    ) = DeviceProfile(long, short, tablet, (gigabytes * (1L shl 30)).toLong(), lowRam, decoder).touchPolicy()

    private fun assertPolicy(options: List<Any>, autoMax: Int, policy: QualityPolicy) {
        assertEquals(options, policy.options)
        assertEquals(autoMax, policy.autoMaxHeight)
    }

    @Test
    fun matePadT8_isUnchanged() =
        assertPolicy(basic, 720, device(1280, 800, gigabytes = 1.8, tablet = true, decoder = 1080))

    @Test
    fun hdPhone_gainsNothingFromMorePixels() = assertPolicy(basic, 720, device(1600, 720, gigabytes = 3.7))

    @Test
    fun fullHdPhoneAndTablet_get1080p() {
        assertPolicy(fullHd, 1080, device(2400, 1080, gigabytes = 5.6))
        assertPolicy(fullHd, 1080, device(1920, 1200, gigabytes = 2.8, tablet = true))
        assertPolicy(fullHd, 1080, device(2000, 1200, gigabytes = 3.7, tablet = true))
    }

    @Test
    fun littleMemory_keepsAutomaticAt720pButLeavesTheChoice() {
        assertPolicy(fullHd, 720, device(1920, 1080, gigabytes = 1.9))
        assertPolicy(fullHd, 720, device(1920, 1080, gigabytes = 3.7, lowRam = true))
    }

    @Test
    fun above1080p_onlyOnLargeSharpScreensWithMemory() {
        val quadHd = listOf(AUTO, P1440, P1080, P720, P480, P360)
        assertPolicy(quadHd, 1440, device(2560, 1600, gigabytes = 5.6, tablet = true))
        assertPolicy(fullHd, 1080, device(2560, 1600, gigabytes = 2.8, tablet = true))
        assertPolicy(fullHd, 1080, device(3120, 1440, gigabytes = 11.0)) // A phone: nobody sees it.
        assertPolicy(quadHd, 1440, device(3840, 2400, gigabytes = 11.0, tablet = true)) // Never 4K.
    }

    @Test
    fun decoderLimitsTheOffer() {
        assertPolicy(fullHd, 1080, device(2560, 1600, gigabytes = 5.6, tablet = true, decoder = 1080))
        assertPolicy(basic, 720, device(2400, 1080, gigabytes = 5.6, decoder = 720))
        assertPolicy(basic, 720, device(2400, 1080, gigabytes = 5.6, decoder = 0)) // No hardware decoder.
    }

    @Test
    fun tv_isFixed() = assertPolicy(listOf(AUTO, P1080, P720, P480), 1080, QualityPolicy.TV)

    @Test
    fun storedChoiceThatIsNotOffered_becomesAutomatic() {
        val policy = device(1280, 800, gigabytes = 1.8)
        assertEquals(AUTO, policy.offered(P1080))
        assertEquals(P480, policy.offered(P480))
    }
}
