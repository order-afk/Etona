package com.orderafk.sadetv.data.epg

import android.util.Xml
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

/**
 * Streaming XMLTV parser. Holds at most one batch of matching programs in
 * memory, whatever the feed size.
 */
class XmltvParser(private val batchSize: Int = 200) {

    /**
     * Emits programs of [activeIds] that overlap `[fromMillis, untilMillis)`.
     * Accepts plain or gzipped XML, detected by content rather than extension.
     * Programs without a usable start, stop or title are skipped.
     *
     * @return the number of emitted programs.
     * @throws XmlPullParserException if the feed is malformed, truncated or not XMLTV.
     * @throws IOException on read errors.
     */
    suspend fun parse(
        input: InputStream,
        activeIds: Set<String>,
        fromMillis: Long,
        untilMillis: Long,
        onBatch: suspend (List<EpgProgram>) -> Unit,
    ): Int {
        val parser = Xml.newPullParser()
        parser.setInput(input.gunzipIfNeeded(), null)

        var batch = ArrayList<EpgProgram>(batchSize)
        var count = 0
        var rootSeen = false

        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            if (!rootSeen) {
                if (parser.name != "tv") throw XmlPullParserException("Not an XMLTV document")
                rootSeen = true
            }
            if (parser.name != "programme") continue
            currentCoroutineContext().ensureActive()

            // Attribute checks come first so most of the feed allocates almost nothing.
            val epgId = parser.getAttributeValue(null, "channel")?.trim()
            if (epgId == null || epgId !in activeIds) continue
            val start = parseXmltvTime(parser.getAttributeValue(null, "start")) ?: continue
            val stop = parseXmltvTime(parser.getAttributeValue(null, "stop")) ?: continue
            if (stop <= start || stop <= fromMillis || start >= untilMillis) continue
            val title = readTitle(parser) ?: continue

            batch.add(EpgProgram(epgId, start, stop, title))
            count++
            if (batch.size >= batchSize) {
                onBatch(batch)
                batch = ArrayList(batchSize)
            }
        }
        if (!rootSeen) throw XmlPullParserException("Empty document")
        if (batch.isNotEmpty()) onBatch(batch)
        return count
    }

    /** Consumes the current `<programme>`; prefers a Turkish title, else the first one. */
    private fun readTitle(parser: XmlPullParser): String? {
        val depth = parser.depth
        var first: String? = null
        var turkish: String? = null
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.END_TAG && parser.depth == depth) break
            if (event != XmlPullParser.START_TAG || parser.name != "title") continue

            val lang = parser.getAttributeValue(null, "lang")
            val text = readText(parser) ?: continue
            if (first == null) first = text
            if (turkish == null && lang?.startsWith("tr", ignoreCase = true) == true) turkish = text
        }
        return turkish ?: first
    }

    /** Like nextText(), but tolerates nested markup inside the element. */
    private fun readText(parser: XmlPullParser): String? {
        val depth = parser.depth
        val text = StringBuilder()
        while (true) {
            when (parser.next()) {
                XmlPullParser.TEXT -> if (text.length < MAX_TITLE_LENGTH) text.append(parser.text)
                XmlPullParser.END_TAG -> if (parser.depth == depth) break
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return text.toString().trim().take(MAX_TITLE_LENGTH).ifEmpty { null }
    }

    private fun InputStream.gunzipIfNeeded(): InputStream {
        val buffered = BufferedInputStream(this, 32 * 1024)
        buffered.mark(2)
        val isGzip = buffered.read() == 0x1f && buffered.read() == 0x8b
        buffered.reset()
        return if (isGzip) GZIPInputStream(buffered, 32 * 1024) else buffered
    }

    private companion object {
        const val MAX_TITLE_LENGTH = 200
    }
}

private val XMLTV_TIME = Regex("""(\d{12})(\d{2})?\s*(?:([+-])(\d{2}):?(\d{2})|Z|UTC|GMT)?""")

/**
 * Parses `YYYYMMDDhhmm[ss] [+-hhmm]` into epoch millis, or null if malformed.
 * XMLTV defines a missing offset as UTC.
 */
internal fun parseXmltvTime(value: String?): Long? {
    val match = XMLTV_TIME.matchEntire(value?.trim() ?: return null) ?: return null
    val (digits, seconds, sign, offsetHours, offsetMinutes) = match.destructured
    return try {
        val local = LocalDateTime.of(
            digits.substring(0, 4).toInt(),
            digits.substring(4, 6).toInt(),
            digits.substring(6, 8).toInt(),
            digits.substring(8, 10).toInt(),
            digits.substring(10, 12).toInt(),
            seconds.ifEmpty { "0" }.toInt(),
        )
        val offset = if (sign.isEmpty()) {
            ZoneOffset.UTC
        } else {
            val total = offsetHours.toInt() * 3600 + offsetMinutes.toInt() * 60
            ZoneOffset.ofTotalSeconds(if (sign == "-") -total else total)
        }
        local.toInstant(offset).toEpochMilli()
    } catch (_: DateTimeException) {
        null
    }
}
