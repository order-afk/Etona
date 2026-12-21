package com.orderafk.sadetv.data.m3u

import com.orderafk.sadetv.data.channels.Channel
import com.orderafk.sadetv.data.channels.EXTERNAL_CATEGORY_ID
import com.orderafk.sadetv.data.channels.StreamSource
import java.io.BufferedReader
import java.util.Locale

/**
 * Line-by-line parser for extended M3U playlists. Malformed entries are
 * skipped, never fatal. Every channel lands in the isolated external category.
 *
 * Entries sharing both name and `tvg-id` are merged into one channel whose
 * later URLs act as fallback streams.
 */
object M3uParser {
    /** Memory guard for 2 GB devices: entries past this many channels are ignored. */
    const val MAX_CHANNELS = 5_000

    private val ATTRIBUTE = Regex("""([A-Za-z0-9_-]+)=(?:"([^"]*)"|([^\s",]+))""")
    private val HTTP_URL = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE)

    private class Info(val name: String, val tvgId: String?, val logo: String?, val group: String?)

    fun parse(reader: BufferedReader, maxChannels: Int = MAX_CHANNELS): List<Channel> {
        val channels = LinkedHashMap<String, Channel>()
        var info: Info? = null
        var userAgent: String? = null
        var referer: String? = null

        for (rawLine in reader.lineSequence()) {
            val line = rawLine.removePrefix("\uFEFF").trim()
            when {
                line.isEmpty() -> Unit

                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    info = parseInfo(line.substring("#EXTINF:".length))
                    userAgent = null
                    referer = null
                }

                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val option = line.substring("#EXTVLCOPT:".length)
                    val value = option.substringAfter('=', "").trim().trim('"').ifEmpty { null }
                    when (option.substringBefore('=').trim().lowercase(Locale.ROOT)) {
                        "http-user-agent" -> userAgent = value
                        "http-referrer", "http-referer" -> referer = value
                    }
                }

                // An HLS media/master playlist is a single stream, not a channel list.
                line.startsWith("#EXT-X-TARGETDURATION") ||
                    line.startsWith("#EXT-X-STREAM-INF") -> return emptyList()

                line.startsWith("#") -> Unit

                else -> {
                    val current = info
                    if (current != null && HTTP_URL.matches(line)) {
                        channels.add(current, StreamSource(line, userAgent, referer), maxChannels)
                    }
                    info = null
                    userAgent = null
                    referer = null
                }
            }
        }
        return channels.values.toList()
    }

    private fun LinkedHashMap<String, Channel>.add(info: Info, stream: StreamSource, max: Int) {
        // Name + tvg-id is stable across playlist updates; URLs often carry rotating tokens.
        val id = "$EXTERNAL_CATEGORY_ID:${info.name.lowercase(Locale.ROOT)}|${info.tvgId.orEmpty()}"
        val existing = this[id]
        if (existing != null) {
            if (existing.streams.none { it.url == stream.url }) {
                this[id] = existing.copy(streams = existing.streams + stream)
            }
        } else if (size < max) {
            this[id] = Channel(
                id = id,
                name = info.name,
                categoryId = EXTERNAL_CATEGORY_ID,
                order = size + 1,
                logo = info.logo,
                epgId = info.tvgId,
                streams = listOf(stream),
                group = info.group,
            )
        }
    }

    /** Parses `-1 tvg-id="x" group-title="y",Display name`; null if it has no name at all. */
    private fun parseInfo(text: String): Info? {
        val comma = nameSeparator(text)
        val header = if (comma >= 0) text.substring(0, comma) else text
        val displayName = if (comma >= 0) text.substring(comma + 1).trim() else ""
        val attributes = ATTRIBUTE.findAll(header).associate { match ->
            val value = match.groupValues[2].ifEmpty { match.groupValues[3] }.trim()
            match.groupValues[1].lowercase(Locale.ROOT) to value
        }
        fun attribute(key: String) = attributes[key]?.takeIf { it.isNotEmpty() }

        val name = displayName.ifEmpty { attribute("tvg-name") } ?: return null
        return Info(name, attribute("tvg-id"), attribute("tvg-logo"), attribute("group-title"))
    }

    /** First comma outside quotes, or the last comma when the quotes are unbalanced. */
    private fun nameSeparator(text: String): Int {
        var quoted = false
        text.forEachIndexed { index, char ->
            if (char == '"') quoted = !quoted
            if (char == ',' && !quoted) return index
        }
        return text.lastIndexOf(',')
    }
}
