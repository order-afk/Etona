package com.orderafk.sadetv.ui.touch

import com.orderafk.sadetv.ui.monogram
import org.junit.Assert.assertEquals
import org.junit.Test

class TouchLayoutTest {
    @Test
    fun gridColumns_followDeviceAndOrientation() {
        assertEquals("phone portrait", 2, gridColumns(393, isLandscape = false))
        assertEquals("phone landscape", 2, gridColumns(393, isLandscape = true))
        assertEquals("T8 portrait", 3, gridColumns(800, isLandscape = false))
        assertEquals("T8 landscape", 4, gridColumns(800, isLandscape = true))
        assertEquals("T8 at 213dpi", 4, gridColumns(601, isLandscape = true))
        assertEquals("T8 with large display size", 3, gridColumns(533, isLandscape = false))
    }

    @Test
    fun monogram_isShortAndTurkish() {
        val expected = mapOf(
            "TRT 1" to "TRT1", "TV8" to "TV8", "atv" to "ATV", "NTV" to "NTV",
            "Kanal D" to "KD", "Kanal 7" to "K7", "Habertürk" to "HA", "TRT Spor 2" to "TS2",
            "iz tv" to "İZ", "Show TV" to "SHOW", "Star TV" to "STAR", "ışık" to "IŞIK", "istanbul" to "İS", "A Haber" to "AH",
            "Kanal 360" to "K360", "" to "TV", "  " to "TV",
        )
        for ((name, short) in expected) assertEquals(name, short, monogram(name))
    }
}
