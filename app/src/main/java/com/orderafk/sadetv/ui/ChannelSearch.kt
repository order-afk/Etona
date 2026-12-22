package com.orderafk.sadetv.ui

import java.text.Normalizer

/**
 * The form in which names and queries are compared: small plain letters and
 * digits only. "Sözcü TV" becomes "sozcutv", and all of i, İ, ı and I become
 * "i". Without spaces, "trt1" finds "TRT 1" and "tv 8" finds "TV8".
 */
internal fun searchKey(text: String): String {
    // Splits "ö" into "o" and a combining mark, which is then dropped with the punctuation.
    val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
    return buildString(decomposed.length) {
        for (char in decomposed) {
            // The dotless ı is the one Turkish letter that has no decomposition.
            if (char == 'ı') append('i') else if (char.isLetterOrDigit()) append(char.lowercaseChar())
        }
    }
}

/**
 * The [channels] whose name contains [query], those that start with it first.
 * The order is otherwise kept. A blank query finds every channel.
 */
internal fun searchChannels(channels: List<ChannelUi>, query: String): List<ChannelUi> {
    val key = searchKey(query)
    if (key.isEmpty()) return if (query.isBlank()) channels else emptyList()
    val (first, others) = channels.filter { key in it.searchKey }.partition { it.searchKey.startsWith(key) }
    return first + others
}
