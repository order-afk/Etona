package com.orderafk.sadetv.player

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.orderafk.sadetv.R
import com.orderafk.sadetv.data.channels.Channel

/** What the UI shows. Carries no HTTP or ExoPlayer codes by design (SPEC §5). */
@Immutable
sealed interface PlaybackState {
    val channel: Channel?

    /** Plain Turkish message to display, or null for none. */
    @get:StringRes
    val message: Int?

    /** Whether a stream is on air or on its way. */
    val isActive: Boolean
        get() = when (this) {
            is Idle, is Failed, is Paused -> false
            is Connecting, is Retrying, is Playing, is Rebuffering -> true
        }

    /** Buttons to offer; run them with [SadePlayerController.perform]. */
    val actions: List<PlaybackAction>
        get() = emptyList()

    data object Idle : PlaybackState {
        override val channel = null
        override val message = null
    }

    /** First attempt on a freshly selected channel. */
    data class Connecting(override val channel: Channel) : PlaybackState {
        override val message = R.string.playback_connecting
    }

    /** A source failed; a backup is being tried without user action. */
    data class Retrying(override val channel: Channel) : PlaybackState {
        override val message = R.string.playback_retrying
    }

    data class Playing(override val channel: Channel) : PlaybackState {
        override val message = null
    }

    /** Short refill of a stream that was already playing. */
    data class Rebuffering(override val channel: Channel) : PlaybackState {
        override val message = null
    }

    /** The user paused ([byUser]), or another app took over audio for good, e.g. a video call. */
    data class Paused(override val channel: Channel, val byUser: Boolean = false) : PlaybackState {
        override val message = R.string.playback_paused
        override val actions = listOf(PlaybackAction.RESUME)
    }

    data class Failed(
        override val channel: Channel,
        val reason: FailureReason,
        override val actions: List<PlaybackAction>,
    ) : PlaybackState {
        override val message = reason.message
    }
}

enum class FailureReason(@StringRes val message: Int) {
    OFFLINE(R.string.playback_offline),
    ALL_STREAMS_FAILED(R.string.playback_all_failed),
}

enum class PlaybackAction(@StringRes val label: Int) {
    RETRY(R.string.action_retry),
    NEXT_CHANNEL(R.string.action_next_channel),
    RESUME(R.string.action_resume),
}
