package com.orderafk.sadetv.player

import com.orderafk.sadetv.data.channels.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Test

class SourceHealthTest {
    private var now = 1_000L
    private val health = SourceHealth { now }
    private val a = StreamSource("https://a/")
    private val b = StreamSource("https://b/")
    private val c = StreamSource("https://c/")

    private fun order() = health.order(listOf(a, b, c))

    @Test
    fun failedSources_moveToTheEndAndComeBack() {
        assertEquals(listOf(a, b, c), order())
        health.onFailed(a)
        assertEquals(listOf(b, c, a), order())
        now += SourceHealth.FIRST_COOLDOWN_MS - 1
        assertEquals(listOf(b, c, a), order())
        now += 1
        assertEquals(listOf(a, b, c), order())
    }

    @Test
    fun whenAllFailed_thePreferredOrderStays() {
        listOf(c, a, b).forEach(health::onFailed)
        assertEquals(listOf(a, b, c), order())
    }

    @Test
    fun repeatedFailures_waitLongerUpToALimit() {
        fun cooldown(): Long {
            health.onFailed(a)
            val start = now
            while (order().first() != a) now += 1_000
            return now - start
        }
        val minutes = List(6) { cooldown() / 60_000 }
        assertEquals(listOf(2L, 4L, 8L, 16L, 30L, 30L), minutes)

        health.onWorked(a)
        assertEquals("A source that played starts afresh", 2, cooldown() / 60_000)
    }

    @Test
    fun sourcesAreToldApartByTheirHeadersToo() {
        val withAgent = a.copy(userAgent = "UA")
        health.onFailed(a)
        assertEquals(listOf(withAgent, a), health.order(listOf(a, withAgent)))
    }
}
