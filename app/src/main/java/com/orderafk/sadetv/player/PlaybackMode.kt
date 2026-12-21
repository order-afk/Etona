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
    /** Whether a stream with nothing at or below the cap may still play its smallest track. */
    val playsOversizedAsLastResort: Boolean,
) {
    TOUCH(1280, 720, 24 * 1024 * 1024, VideoQuality.TOUCH_OPTIONS, playsOversizedAsLastResort = true),
    TV(1920, 1080, 40 * 1024 * 1024, VideoQuality.TV_OPTIONS, playsOversizedAsLastResort = false),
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
 * Applies the cap and the chosen quality. Tracks above the cap are not
 * selected; [SadePlayerController] relaxes this for a stream that offers
 * nothing else.
 */
@OptIn(UnstableApi::class)
internal fun DefaultTrackSelector.applyQuality(mode: PlaybackMode, quality: VideoQuality) {
    val height = quality.maxHeight
    parameters = buildUponParameters()
        .setMaxVideoSize(mode.maxWidth, minOf(height ?: mode.maxHeight, mode.maxHeight))
        .setMaxVideoBitrate(Int.MAX_VALUE)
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

/** Replaces the size limits for the current stream with exactly [width] x [height]. */
@OptIn(UnstableApi::class)
internal fun DefaultTrackSelector.allowUpTo(width: Int, height: Int) {
    parameters = buildUponParameters()
        .setMaxVideoSize(width, height)
        .setMinVideoSize(0, 0)
        .build()
}

/** Limits the current stream by bitrate, for playlists that declare no resolutions. */
@OptIn(UnstableApi::class)
internal fun DefaultTrackSelector.capBitrate(bitrate: Int) {
    parameters = buildUponParameters().setMaxVideoBitrate(bitrate).build()
}
