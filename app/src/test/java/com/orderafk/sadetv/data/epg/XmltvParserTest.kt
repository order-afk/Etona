package com.orderafk.sadetv.data.epg

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.time.Instant
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.xmlpull.v1.XmlPullParserException

/** Runs on Robolectric so the real Android XmlPullParser is exercised. */
@RunWith(RobolectricTestRunner::class)
class XmltvParserTest {
    private val now = Instant.parse("2026-12-21T12:00:00Z").toEpochMilli()
    private val until = now + EpgRepository.WINDOW_MILLIS

    @Test
    fun keepsOnlyActiveChannelsOverlappingTheWindow() {
        val feed = tv(
            programme("a", "20261221100000 +0000", "20261221120000 +0000", "Ended exactly now"),
            programme("a", "20261221140000 +0300", "20261221160000 +0300", "On air"),
            programme("a", "20261222115900 +0000", "20261222130000 +0000", "Last minute"),
            programme("a", "20261222120000 +0000", "20261222130000 +0000", "Too late"),
            programme("other", "20261221130000 +0000", "20261221140000 +0000", "Inactive"),
        )
        val programs = parse(feed.byteInputStream())
        assertEquals(listOf("On air", "Last minute"), programs.map { it.title })
        assertEquals(now - 3_600_000, programs[0].startMillis)
        assertEquals(now + 3_600_000, programs[0].stopMillis)
    }

    @Test
    fun gzip_isDetectedByContent() {
        val bytes = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { it.write(tv(valid("Haberler")).toByteArray()) }
        }.toByteArray()
        assertEquals("Haberler", parse(bytes.inputStream()).single().title)
    }

    @Test
    fun titles_preferTurkishAndSurviveMarkup() {
        fun title(xml: String) = parse(tv(raw(xml)).byteInputStream()).singleOrNull()?.title

        assertEquals("Dizi", title("""<title lang="en">Series</title><title lang="tr">Dizi</title>"""))
        assertEquals("Series", title("""<title lang="en">Series</title><title lang="de">Serie</title>"""))
        assertEquals("Tom & Jerry ç", title("<title>Tom &amp; Jerry &#231;</title><desc>x</desc>"))
        assertEquals("Ana Haber", title("<title>Ana <b>Haber</b></title>"))
        assertNull(title("<title> </title>"))
        assertNull(title("<desc>No title</desc>"))
    }

    @Test
    fun invalidProgramTimes_areSkipped() {
        val feed = tv(
            """<programme channel="a" start="20261221130000 +0000"><title>No stop</title></programme>""",
            programme("a", "garbage", "20261221140000 +0000", "Bad start"),
            programme("a", "20261221140000 +0000", "20261221130000 +0000", "Reversed"),
            valid("Good"),
        )
        assertEquals(listOf("Good"), parse(feed.byteInputStream()).map { it.title })
    }

    @Test
    fun malformedFeeds_throw() {
        val bad = listOf("", "<html></html>", "not xml", tv(valid("A")).dropLast(12))
        for (feed in bad) {
            assertThrows("feed: $feed", Exception::class.java) { parse(feed.byteInputStream()) }
        }
        assertThrows(XmlPullParserException::class.java) { parse("<html></html>".byteInputStream()) }
    }

    @Test
    fun largeFeed_isStreamedInBoundedBatches() {
        val total = 60_000
        val input = GeneratedFeed(total) { index ->
            if (index % 20 == 0) valid("P$index") else valid("skip", channel = "other")
        }
        var firstBatchAt = -1
        val sizes = mutableListOf<Int>()
        val count = runBlocking {
            XmltvParser(batchSize = 100).parse(input, setOf("a"), now, until) {
                if (firstBatchAt < 0) firstBatchAt = input.produced
                sizes += it.size
            }
        }
        assertEquals(total / 20, count)
        assertTrue(sizes.all { it <= 100 })
        // The first results arrive long before the feed has been read to the end.
        assertTrue("first batch at $firstBatchAt", firstBatchAt < total / 10)
    }

    @Test
    fun xmltvTimeFormats() {
        val expected = Instant.parse("2026-12-21T18:30:00Z").toEpochMilli()
        for (text in listOf(
            "20261221213000 +0300", "20261221213000+03:00", "202612212130 +0300",
            "20261221183000", "20261221183000 Z", "20261221133000 -0500",
        )) {
            assertEquals(text, expected, parseXmltvTime(text))
        }
        for (text in listOf(null, "", "2026", "20261341213000 +0300", "20261221213000 +9900")) {
            assertNull(text, parseXmltvTime(text))
        }
    }

    private fun parse(input: InputStream): List<EpgProgram> = runBlocking {
        buildList { XmltvParser().parse(input, setOf("a"), now, until) { addAll(it) } }
    }

    private fun tv(vararg programmes: String) =
        """<?xml version="1.0" encoding="UTF-8"?><!DOCTYPE tv SYSTEM "xmltv.dtd">""" +
            """<tv><channel id="a"><display-name>A</display-name></channel>""" +
            programmes.joinToString("") + "</tv>"

    private fun valid(title: String, channel: String = "a") =
        programme(channel, "20261221130000 +0000", "20261221140000 +0000", title)

    private fun raw(inner: String) =
        """<programme start="20261221130000 +0000" stop="20261221140000 +0000" channel="a">$inner</programme>"""

    private fun programme(channel: String, start: String, stop: String, title: String) =
        """<programme start="$start" stop="$stop" channel="$channel"><title>$title</title></programme>"""

    /** Produces the feed on demand and records how far it has been read. */
    private class GeneratedFeed(val total: Int, val item: (Int) -> String) : InputStream() {
        var produced = 0
        private var buffer = "<tv>".toByteArray()
        private var position = 0
        private var closed = false

        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff
        }

        override fun read(target: ByteArray, offset: Int, length: Int): Int {
            if (position == buffer.size) {
                buffer = when {
                    produced < total -> item(produced++).toByteArray()
                    !closed -> "</tv>".toByteArray().also { closed = true }
                    else -> return -1
                }
                position = 0
            }
            val count = minOf(length, buffer.size - position)
            buffer.copyInto(target, offset, position, position + count)
            position += count
            return count
        }
    }
}
