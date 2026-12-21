package com.orderafk.sadetv.player

/**
 * Decides which stream to try next. Every stream gets one attempt before the
 * channel counts as failed. Once a stream has played reliably, a later
 * failure starts a new round that wraps around and ends with that same
 * stream, so a brief hiccup does not kill a single-source channel.
 */
internal class StreamFallback(private val streamCount: Int) {
    init {
        require(streamCount > 0)
    }

    var index = 0
        private set
    private var attemptsLeft = streamCount - 1

    /** The current stream has proven itself. */
    fun onStable() {
        attemptsLeft = streamCount
    }

    /** Moves to the next stream, or returns false when all have been tried. */
    fun advance(): Boolean {
        if (attemptsLeft == 0) return false
        attemptsLeft--
        index = (index + 1) % streamCount
        return true
    }

    /** Spends an attempt on the current stream, if it was stable. */
    fun retryCurrent(): Boolean {
        if (attemptsLeft < streamCount) return false
        attemptsLeft--
        return true
    }
}
