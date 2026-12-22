package com.orderafk.sadetv.player

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.orderafk.sadetv.data.settings.UserPreferences
import com.orderafk.sadetv.data.settings.VideoQuality

/** The two UIs, with their playback buffers for 2 GB RAM devices (SPEC §3.1). */
enum class PlaybackMode(val targetBufferBytes: Int) {
    TOUCH(24 * 1024 * 1024),
    TV(40 * 1024 * 1024),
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
 * Limits video to [maxHeight] within a 16:9 frame of [capHeight]. Taller tracks
 * are not selected; [SadePlayerController] relaxes this for a stream that
 * offers nothing else. [pinned] asks for exactly this height, as a manual
 * choice does; it is a preference, so lower tracks still play.
 */
@OptIn(UnstableApi::class)
internal fun DefaultTrackSelector.limitVideo(maxHeight: Int, capHeight: Int, pinned: Boolean) {
    parameters = buildUponParameters()
        .setMaxVideoSize(widthFor(capHeight), maxHeight)
        .setMaxVideoBitrate(Int.MAX_VALUE)
        .setMinVideoSize(0, if (pinned) maxHeight else 0)
        .setExceedVideoConstraintsIfNecessary(false)
        .apply {
            // Automatic never fetches more pixels than the screen has; a manual choice is final.
            if (pinned) {
                clearViewportSizeConstraints()
            } else {
                setViewportSizeToPhysicalDisplaySize(/* viewportOrientationMayChange = */ true)
            }
        }
        .build()
}

/** Width of a 16:9 frame. */
internal fun widthFor(height: Int): Int = height * 16 / 9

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
