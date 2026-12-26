package com.orderafk.sadetv.data.channels

import kotlinx.serialization.Serializable

/** Root of `channels.json` (remote, cached and bundled copies share this schema). */
@Serializable
data class ChannelConfig(
    val version: Int = 1,
    /** ISO-8601 timestamp, informational only. */
    val updatedAt: String = "",
    /** XMLTV feed (.xml or .xml.gz). Blank or missing means "no EPG". */
    val epgUrl: String? = null,
    val categories: List<ChannelCategory>,
    val channels: List<Channel>,
)

@Serializable
data class ChannelCategory(
    val id: String,
    val name: String,
    val order: Int = Int.MAX_VALUE,
)

@Serializable
data class Channel(
    val id: String,
    val name: String,
    val categoryId: String,
    val order: Int = Int.MAX_VALUE,
    val logo: String? = null,
    val epgId: String? = null,
    val isDefaultFavorite: Boolean = false,
    /** Ordered by preference; the player falls through them on failure. */
    val streams: List<StreamSource> = emptyList(),
    /** Original `group-title` of an external M3U entry; null for built-in channels. */
    val group: String? = null,
    /** Other names people search for, such as a former one. Never shown. */
    val aliases: List<String> = emptyList(),
) {
    /** Streams with a real URL. Placeholder slots (blank `url`) are skipped. */
    val playableStreams: List<StreamSource>
        get() = streams.filter { it.url.isNotBlank() }
}

@Serializable
data class StreamSource(
    val url: String,
    val userAgent: String? = null,
    val referer: String? = null,
)

/** Id of the isolated category that holds external M3U channels. */
const val EXTERNAL_CATEGORY_ID = "harici"

/** Id of the virtual favorites tab; it holds references, not channels. */
const val FAVORITES_CATEGORY_ID = "favoriler"

/** Ids a remote config must not claim for its own categories. */
internal val RESERVED_CATEGORY_IDS = setOf(EXTERNAL_CATEGORY_ID, FAVORITES_CATEGORY_ID)

/** EPG ids worth storing: everything outside this set is dropped while parsing. */
fun ChannelConfig.activeEpgIds(): Set<String> =
    channels.mapNotNullTo(LinkedHashSet()) { it.epgId?.trim()?.takeIf(String::isNotEmpty) }

/**
 * Returns a copy with [external] channels in their own category, placed last.
 * Built-in channels are never modified; an empty list adds no category.
 */
fun ChannelConfig.withExternalChannels(
    external: List<Channel>,
    categoryName: String,
): ChannelConfig {
    if (external.isEmpty()) return this
    return copy(
        categories = categories + ChannelCategory(EXTERNAL_CATEGORY_ID, categoryName),
        channels = channels + external,
    )
}
