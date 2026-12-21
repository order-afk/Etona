package com.orderafk.sadetv.data.channels

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Decodes and sanitizes `channels.json`. */
object ChannelConfigParser {
    private val json = Json {
        ignoreUnknownKeys = true // older app versions must survive new fields
        coerceInputValues = true
    }

    /**
     * @throws SerializationException if the text is not valid JSON, misses
     *   required fields, or holds no usable channel. Callers then fall back.
     */
    fun parse(text: String): ChannelConfig {
        val raw = json.decodeFromString<ChannelConfig>(text.removePrefix("\uFEFF"))

        // Ids are used as list keys and favorite keys, so they must be unique.
        val categories = raw.categories
            .filter { it.id.isNotBlank() && it.id !in RESERVED_CATEGORY_IDS }
            .distinctBy { it.id }
            .sortedBy { it.order }
        val categoryIds = categories.mapTo(HashSet()) { it.id }
        val channels = raw.channels
            .filter { it.id.isNotBlank() && it.name.isNotBlank() && it.categoryId in categoryIds }
            .distinctBy { it.id }
            .sortedBy { it.order }

        if (channels.isEmpty()) throw SerializationException("Config has no usable channels")
        return raw.copy(categories = categories, channels = channels)
    }
}
