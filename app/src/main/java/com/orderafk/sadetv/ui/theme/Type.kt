package com.orderafk.sadetv.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Typography as TvTypography

/**
 * Large, heavy typography for elderly readers. Uses the platform sans-serif
 * (no bundled fonts -> smaller APK, no font loading on 2 GB devices).
 * Sizes are in sp so the user's system font scale is still honored.
 */
private val Family = FontFamily.SansSerif

private fun style(size: Int, line: Int, weight: FontWeight) = TextStyle(
    fontFamily = Family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = 0.sp,
)

private val DisplayLarge = style(48, 56, FontWeight.Bold)
private val DisplayMedium = style(40, 48, FontWeight.Bold)
private val DisplaySmall = style(34, 42, FontWeight.Bold)
private val HeadlineLarge = style(32, 40, FontWeight.Bold)
private val HeadlineMedium = style(28, 36, FontWeight.Bold)
private val HeadlineSmall = style(24, 32, FontWeight.Bold)
private val TitleLarge = style(22, 28, FontWeight.Bold)
private val TitleMedium = style(20, 26, FontWeight.Bold)
private val TitleSmall = style(18, 24, FontWeight.Bold)
private val BodyLarge = style(20, 28, FontWeight.Normal)
private val BodyMedium = style(18, 26, FontWeight.Normal)
private val BodySmall = style(16, 22, FontWeight.Normal)
private val LabelLarge = style(18, 24, FontWeight.Bold)
private val LabelMedium = style(16, 22, FontWeight.Bold)
private val LabelSmall = style(14, 20, FontWeight.Bold)

val SadeTvTypography = Typography(
    displayLarge = DisplayLarge,
    displayMedium = DisplayMedium,
    displaySmall = DisplaySmall,
    headlineLarge = HeadlineLarge,
    headlineMedium = HeadlineMedium,
    headlineSmall = HeadlineSmall,
    titleLarge = TitleLarge,
    titleMedium = TitleMedium,
    titleSmall = TitleSmall,
    bodyLarge = BodyLarge,
    bodyMedium = BodyMedium,
    bodySmall = BodySmall,
    labelLarge = LabelLarge,
    labelMedium = LabelMedium,
    labelSmall = LabelSmall,
)

val SadeTvTvTypography = TvTypography(
    displayLarge = DisplayLarge,
    displayMedium = DisplayMedium,
    displaySmall = DisplaySmall,
    headlineLarge = HeadlineLarge,
    headlineMedium = HeadlineMedium,
    headlineSmall = HeadlineSmall,
    titleLarge = TitleLarge,
    titleMedium = TitleMedium,
    titleSmall = TitleSmall,
    bodyLarge = BodyLarge,
    bodyMedium = BodyMedium,
    bodySmall = BodySmall,
    labelLarge = LabelLarge,
    labelMedium = LabelMedium,
    labelSmall = LabelSmall,
)
