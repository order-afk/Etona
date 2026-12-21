package com.orderafk.sadetv.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaletteContrastTest {

    @Test
    fun contrastMath_matchesWcagReferenceValues() {
        assertEquals(21.0, Contrast.ratio(0xFF000000, 0xFFFFFFFF), 0.01)
        assertEquals(1.0, Contrast.ratio(0xFF777777, 0xFF777777), 0.0001)
        // #767676 on white is the well-known 4.54:1 AA threshold grey.
        assertEquals(4.54, Contrast.ratio(0xFF767676, 0xFFFFFFFF), 0.01)
    }

    @Test
    fun lightPalette_textPairsMeetAaa() = assertAaa("Light", SadeTvPalette.Light)

    @Test
    fun darkPalette_textPairsMeetAaa() = assertAaa("Dark", SadeTvPalette.Dark)

    @Test
    fun focusBorder_isHighlyVisibleInBothPalettes() {
        for ((name, palette) in listOf("Light" to SadeTvPalette.Light, "Dark" to SadeTvPalette.Dark)) {
            palette.focusPairs().forEach { (pair, colors) ->
                val ratio = Contrast.ratio(colors.first, colors.second)
                assertTrue("$name $pair focus contrast $ratio < 7.0", ratio >= Contrast.WCAG_AAA_TEXT)
            }
        }
    }

    @Test
    fun paletteFor_selectsExpectedPalette() {
        assertEquals(SadeTvPalette.Dark, paletteFor(dark = true))
        assertEquals(SadeTvPalette.Light, paletteFor(dark = false))
    }

    private fun assertAaa(name: String, palette: PaletteTokens) {
        palette.textPairs().forEach { (pair, colors) ->
            val ratio = Contrast.ratio(colors.first, colors.second)
            assertTrue("$name $pair contrast %.2f < 7.0".format(ratio), ratio >= Contrast.WCAG_AAA_TEXT)
        }
    }
}
