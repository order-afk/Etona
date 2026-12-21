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

    fun create(stream: StreamSource): MediaSource {
        // A new factory per stream: headers of one stream can never reach another.
        val http = OkHttpDataSource.Factory(callFactory)
        stream.userAgent?.trim()?.takeIf { it.isNotEmpty() }?.let(http::setUserAgent)
        stream.referer?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { http.setDefaultRequestProperties(mapOf("Referer" to it)) }

        val item = MediaItem.fromUri(stream.url.trim())
        // Some hosts serve playlists as "/play?file=x.m3u8", which plain type inference misses.
        val isHls = stream.url.contains("m3u8", ignoreCase = true) ||
            Util.inferContentType(item.localConfiguration!!.uri) == C.CONTENT_TYPE_HLS
        return if (isHls) {
            HlsMediaSource.Factory(http).setLoadErrorHandlingPolicy(FailFastPolicy).createMediaSource(item)
        } else {
            ProgressiveMediaSource.Factory(http).setLoadErrorHandlingPolicy(FailFastPolicy)
                .createMediaSource(item)
        }
    }

    /** Dead links fail at once instead of being retried, so the backup starts sooner. */
    private object FailFastPolicy : DefaultLoadErrorHandlingPolicy() {
        private val GONE = setOf(403, 404, 410)

        override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorInfo): Long {
            val error = loadErrorInfo.exception
            return if (error is InvalidResponseCodeException && error.responseCode in GONE) {
                C.TIME_UNSET
            } else {
                super.getRetryDelayMsFor(loadErrorInfo)
            }
        }
    }
}
