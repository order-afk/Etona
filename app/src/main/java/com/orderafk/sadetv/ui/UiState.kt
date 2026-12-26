package com.orderafk.sadetv.ui

import androidx.compose.runtime.Immutable
import com.orderafk.sadetv.data.channels.FAVORITES_CATEGORY_ID
import com.orderafk.sadetv.data.settings.AspectMode
import com.orderafk.sadetv.data.settings.ThemeMode
import com.orderafk.sadetv.data.settings.UiMode
import com.orderafk.sadetv.data.settings.VideoQuality
import com.orderafk.sadetv.player.PlaybackMode
import com.orderafk.sadetv.player.PlaybackState
import com.orderafk.sadetv.player.QualityPolicy

/** What the root needs to pick a theme and a UI. */
@Immutable
data class AppUiState(val themeMode: ThemeMode, val mode: PlaybackMode)

@Immutable
data class ChannelUi(
    val id: String,
    val name: String,
    val logo: String?,
    val now: String?,
    val next: String?,
    val isFavorite: Boolean,
    /** Prepared off the main thread, so that typing filters thousands of channels at once. */
    val searchKey: String = searchKey(name),
    /** The same for [com.orderafk.sadetv.data.channels.Channel.aliases]. */
    val aliasKeys: List<String> = emptyList(),
)

/** [name] is null for the favorites tab, whose label is a string resource. */
@Immutable
data class CategoryUi(val id: String, val name: String?)

@Immutable
data class HomeUiState(
    val isLoading: Boolean = true,
    val categories: List<CategoryUi> = emptyList(),
    val selectedCategoryId: String = FAVORITES_CATEGORY_ID,
    val channels: List<ChannelUi> = emptyList(),
    /** Every channel of every category, for the search. */
    val allChannels: List<ChannelUi> = emptyList(),
)

@Immutable
data class PlayerUiState(
    val playback: PlaybackState = PlaybackState.Idle,
    /** Null only while nothing is selected. */
    val channel: ChannelUi? = null,
    /** The channels that previous/next and the channel list step through. */
    val playlist: List<ChannelUi> = emptyList(),
    val mode: PlaybackMode = PlaybackMode.TOUCH,
    val quality: VideoQuality = VideoQuality.AUTO,
    val aspectMode: AspectMode = AspectMode.FIT,
    /** The qualities to offer in this mode on this device. */
    val policy: QualityPolicy = QualityPolicy.TOUCH_BASIC,
    /** Muted inside the app; the volume of the device is a separate matter. */
    val isMuted: Boolean = false,
)

enum class RefreshStatus { NONE, RUNNING, UPDATED, FAILED }

@Immutable
sealed interface ExternalStatus {
    data object Off : ExternalStatus
    data object Loading : ExternalStatus
    data class Loaded(val channelCount: Int) : ExternalStatus
    data object Failed : ExternalStatus
}

@Immutable
data class SettingsUiState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val uiMode: UiMode = UiMode.AUTO,
    val remoteConfigUrl: String = "",
    val remoteUrlRejected: Boolean = false,
    val refreshStatus: RefreshStatus = RefreshStatus.NONE,
    val externalM3uUrl: String = "",
    val externalM3uEnabled: Boolean = false,
    val externalUrlRejected: Boolean = false,
    val externalStatus: ExternalStatus = ExternalStatus.Off,
)
