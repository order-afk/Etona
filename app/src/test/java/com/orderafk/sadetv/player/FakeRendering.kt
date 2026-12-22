package com.orderafk.sadetv.player

import android.content.Context
import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaFormat
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.metadata.MetadataOutput
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.media3.test.utils.FakeRenderer
import org.junit.rules.ExternalResource
import org.robolectric.shadows.MediaCodecInfoBuilder
import org.robolectric.shadows.ShadowMediaCodecList

/**
 * The app's real renderers, except that audio is consumed in step with the
 * clock instead of being decoded. Robolectric has no decoder that produces
 * sound, and without one the playback position would never move.
 */
@OptIn(UnstableApi::class)
internal class TestRenderers(private val context: Context) : RenderersFactory {
    /** Lets a test report what a real video decoder would. */
    var videoEvents: VideoRendererEventListener? = null
        private set

    override fun createRenderers(
        handler: Handler,
        video: VideoRendererEventListener,
        audio: AudioRendererEventListener,
        text: TextOutput,
        metadata: MetadataOutput,
    ): Array<Renderer> {
        videoEvents = video
        return DefaultRenderersFactory(context).createRenderers(handler, video, audio, text, metadata)
            .filter { it.trackType != C.TRACK_TYPE_AUDIO && it.trackType != C.TRACK_TYPE_VIDEO }
            .plus(FakeRenderer(C.TRACK_TYPE_AUDIO))
            .plus(VideoRenderer(handler, video))
            .toTypedArray()
    }

    /** Above this height the video renderer fails like an overtaxed decoder. */
    @Volatile var decoderFailsAbove = Int.MAX_VALUE

    private inner class VideoRenderer(handler: Handler, events: VideoRendererEventListener) :
        MediaCodecVideoRenderer(Builder(context).setEventHandler(handler).setEventListener(events)) {
        override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
            streamFormats.firstOrNull { it.height > decoderFailsAbove }?.let { format ->
                val code = PlaybackException.ERROR_CODE_DECODING_FAILED
                throw createRendererException(IllegalStateException("overtaxed"), format, code)
            }
            super.render(positionUs, elapsedRealtimeUs)
        }
    }
}

/**
 * Lists an H.264 decoder that, like the real devices, is able to play 4K.
 * Only the app's own cap can therefore keep oversized video out.
 */
@OptIn(UnstableApi::class)
class VideoDecoderRule(private val install: Boolean = true) : ExternalResource() {
    override fun before() {
        if (install) add("c2.test.avc", maxSize = 4096)
    }

    fun add(name: String, maxSize: Int, blocksPerSecond: Int = 2_000_000, hardware: Boolean = true) {
        val format = MediaFormat().apply {
            setString(MediaFormat.KEY_MIME, MimeTypes.VIDEO_H264)
            setString("size-range", "16x16-${maxSize}x$maxSize")
            setString("block-size", "16x16")
            setString("blocks-per-second-range", "1-$blocksPerSecond")
            setString("bitrate-range", "1-100000000")
        }
        val high52 = CodecProfileLevel().apply {
            profile = CodecProfileLevel.AVCProfileHigh
            level = CodecProfileLevel.AVCLevel52
        }
        val capabilities = MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder()
            .setMediaFormat(format)
            .setProfileLevels(arrayOf(high52))
            .setColorFormats(intArrayOf(CodecCapabilities.COLOR_FormatYUV420Flexible))
            .build()
        ShadowMediaCodecList.addCodec(
            MediaCodecInfoBuilder.newBuilder()
                .setName(name)
                .setIsHardwareAccelerated(hardware)
                .setIsSoftwareOnly(!hardware)
                .setCapabilities(capabilities)
                .build(),
        )
        MediaCodecUtil.clearDecoderInfoCache()
    }

    override fun after() {
        ShadowMediaCodecList.reset()
        MediaCodecUtil.clearDecoderInfoCache()
    }
}
