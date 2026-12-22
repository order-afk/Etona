package com.orderafk.sadetv.player

import androidx.compose.runtime.Immutable
import com.orderafk.sadetv.data.settings.VideoQuality

/** What one UI offers on this device (SPEC §3.2). */
@Immutable
data class QualityPolicy(
    /** The only choices the UI may show, automatic first. */
    val options: List<VideoQuality>,
    /** How far "automatic" may go by itself; a manual choice may exceed it. */
    val autoMaxHeight: Int,
) {
    /** Nothing taller is ever selected, except as a stream's only way to play. */
    val maxHeight: Int = options.maxOf { it.maxHeight ?: 0 }

    /** The stored choice, or automatic if this device does not offer it. */
    fun offered(quality: VideoQuality): VideoQuality = if (quality in options) quality else VideoQuality.AUTO

    companion object {
        /** Every supported device manages this; also what automatic falls back to under pressure. */
        const val BASIC_HEIGHT = 720

        /** Fixed: TV boxes are plugged in, and their panels are at least 1080p. */
        val TV = QualityPolicy(VideoQuality.TV_OPTIONS, autoMaxHeight = 1080)

        /** For small screens, and until the device is known. */
        val TOUCH_BASIC = touch(maxHeight = BASIC_HEIGHT, autoMaxHeight = BASIC_HEIGHT)

        fun touch(maxHeight: Int, autoMaxHeight: Int) = QualityPolicy(
            VideoQuality.entries.filter { (it.maxHeight ?: 0) <= maxHeight },
            autoMaxHeight,
        )
    }
}

/**
 * The best quality that this screen can show, the hardware can decode and the
 * memory can carry. More would cost data, battery and stability for nothing.
 */
internal fun DeviceProfile.touchPolicy(): QualityPolicy {
    // The largest 16:9 picture on the panel. Slight upscaling is invisible; a 1200-line
    // tablet does not need 1440p.
    val pictureHeight = minOf(shortSide, longSide * 9 / 16)
    val sharp = TOUCH_CEILINGS.firstOrNull { it >= pictureHeight * SHARP_ENOUGH } ?: TOUCH_CEILINGS.last()
    val sensible = if (isTablet && memoryBytes >= PLENTY_OF_MEMORY) TOUCH_CEILINGS.last() else 1080
    val max = minOf(sharp, sensible, decoderHeight).coerceAtLeast(QualityPolicy.BASIC_HEIGHT)
    val littleMemory = isLowMemory || memoryBytes < LITTLE_MEMORY
    return QualityPolicy.touch(max, autoMaxHeight = if (littleMemory) QualityPolicy.BASIC_HEIGHT else max)
}

/** Heights that broadcasters offer and that may end the list of choices. */
internal val TOUCH_CEILINGS = listOf(QualityPolicy.BASIC_HEIGHT, 1080, 1440)

private const val SHARP_ENOUGH = 0.85

// Android reports less than the box says: about 1.8 GiB of 2 GB, and 3.6 of 4 GB.
private const val LITTLE_MEMORY = 5L shl 29 // 2.5 GiB
private const val PLENTY_OF_MEMORY = 7L shl 29 // 3.5 GiB
