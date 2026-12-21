package com.orderafk.sadetv.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.MainThread
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.orderafk.sadetv.data.channels.Channel
import com.orderafk.sadetv.data.settings.VideoQuality
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/**
 * Owns the app's only ExoPlayer and hides every source failure it can: a
 * broken or stalled stream is replaced by the channel's next one, and only a
 * channel without any working stream (or a missing network) becomes an error.
 *
 * Process-wide and main-thread only. It outlives activities, so playback
 * continues across configuration changes.
 */
@MainThread
@OptIn(UnstableApi::class)
class SadePlayerController internal constructor(
    context: Context,
    httpClient: OkHttpClient,
    private val connectivity: StateFlow<Connectivity>,
    scope: CoroutineScope,
    private val renderersFactory: RenderersFactory,
) {
    constructor(
        context: Context,
        httpClient: OkHttpClient,
        connectivity: StateFlow<Connectivity>,
        scope: CoroutineScope,
    ) : this(
        context,
        httpClient,
        connectivity,
        scope,
        // Cheap TV boxes list decoders that fail to start; try the next one then.
        DefaultRenderersFactory(context.applicationContext).setEnableDecoderFallback(true),
    )

    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val sources = StreamSources(
        httpClient.newBuilder().readTimeout(STALL_TIMEOUT_MS, TimeUnit.MILLISECONDS).build(),
    )

    private val _state = MutableStateFlow<PlaybackState>(PlaybackState.Idle)
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    /** Attach through [PlayerHost]. The instance changes only when the mode changes. */
    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val player: StateFlow<Player?> = _player.asStateFlow()

    var mode = PlaybackMode.TOUCH
        private set
    var quality = VideoQuality.AUTO
        private set

    private var trackSelector: DefaultTrackSelector? = null
    private var playlist: List<Channel> = emptyList()
    private var channel: Channel? = null

    /** Newer version of [channel] from a refreshed list, used from its next start on. */
    private var latestChannel: Channel? = null
    private var fallback: StreamFallback? = null
    private var foreground = true

    /** The track set for which the quality was relaxed; see [checkTracks]. */
    private var relaxedTracks: Tracks? = null

    private val stallTimeout = Runnable { onStreamFailed() }
    private var stallTimerRunning = false
    private val markStable = Runnable { fallback?.onStable() }
    private var stableTimerRunning = false

    init {
        scope.launch {
            connectivity.collect { status ->
                val current = _state.value
                if (status != Connectivity.OFFLINE && foreground &&
                    current is PlaybackState.Failed && current.reason == FailureReason.OFFLINE
                ) {
                    retry() // The connection is back: recover without a button press.
                }
            }
        }
    }

    // ------------------------------------------------------------ Commands

    /**
     * Sets the UI mode and quality. A quality change applies in place. A mode
     * change also needs a new buffer budget, which ExoPlayer fixes at
     * creation, so the player is rebuilt and the current channel resumes.
     */
    fun configure(newMode: PlaybackMode, newQuality: VideoQuality) {
        require(newQuality in newMode.qualityOptions) { "$newQuality is not offered in $newMode" }
        if (newMode == mode && newQuality == quality) return
        val modeChanged = newMode != mode
        mode = newMode
        quality = newQuality

        if (_player.value == null) return
        if (!modeChanged) {
            relaxedTracks = null
            trackSelector?.applyQuality(mode, quality)
            return
        }
        val resume = isActive()
        releasePlayer()
        if (resume) startChannel()
    }

    /**
     * Plays [newChannel]. [channels] is the list that [next] and [previous]
     * step through. Selecting the channel that is already on air does nothing.
     */
    fun play(newChannel: Channel, channels: List<Channel> = playlist) {
        playlist = channels
        if (newChannel.id == channel?.id && isActive()) return
        channel = newChannel
        startChannel()
    }

    /**
     * Applies a refreshed channel list. What is on air goes on undisturbed and
     * uses its new addresses the next time it starts. A channel that had failed
     * starts by itself if its addresses changed.
     */
    fun updateChannels(channels: List<Channel>) {
        val byId = channels.associateBy { it.id }
        playlist = playlist.map { byId[it.id] ?: it }
        val current = channel ?: return
        val updated = byId[current.id] ?: return
        latestChannel = updated
        val failed = (_state.value as? PlaybackState.Failed)?.reason == FailureReason.ALL_STREAMS_FAILED
        if (failed && foreground && updated.streams != current.streams) startChannel()
    }

    fun next() = step(1)

    fun previous() = step(-1)

    /** Starts over with the channel's first stream. */
    fun retry() {
        if (channel != null) startChannel()
    }

    /** Continues after [PlaybackState.Paused], jumping back to live. */
    fun resume() = retry()

    fun perform(action: PlaybackAction) = when (action) {
        PlaybackAction.RETRY -> retry()
        PlaybackAction.NEXT_CHANNEL -> next()
        PlaybackAction.RESUME -> resume()
    }

    /** Ends playback and frees decoders and buffers. */
    fun stop() {
        channel = null
        fallback = null
        halt()
        _state.value = PlaybackState.Idle
    }

    /** The app is no longer visible: free decoders, buffers and bandwidth. */
    fun onBackground() {
        if (!foreground) return
        foreground = false
        halt()
    }

    /** The app is visible again: go back to live. */
    fun onForeground() {
        if (foreground) return
        foreground = true
        retry()
    }

    fun release() {
        stop()
        releasePlayer()
    }

    // ------------------------------------------------------------ Playback

    private fun isActive() = when (_state.value) {
        is PlaybackState.Idle, is PlaybackState.Failed, is PlaybackState.Paused -> false
        else -> true
    }

    private fun step(offset: Int) {
        if (playlist.isEmpty()) return
        val current = playlist.indexOfFirst { it.id == channel?.id }
        val target = if (current < 0) 0 else Math.floorMod(current + offset, playlist.size)
        play(playlist[target])
    }

    private fun startChannel() {
        val current = latestChannel?.takeIf { it.id == channel?.id } ?: channel ?: return
        channel = current
        latestChannel = null
        val streams = current.playableStreams
        fallback = null
        when {
            streams.isEmpty() -> fail(FailureReason.ALL_STREAMS_FAILED)
            connectivity.value == Connectivity.OFFLINE -> fail(FailureReason.OFFLINE)
            else -> {
                fallback = StreamFallback(streams.size)
                _state.value = PlaybackState.Connecting(current)
                loadCurrentStream()
            }
        }
    }

    private fun loadCurrentStream() {
        val stream = channel?.playableStreams?.getOrNull(fallback?.index ?: return) ?: return
        cancelTimers()
        if (!foreground) return // onForeground() starts the channel again.
        val player = _player.value ?: createPlayer()
        relaxedTracks = null
        trackSelector?.applyQuality(mode, quality)
        startStallTimer()
        player.playWhenReady = true
        player.setMediaSource(sources.create(stream), /* resetPosition = */ true)
        player.prepare()
    }

    /** The current stream is unusable: silently try another, or give up. */
    private fun onStreamFailed(error: PlaybackException? = null) {
        val current = channel ?: return
        val fallback = fallback ?: return
        if (connectivity.value == Connectivity.OFFLINE) return fail(FailureReason.OFFLINE)

        // Falling out of the live window is not the stream's fault: rejoin it.
        val rejoin = error?.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW &&
            fallback.retryCurrent()
        if (rejoin || fallback.advance()) {
            _state.value = PlaybackState.Retrying(current)
            loadCurrentStream()
        } else {
            // Every source failing on an unconfirmed connection means the line is down.
            val online = connectivity.value == Connectivity.ONLINE
            fail(if (online) FailureReason.ALL_STREAMS_FAILED else FailureReason.OFFLINE)
        }
    }

    private fun fail(reason: FailureReason) {
        fallback = null
        halt()
        val current = channel ?: return
        val actions = buildList {
            add(PlaybackAction.RETRY)
            // Without a connection the next channel would not work either.
            if (reason != FailureReason.OFFLINE && playlist.any { it.id != current.id }) {
                add(PlaybackAction.NEXT_CHANNEL)
            }
        }
        _state.value = PlaybackState.Failed(current, reason, actions)
    }

    private fun halt() {
        cancelTimers()
        _player.value?.run {
            stop()
            clearMediaItems()
        }
    }

    /**
     * One callback per batch of events. It reads the player's current state
     * instead of event payloads, so leftovers of a replaced stream are ignored.
     */
    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            val current = channel ?: return
            if (fallback == null || !foreground || player !== _player.value) return
            val error = player.playerError
            // Checked on the event only: right after a switch the property still holds
            // the previous stream's size.
            if (events.contains(Player.EVENT_VIDEO_SIZE_CHANGED)) checkVideoSize()
            when {
                error != null -> onStreamFailed(error)
                // A live channel never ends by itself.
                player.playbackState == Player.STATE_ENDED -> onStreamFailed()
                !checkTracks(player.currentTracks) -> onStreamFailed()
                !player.playWhenReady -> {
                    // Only a permanent audio focus loss clears this flag.
                    fallback = null
                    halt()
                    _state.value = PlaybackState.Paused(current)
                }
                player.playbackState == Player.STATE_READY -> onReady(current)
                player.playbackState == Player.STATE_BUFFERING -> onBuffering(current)
            }
        }
    }

    private fun onReady(current: Channel) {
        cancelStallTimer()
        if (!stableTimerRunning) {
            stableTimerRunning = true
            handler.postDelayed(markStable, STABLE_AFTER_MS)
        }
        _state.value = PlaybackState.Playing(current)
    }

    private fun onBuffering(current: Channel) {
        handler.removeCallbacks(markStable)
        stableTimerRunning = false
        startStallTimer()
        if (_state.value is PlaybackState.Playing) _state.value = PlaybackState.Rebuffering(current)
    }

    /**
     * Returns false if the stream has video but none that may be played;
     * sound without picture would look broken. Streams that merely miss the
     * chosen quality play their smallest track within the cap. As a last resort,
     * a stream with nothing within the cap plays its smallest track above it.
     */
    private fun checkTracks(tracks: Tracks): Boolean {
        val video = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
        if (video.isEmpty() || video.any { it.isSelected }) return true
        if (relaxedTracks === tracks) return true // New selection is still on its way.
        if (relaxedTracks != null) return false

        val playable = video.supportedFormats()
        val withinCap = playable.filter { mode.allows(it.width, it.height) }
        val smallest = withinCap.ifEmpty { playable }.minByOrNull { it.height } ?: return false
        relaxedTracks = tracks
        trackSelector?.allowUpTo(maxOf(smallest.width, mode.maxWidth), smallest.height)
        return true
    }

    /**
     * Handles the decoded size of streams that declare no resolution: a
     * multi-quality stream steps down by bitrate until it fits the cap. Its
     * lowest quality plays whatever its size, as in [checkTracks].
     */
    private fun checkVideoSize() {
        val player = _player.value ?: return
        if (mode.allows(player.videoSize.width, player.videoSize.height)) return
        val current = player.videoFormat?.bitrate ?: Format.NO_VALUE
        player.currentTracks.groups
            .filter { it.type == C.TRACK_TYPE_VIDEO }
            .supportedFormats()
            .filter { it.height == Format.NO_VALUE && it.bitrate in 1 until current }
            .maxOfOrNull { it.bitrate }
            ?.let { trackSelector?.capBitrate(it) }
    }

    private fun List<Tracks.Group>.supportedFormats(): List<Format> = flatMap { group ->
        (0 until group.length)
            .filter { group.isTrackSupported(it, /* allowExceedsCapabilities = */ true) }
            .map(group::getTrackFormat)
    }

    // -------------------------------------------------------------- Timers

    /** Runs from connecting or stalling until playback is ready; not restarted meanwhile. */
    private fun startStallTimer() {
        if (stallTimerRunning) return
        stallTimerRunning = true
        handler.postDelayed(stallTimeout, STALL_TIMEOUT_MS)
    }

    private fun cancelStallTimer() {
        handler.removeCallbacks(stallTimeout)
        stallTimerRunning = false
    }

    private fun cancelTimers() {
        cancelStallTimer()
        handler.removeCallbacks(markStable)
        stableTimerRunning = false
    }

    // -------------------------------------------------------------- Player

    private fun createPlayer(): ExoPlayer {
        val selector = DefaultTrackSelector(appContext).apply { applyQuality(mode, quality) }
        val audio = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        return ExoPlayer.Builder(appContext, renderersFactory)
            .setTrackSelector(selector)
            .setLoadControl(mode.createLoadControl())
            .setAudioAttributes(audio, /* handleAudioFocus = */ true)
            .build()
            .also {
                it.addListener(listener)
                trackSelector = selector
                _player.value = it
            }
    }

    private fun releasePlayer() {
        cancelTimers()
        val old = _player.value ?: return
        _player.value = null
        trackSelector = null
        old.removeListener(listener)
        old.release()
    }

    internal companion object {
        /** Longest wait for a stream to connect or recover (SPEC §6). */
        const val STALL_TIMEOUT_MS = 8_000L

        /** Uninterrupted playback after which a stream counts as working. */
        const val STABLE_AFTER_MS = 10_000L
    }
}
