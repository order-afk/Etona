package com.orderafk.sadetv.player

import android.os.SystemClock
import com.orderafk.sadetv.data.channels.StreamSource

/**
 * Remembers which streams failed lately, so that returning to a channel does
 * not wait for a dead source again. Such a stream is tried last, never left
 * out, and regains its place when its cooldown ends or it has played well.
 * Kept in memory only: a new process starts without prejudice.
 */
internal class SourceHealth(private val clock: () -> Long = SystemClock::elapsedRealtime) {
    private class Failure(val count: Int, val until: Long)

    private val failures = HashMap<StreamSource, Failure>()

    fun onFailed(stream: StreamSource) {
        val count = (failures[stream]?.count ?: 0) + 1
        val cooldown = FIRST_COOLDOWN_MS shl (count - 1).coerceAtMost(MAX_DOUBLINGS)
        failures[stream] = Failure(count, clock() + cooldown.coerceAtMost(MAX_COOLDOWN_MS))
    }

    fun onWorked(stream: StreamSource) {
        failures.remove(stream)
    }

    /** The list's own order, with the streams in cooldown moved to the end. */
    fun order(streams: List<StreamSource>): List<StreamSource> {
        val now = clock()
        return streams.sortedBy { stream -> failures[stream]?.let { now < it.until } ?: false }
    }

    companion object {
        const val FIRST_COOLDOWN_MS = 2 * 60_000L
        private const val MAX_COOLDOWN_MS = 30 * 60_000L
        private const val MAX_DOUBLINGS = 4
    }
}
