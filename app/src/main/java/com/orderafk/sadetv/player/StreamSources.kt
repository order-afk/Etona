package com.orderafk.sadetv.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo
import com.orderafk.sadetv.data.channels.StreamSource
import okhttp3.Call

/** Builds one self-contained media source per stream. */
@OptIn(UnstableApi::class)
internal class StreamSources(private val callFactory: Call.Factory) {

    /** [hasPlayed] tells whether this stream has started; it is called on loader threads. */
    fun create(stream: StreamSource, hasBackup: Boolean, hasPlayed: () -> Boolean): MediaSource {
        // A new factory per stream: headers of one stream can never reach another.
        val http = OkHttpDataSource.Factory(callFactory)
        stream.userAgent?.trim()?.takeIf { it.isNotEmpty() }?.let(http::setUserAgent)
        stream.referer?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { http.setDefaultRequestProperties(mapOf("Referer" to it)) }

        val item = MediaItem.fromUri(stream.url.trim())
        // Some hosts serve playlists as "/play?file=x.m3u8", which plain type inference misses.
        val isHls = stream.url.contains("m3u8", ignoreCase = true) ||
            Util.inferContentType(item.localConfiguration!!.uri) == C.CONTENT_TYPE_HLS
        val policy = FailFastPolicy(hasBackup, hasPlayed)
        return if (isHls) {
            HlsMediaSource.Factory(http).setLoadErrorHandlingPolicy(policy).createMediaSource(item)
        } else {
            ProgressiveMediaSource.Factory(http).setLoadErrorHandlingPolicy(policy).createMediaSource(item)
        }
    }

    /**
     * Until a stream plays, time counts: dead links fail at once, and so does
     * any playlist error if a backup is waiting. Once it plays, the buffer
     * hides short trouble, so everything is retried; the player only hears of
     * it when the buffer has run dry.
     */
    private class FailFastPolicy(
        private val hasBackup: Boolean,
        private val hasPlayed: () -> Boolean,
    ) : DefaultLoadErrorHandlingPolicy() {
        override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorInfo): Long {
            val giveUp = !hasPlayed() && (loadErrorInfo.isGone() || (hasBackup && loadErrorInfo.isPlaylist()))
            return if (giveUp) C.TIME_UNSET else super.getRetryDelayMsFor(loadErrorInfo)
        }

        private fun LoadErrorInfo.isGone() =
            (exception as? InvalidResponseCodeException)?.responseCode in setOf(403, 404, 410)

        private fun LoadErrorInfo.isPlaylist() = mediaLoadData.dataType == C.DATA_TYPE_MANIFEST
    }
}
