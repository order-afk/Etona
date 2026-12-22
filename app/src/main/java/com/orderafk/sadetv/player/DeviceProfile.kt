package com.orderafk.sadetv.player

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display
import androidx.annotation.OptIn
import androidx.annotation.WorkerThread
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil

/** The hardware facts that decide which video quality makes sense. */
data class DeviceProfile(
    /** The panel in pixels, whatever way it is held. */
    val longSide: Int,
    val shortSide: Int,
    val isTablet: Boolean,
    val memoryBytes: Long,
    /** The manufacturer declared the device short of memory. */
    val isLowMemory: Boolean,
    /**
     * The tallest of [TOUCH_CEILINGS] that a hardware H.264 decoder manages at
     * 50 frames per second, as in Turkish broadcasts; 0 if there is none.
     */
    val decoderHeight: Int,
) {
    companion object {
        private const val TABLET_WIDTH_DP = 600
        private const val BROADCAST_FRAME_RATE = 50.0

        /** The first decoder query of a process can take a tenth of a second. The player reuses its result. */
        @WorkerThread
        @OptIn(UnstableApi::class)
        fun detect(context: Context): DeviceProfile {
            val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
            val panel = Util.getCurrentDisplayModeSize(context, display)
            val activityManager = context.getSystemService(ActivityManager::class.java)
            return DeviceProfile(
                longSide = maxOf(panel.x, panel.y),
                shortSide = minOf(panel.x, panel.y),
                isTablet = context.resources.configuration.smallestScreenWidthDp >= TABLET_WIDTH_DP,
                memoryBytes = ActivityManager.MemoryInfo().also(activityManager::getMemoryInfo).totalMem,
                isLowMemory = activityManager.isLowRamDevice,
                decoderHeight = decoderHeight(),
            )
        }

        @OptIn(UnstableApi::class)
        private fun decoderHeight(): Int {
            val decoders = try {
                MediaCodecUtil.getDecoderInfos(MimeTypes.VIDEO_H264, /* secure = */ false, /* tunneling = */ false)
            } catch (_: MediaCodecUtil.DecoderQueryException) {
                return 0
            }
            return TOUCH_CEILINGS.lastOrNull { height ->
                decoders.any {
                    it.hardwareAccelerated &&
                        it.isVideoSizeAndRateSupportedV21(height * 16 / 9, height, BROADCAST_FRAME_RATE)
                }
            } ?: 0
        }
    }
}
