package com.orderafk.sadetv.player

import android.app.ActivityManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.MainThread
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.orderafk.sadetv.data.channels.Channel
import com.orderafk.sadetv.data.channels.StreamSource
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
    httpClient: () -> OkHttpClient,
    private val connectivity: StateFlow<Connectivity>,
    private val metered: StateFlow<Boolean>,
    scope: CoroutineScope,
    private val renderersFactory: RenderersFactory,
) {
    constructor(
        context: Context,
        httpClient: () -> OkHttpClient,
        connectivity: StateFlow<Connectivity>,
        metered: StateFlow<Boolean>,
        scope: CoroutineScope,
    ) : this(
        context,
        httpClient,
        connectivity,
        metered,
        scope,
        // Cheap TV boxes list decoders that fail to start; try the next one then.
        DefaultRenderersFactory(context.applicationContext).setEnableDecoderFallback(true),
    )

    private val appContext = context.applicationContext
    private val activityManager = appContext.getSystemService(ActivityManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val sources by lazy {
        val streamClient = httpClient().newBuilder()
            // Leaves time for a second address of the host, or a retry, within the stall timeout.
            .connectTimeout(STALL_TIMEOUT_MS / 2, TimeUnit.MILLISECONDS)
            .readTimeout(STALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
        StreamSources(streamClient)
    }
    private val health = SourceHealth()

    private val _state = MutableStateFlow<PlaybackState>(PlaybackState.Idle)
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    /** Attach through [PlayerHost]. The instance changes only when the mode changes. */
    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val player: StateFlow<Player?> = _player.asStateFlow()

    private val _muted = MutableStateFlow(false)
    val muted: StateFlow<Boolean> = _muted.asStateFlow()

    var mode = PlaybackMode.TOUCH
        private set
    var quality = VideoQuality.AUTO
        private set
    private var policy = QualityPolicy.TOUCH_BASIC

    private var trackSelector: DefaultTrackSelector? = null
    private var playlist: List<Channel> = emptyList()
    private var channel: Channel? = null

    /** Newer version of [channel] from a refreshed list, used from its next start on. */
    private var latestChannel: Channel? = null

    /** Streams of [channel] in the order of this start; [fallback] points into it. */
    private var streams: List<StreamSource> = emptyList()
    private var fallback: StreamFallback? = null
    private var foreground = true
    private var lastStepAt = Long.MIN_VALUE / 2

    /** The system was short of memory when the channel started. */
    private var memoryIsLow = false

    /** Lowered when the decoder fails, for this start or, after repeated failures, for good. */
    private var decoderCeiling = Int.MAX_VALUE
    private var decoderFailures = 0

    /** The track set for which the quality was relaxed; see [checkTracks]. */
    private var relaxedTracks: Tracks? = null

    private val stallTimeout = Runnable { onStreamFailed() }
    private var stallTimerRunning = false
    private val markStable = Runnable { onStable() }
    private var stableTimerRunning = false
    private val delayedLoad = Runnable { loadCurrentStream() }

    /** Tries a failed channel again. The failure stays on screen until one attempt works. */
    private val recover = Runnable { startChannel(recovering = true) }
    private var recovering = false
    private var recoveryAttempts = 0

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
        scope.launch { metered.collect { limitVideo() } }
    }

    // ------------------------------------------------------------ Commands

    /**
     * Sets the UI mode, the quality and what the device allows. A quality change applies in place. A mode
     * change also needs a new buffer budget, which ExoPlayer fixes at
     * creation, so the player is rebuilt and the current channel resumes.
     */
    fun configure(
        newMode: PlaybackMode,
        newQuality: VideoQuality,
        newPolicy: QualityPolicy = if (newMode == PlaybackMode.TV) QualityPolicy.TV else QualityPolicy.TOUCH_BASIC,
    ) {
        require(newQuality in newPolicy.options) { "$newQuality is not offered in $newMode" }
        if (newMode == mode && newQuality == quality && newPolicy == policy) return
        val modeChanged = newMode != mode
        mode = newMode
        quality = newQuality
        policy = newPolicy

        if (_player.value == null) return
        if (!modeChanged) return limitVideo()
        val resume = fallback != null
        releasePlayer()
        if (resume) startChannel()
    }

    /**
     * Plays [newChannel]. [channels] is the list that [next] and [previous]
     * step through. Selecting the channel that is already on air does nothing.
     */
    fun play(newChannel: Channel, channels: List<Channel> = playlist) {
        playlist = channels
        if (newChannel.id == channel?.id && _state.value.isActive) return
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

    /**
     * Stops at the request of the user until [resume]. Nothing is loaded or held
     * meanwhile and no timer runs, so that a pause of any length neither costs
     * memory or traffic nor counts as a failure of the source. Does nothing
     * unless a channel is on air or on its way.
     */
    fun pause() {
        val current = channel ?: return
        if (!_state.value.isActive) return
        fallback = null // From here on, the listener ignores the player.
        cancelTimers()
        // Keeps the media item, and with it the last picture on the screen.
        _player.value?.stop()
        _state.value = PlaybackState.Paused(current, byUser = true)
    }

    /** Continues after [PlaybackState.Paused], jumping back to live. Does nothing while something is on air. */
    fun resume() {
        if (!_state.value.isActive) retry()
    }

    fun togglePause() = if (_state.value.isActive) pause() else resume()

    /** Silences the app only; the volume of the device stays as it is. Lasts as long as the process. */
    fun toggleMute() {
        _muted.value = !_muted.value
        _player.value?.volume = volume()
    }

    private fun volume() = if (_muted.value) 0f else 1f

    fun perform(action: PlaybackAction) = when (action) {
        PlaybackAction.RETRY -> retry()
        PlaybackAction.NEXT_CHANNEL -> next()
        PlaybackAction.RESUME -> resume()
    }

    /** Ends playback and frees decoders and buffers. */
    fun stop() {
        cancelRecovery()
        channel = null
        fallback = null
        halt()
        _state.value = PlaybackState.Idle
    }

    /** The app is no longer visible: free decoders, buffers and bandwidth. */
    fun onBackground() {
        if (!foreground) return
        foreground = false
        cancelRecovery()
        halt()
    }

    /** The app is visible again: go back to live, unless the user had paused. */
    fun onForeground() {
        if (foreground) return
        foreground = true
        if ((_state.value as? PlaybackState.Paused)?.byUser == true) return
        retry()
    }

    fun release() {
        stop()
        releasePlayer()
    }

    // ------------------------------------------------------------ Playback

    private fun step(offset: Int) {
        if (playlist.isEmpty()) return
        val current = playlist.indexOfFirst { it.id == channel?.id }
        val target = if (current < 0) 0 else Math.floorMod(current + offset, playlist.size)
        if (playlist[target].id == channel?.id && _state.value.isActive) return
        val now = SystemClock.elapsedRealtime()
        val zapping = now - lastStepAt < ZAP_SETTLE_MS
        lastStepAt = now
        channel = playlist[target]
        startChannel(settle = zapping)
    }

    /**
     * With [settle], loading waits until the user stops stepping: each channel
     * passed on the way would only cost traffic and slow down the last one.
     */
    private fun startChannel(settle: Boolean = false, recovering: Boolean = false) {
        this.recovering = recovering
        if (!recovering) cancelRecovery()
        val current = latestChannel?.takeIf { it.id == channel?.id } ?: channel ?: return
        channel = current
        latestChannel = null
        memoryIsLow = ActivityManager.MemoryInfo().also(activityManager::getMemoryInfo).lowMemory
        // One failure may be a damaged broadcast; several mean that the device cannot do it.
        if (decoderFailures < MAX_DECODER_FAILURES) decoderCeiling = Int.MAX_VALUE
        streams = health.order(current.playableStreams)
        fallback = null
        when {
            streams.isEmpty() -> fail(FailureReason.ALL_STREAMS_FAILED)
            connectivity.value == Connectivity.OFFLINE -> fail(FailureReason.OFFLINE)
            else -> {
                fallback = StreamFallback(streams.size)
                if (!recovering) _state.value = PlaybackState.Connecting(current)
                if (settle) {
                    halt() // The previous channel must not go on under the new name.
                    handler.postDelayed(delayedLoad, ZAP_SETTLE_MS)
                } else {
                    loadCurrentStream()
                }
            }
        }
    }

    private fun loadCurrentStream() {
        val stream = streams.getOrNull(fallback?.index ?: return) ?: return
        cancelTimers()
        if (!foreground) return // onForeground() starts the channel again.
        val player = _player.value ?: createPlayer()
        limitVideo()
        startStallTimer()
        player.playWhenReady = true
        val source = sources.create(stream, hasBackup = streams.size > 1, hasPlayed = ::hasPlayed)
        player.setMediaSource(source, /* resetPosition = */ true)
        player.prepare()
    }

    /** Whether the current stream has started. Also called from loader threads. */
    private fun hasPlayed() = when (_state.value) {
        is PlaybackState.Playing, is PlaybackState.Rebuffering -> true
        else -> false
    }

    /** The current stream has proven itself. */
    private fun onStable() {
        val fallback = fallback ?: return
        fallback.onStable()
        health.onWorked(streams[fallback.index])
        recoveryAttempts = 0
    }

    /** The current stream is unusable: silently try another, or give up. */
    private fun onStreamFailed(error: PlaybackException? = null) {
        val current = channel ?: return
        val fallback = fallback ?: return
        if (connectivity.value == Connectivity.OFFLINE) return fail(FailureReason.OFFLINE)

        if (error is ExoPlaybackException && error.isDecoderOverload()) {
            // The source is fine and the next one would be too much as well: same stream, fewer pixels.
            decoderFailures++
            decoderCeiling = QualityPolicy.BASIC_HEIGHT
            if (!recovering) _state.value = PlaybackState.Retrying(current)
            return loadCurrentStream()
        }

        // Falling out of the live window is not the stream's fault: rejoin it.
        val rejoin = error?.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW &&
            fallback.retryCurrent()
        // On an unconfirmed connection a failure says nothing about the source.
        val online = connectivity.value == Connectivity.ONLINE
        if (!rejoin && online) health.onFailed(streams[fallback.index])
        if (rejoin || fallback.advance()) {
            if (!recovering) _state.value = PlaybackState.Retrying(current)
            loadCurrentStream()
        } else {
            // Every source failing on an unconfirmed connection means the line is down.
            fail(if (online) FailureReason.ALL_STREAMS_FAILED else FailureReason.OFFLINE)
        }
    }

    /** Whether the decoder gave up on a picture that a smaller one could replace. */
    private fun ExoPlaybackException.isDecoderOverload(): Boolean {
        if (type != ExoPlaybackException.TYPE_RENDERER || errorCode !in DECODER_ERRORS) return false
        val format = rendererFormat ?: return false
        return MimeTypes.isVideo(format.sampleMimeType) && format.height > QualityPolicy.BASIC_HEIGHT &&
            decoderCeiling > QualityPolicy.BASIC_HEIGHT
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
        scheduleRecovery()
    }

    /**
     * Broadcasts often return within minutes, and a TV may be out of anyone's
     * reach. The attempts are few and spaced out; then it is up to the user.
     * Without a connection, the connectivity listener takes care instead.
     */
    private fun scheduleRecovery() {
        if (streams.isEmpty() || connectivity.value == Connectivity.OFFLINE || !foreground) return
        val delay = RECOVERY_DELAYS_MS.getOrNull(recoveryAttempts++) ?: return
        handler.postDelayed(recover, delay)
    }

    private fun cancelRecovery() {
        handler.removeCallbacks(recover)
        recoveryAttempts = 0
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
        recovering = false
        _state.value = PlaybackState.Playing(current)
    }

    private fun onBuffering(current: Channel) {
        handler.removeCallbacks(markStable)
        stableTimerRunning = false
        startStallTimer()
        if (_state.value is PlaybackState.Playing) _state.value = PlaybackState.Rebuffering(current)
    }

    // ------------------------------------------------------------- Quality

    /**
     * Nothing taller is selected while something smaller exists. For automatic
     * this is also the target. Touch devices are often on mobile data and share
     * their memory with other apps, so automatic holds back there.
     */
    private fun capHeight(): Int {
        val holdBack = mode == PlaybackMode.TOUCH && (metered.value || memoryIsLow)
        val cap = when {
            quality != VideoQuality.AUTO -> policy.maxHeight
            holdBack -> minOf(policy.autoMaxHeight, QualityPolicy.BASIC_HEIGHT)
            else -> policy.autoMaxHeight
        }
        return minOf(cap, decoderCeiling)
    }

    /** Applies the limits to the current stream, without interrupting it if nothing changes. */
    private fun limitVideo() {
        relaxedTracks = null
        val cap = capHeight()
        trackSelector?.limitVideo(minOf(quality.maxHeight ?: cap, cap), cap, pinned = quality != VideoQuality.AUTO)
    }

    /** Unknown dimensions (<= 0) are allowed until the real size is known. */
    private fun isWithinCap(width: Int, height: Int): Boolean =
        capHeight().let { width <= widthFor(it) && height <= it }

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
        val withinCap = playable.filter { isWithinCap(it.width, it.height) }
        val smallest = withinCap.ifEmpty { playable }.minByOrNull { it.height } ?: return false
        relaxedTracks = tracks
        trackSelector?.allowUpTo(maxOf(smallest.width, widthFor(capHeight())), smallest.height)
        return true
    }

    /**
     * Handles the decoded size of streams that declare no resolution: a
     * multi-quality stream steps down by bitrate until it fits the cap. Its
     * lowest quality plays whatever its size, as in [checkTracks].
     */
    private fun checkVideoSize() {
        val player = _player.value ?: return
        if (isWithinCap(player.videoSize.width, player.videoSize.height)) return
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
        handler.removeCallbacks(delayedLoad)
        handler.removeCallbacks(markStable)
        stableTimerRunning = false
    }

    // -------------------------------------------------------------- Player

    private fun createPlayer(): ExoPlayer {
        val selector = DefaultTrackSelector(appContext)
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
                it.volume = volume()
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

        /** Decoder failures after which the process stays at [QualityPolicy.BASIC_HEIGHT]. */
        const val MAX_DECODER_FAILURES = 3

        private val DECODER_ERRORS = setOf(
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        )

        /** Channel steps closer together than this count as one quick run. */
        const val ZAP_SETTLE_MS = 300L

        /** Waits between the automatic attempts on a channel without a working stream. */
        val RECOVERY_DELAYS_MS = longArrayOf(15_000, 30_000, 60_000, 120_000, 240_000)
    }
}
