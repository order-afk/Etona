package com.orderafk.sadetv.player

import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.orderafk.sadetv.R
import com.orderafk.sadetv.data.settings.UserPreferences
import com.orderafk.sadetv.data.settings.VideoQuality

/** Per-UI playback limits for 2 GB RAM devices (SPEC §3). */
enum class PlaybackMode(
    val maxWidth: Int,
    val maxHeight: Int,
    val targetBufferBytes: Int,
    /** The only qualities the UI may offer; nothing above the cap is listed. */
    val qualityOptions: List<VideoQuality>,
) {
    TOUCH(1280, 720, 24 * 1024 * 1024, VideoQuality.TOUCH_OPTIONS),
    TV(1920, 1080, 40 * 1024 * 1024, VideoQuality.TV_OPTIONS),
    ;

    /** Unknown dimensions (<= 0) are allowed until the real size is known. */
    fun allows(width: Int, height: Int): Boolean = width <= maxWidth && height <= maxHeight

    @StringRes
    fun labelFor(quality: VideoQuality): Int = when (quality) {
        VideoQuality.AUTO -> if (this == TV) R.string.quality_auto_tv else R.string.quality_auto_touch
        VideoQuality.P1080 -> R.string.quality_1080
        VideoQuality.P720 -> R.string.quality_720
        VideoQuality.P480 -> R.string.quality_480
        VideoQuality.P360 -> R.string.quality_360
    }
}

fun UserPreferences.qualityFor(mode: PlaybackMode): VideoQuality = when (mode) {
    PlaybackMode.TOUCH -> touchQuality
    PlaybackMode.TV -> tvQuality
}

internal const val MIN_BUFFER_MS = 10_000
internal const val MAX_BUFFER_MS = 25_000
internal const val BUFFER_FOR_PLAYBACK_MS = 2_000
internal const val BUFFER_AFTER_REBUFFER_MS = 4_000

@OptIn(UnstableApi::class)
internal fun PlaybackMode.createLoadControl(): DefaultLoadControl = DefaultLoadControl.Builder()
    .setBufferDurationsMs(
        MIN_BUFFER_MS,
        MAX_BUFFER_MS,
        BUFFER_FOR_PLAYBACK_MS,
        BUFFER_AFTER_REBUFFER_MS,
    )
    .setTargetBufferBytes(targetBufferBytes)
    // The byte budget wins over the durations: running out of RAM is worse than rebuffering.
    .setPrioritizeTimeOverSizeThresholds(false)
    .build()

/**
 * Applies the hard cap and the chosen quality. Tracks above the cap are never
 * selected, not even when the stream offers nothing else.
 */
@OptIn(UnstableApi::class)
internal fun DefaultTrackSelector.applyQuality(mode: PlaybackMode, quality: VideoQuality) {
    val height = quality.maxHeight
    parameters = buildUponParameters()
        .setMaxVideoSize(mode.maxWidth, minOf(height ?: mode.maxHeight, mode.maxHeight))
        // A manual choice pins that rung; it is a preference, so lower tracks still play.
        .setMinVideoSize(0, height ?: 0)
        .setExceedVideoConstraintsIfNecessary(false)
        .apply {
            // Automatic never fetches more pixels than the screen has; a manual choice is final.
            if (quality == VideoQuality.AUTO) {
                setViewportSizeToPhysicalDisplaySize(/* viewportOrientationMayChange = */ true)
            } else {
                clearViewportSizeConstraints()
            }
        }
        .build()
}

/**
 * Used when a stream has no track at or below the chosen quality: allows its
 * smallest track instead, which the caller has checked against the hard cap.
 */
@OptIn(UnstableApi::class)
internal fun DefaultTrackSelector.allowUpTo(mode: PlaybackMode, height: Int) {
    parameters = buildUponParameters()
        .setMaxVideoSize(mode.maxWidth, minOf(height, mode.maxHeight))
        .setMinVideoSize(0, 0)
        .build()
}
