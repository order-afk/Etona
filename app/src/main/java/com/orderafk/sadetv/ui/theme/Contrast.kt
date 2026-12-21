package com.orderafk.sadetv.ui.theme

import kotlin.math.pow

/** WCAG 2.x contrast helpers operating on opaque ARGB values. */
object Contrast {
    const val WCAG_AAA_TEXT = 7.0
    const val WCAG_AA_TEXT = 4.5

    /** Relative luminance as defined by WCAG 2.x (sRGB). */
    fun relativeLuminance(argb: Long): Double {
        fun channel(shift: Int): Double {
            val c = ((argb shr shift) and 0xFF).toDouble() / 255.0
            return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }

    /** Contrast ratio in the range [1, 21]. Order of arguments does not matter. */
    fun ratio(a: Long, b: Long): Double {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        val lighter = maxOf(la, lb)
        val darker = minOf(la, lb)
        return (lighter + 0.05) / (darker + 0.05)
    }
}
