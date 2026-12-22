package com.orderafk.sadetv.data.settings

import com.orderafk.sadetv.data.channels.Channel
import com.orderafk.sadetv.data.channels.ChannelRepository

/** User-selectable theme (Settings → Tema). */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Manual UI override (Settings → Arayüz Modu). */
enum class UiMode { AUTO, TOUCH, TV }

/** [maxHeight] is null for "automatic up to the mode's hard cap". */
enum class VideoQuality(val maxHeight: Int?) {
    AUTO(null),
    P1080(1080),
    P720(720),
    P480(480),
    P360(360),
    ;

    companion object {
        /** Options per mode (SPEC §3.2). Touch mode never offers 1080p. */
        val TOUCH_OPTIONS = listOf(AUTO, P720, P480, P360)
        val TV_OPTIONS = listOf(AUTO, P1080, P720, P480)
    }
}

/** How the picture fills a screen of another shape. */
enum class AspectMode {
    /** The whole picture, with black bars where needed. */
    FIT,

    /** No bars and no distortion, but the edges are cut off. */
    ZOOM,

    /** No bars and nothing cut off, but distorted. */
    FILL,
    ;

    /** What one press of the button leads to. */
    fun next(): AspectMode = entries[(ordinal + 1) % entries.size]
}

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val uiMode: UiMode = UiMode.AUTO,
    /** Null until the user first edits favorites; see [favoriteIds]. */
    val customFavorites: Set<String>? = null,
    val lastWatchedChannelId: String? = null,
    val remoteConfigUrl: String = ChannelRepository.DEFAULT_REMOTE_URL,
    val externalM3uUrl: String = "",
    val externalM3uEnabled: Boolean = false,
    val touchQuality: VideoQuality = VideoQuality.AUTO,
    val tvQuality: VideoQuality = VideoQuality.AUTO,
    val aspectMode: AspectMode = AspectMode.FIT,
) {
    /** The URL to load, or null while the external playlist is off or unset. */
    val activeM3uUrl: String?
        get() = externalM3uUrl.takeIf { externalM3uEnabled && it.isNotBlank() }

    /** The user's favorites, or the config's defaults if they never changed them. */
    fun favoriteIds(channels: List<Channel>): Set<String> =
        customFavorites ?: defaultFavoriteIds(channels)
}

internal fun defaultFavoriteIds(channels: List<Channel>): Set<String> =
    channels.filter { it.isDefaultFavorite }.mapTo(LinkedHashSet()) { it.id }
