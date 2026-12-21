package com.orderafk.sadetv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamFallbackTest {
    private fun StreamFallback.remaining() = buildList { while (advance()) add(index) }

    @Test
    fun eachStreamIsTriedOnce() {
        assertEquals(listOf(1, 2), StreamFallback(3).remaining())
        assertEquals(emptyList<Int>(), StreamFallback(1).remaining())
    }

    @Test
    fun afterStablePlayback_aNewRoundEndsWithTheSameStream() {
        val fallback = StreamFallback(3)
        fallback.advance()
        fallback.onStable()
        assertEquals(listOf(2, 0, 1), fallback.remaining())
        assertEquals(listOf(0), StreamFallback(1).apply { onStable() }.remaining())
    }

    @Test
    fun retryCurrent_worksOnlyOnceAndOnlyAfterStablePlayback() {
        val fallback = StreamFallback(2)
        assertFalse(fallback.retryCurrent())
        fallback.onStable()
        assertTrue(fallback.retryCurrent())
        assertEquals(0, fallback.index)
        assertFalse(fallback.retryCurrent())
    }
}
