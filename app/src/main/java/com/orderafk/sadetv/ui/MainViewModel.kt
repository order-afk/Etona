package com.orderafk.sadetv.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orderafk.sadetv.data.channels.Channel
import com.orderafk.sadetv.data.channels.ChannelConfig
import com.orderafk.sadetv.data.channels.ChannelRepository
import com.orderafk.sadetv.data.channels.ConfigSource
import com.orderafk.sadetv.data.channels.FAVORITES_CATEGORY_ID
import com.orderafk.sadetv.data.channels.activeEpgIds
import com.orderafk.sadetv.data.channels.withExternalChannels
import com.orderafk.sadetv.data.epg.EpgRepository
import com.orderafk.sadetv.data.epg.NowAndNext
import com.orderafk.sadetv.data.m3u.ExternalPlaylistRepository
import com.orderafk.sadetv.data.settings.ThemeMode
import com.orderafk.sadetv.data.settings.UiMode
import com.orderafk.sadetv.data.settings.UserPreferences
import com.orderafk.sadetv.data.settings.UserPreferencesRepository
import com.orderafk.sadetv.data.settings.VideoQuality
import com.orderafk.sadetv.player.Connectivity
import com.orderafk.sadetv.player.FailureReason
import com.orderafk.sadetv.player.PlaybackAction
import com.orderafk.sadetv.player.PlaybackMode
import com.orderafk.sadetv.player.PlaybackState
import com.orderafk.sadetv.player.QualityPolicy
import com.orderafk.sadetv.player.SadePlayerController
import com.orderafk.sadetv.player.qualityFor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull

/** Shared by the Touch and TV UIs. Exposes immutable state, one flow per screen. */
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val channelRepository: ChannelRepository,
    private val externalPlaylist: ExternalPlaylistRepository,
    private val epgRepository: EpgRepository,
    private val preferences: UserPreferencesRepository,
    private val controller: SadePlayerController,
    private val isTelevision: Boolean,
    private val externalCategoryName: String,
    private val connectivity: StateFlow<Connectivity> = MutableStateFlow(Connectivity.ONLINE),
    /** Known shortly after the start; until then the basic one applies. */
    private val touchPolicy: StateFlow<QualityPolicy> = MutableStateFlow(QualityPolicy.TOUCH_BASIC),
    private val clock: () -> Long = System::currentTimeMillis,
    /** Building the channel models can mean thousands of M3U entries. */
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private data class External(val status: ExternalStatus, val channels: List<Channel>)

    private data class Messages(
        val refresh: RefreshStatus = RefreshStatus.NONE,
        val remoteUrlRejected: Boolean = false,
        val externalUrlRejected: Boolean = false,
    )

    private val prefs: StateFlow<UserPreferences?> =
        preferences.preferences.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val external = MutableStateFlow(External(ExternalStatus.Off, emptyList()))
    private val externalReloads = MutableStateFlow(0)
    private val selectedCategory = MutableStateFlow(FAVORITES_CATEGORY_ID)
    private val playlist = MutableStateFlow<List<Channel>>(emptyList())
    private val messages = MutableStateFlow(Messages())
    private val catchingUp = Mutex()
    private var listRefreshedAt: Long? = null

    /** Built-in channels plus the external ones in their own category. */
    private val catalog: StateFlow<ChannelConfig?> =
        combine(channelRepository.state.filterNotNull(), external) { loaded, extra ->
            loaded.config.withExternalChannels(extra.channels, externalCategoryName)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Null until preferences are read, so the wrong theme or UI never flashes up. */
    val app: StateFlow<AppUiState?> = prefs.filterNotNull()
        .map { AppUiState(it.themeMode, resolveMode(it.uiMode, isTelevision)) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Re-queried every minute while a screen is watching. */
    private val epg: Flow<Map<String, NowAndNext>> = flow {
        while (true) {
            val now = clock()
            emit(now)
            delay(MINUTE_MILLIS - Math.floorMod(now, MINUTE_MILLIS))
        }
    }.flatMapLatest { now ->
        // A damaged database costs the program texts, never the channels.
        epgRepository.observeNowAndNext(now).catch { emit(emptyMap()) }
    }.distinctUntilChanged()

    /** Search keys are the expensive part of a model, so they follow the catalog, not the clock. */
    private val searchableCatalog: Flow<Pair<ChannelConfig, Map<String, SearchKeys>>> =
        catalog.filterNotNull().map { config ->
            config to config.channels.associate { channel ->
                val aliases = channel.aliases.map(::searchKey).filter(String::isNotEmpty)
                channel.id to SearchKeys(searchKey(channel.name), aliases)
            }
        }

    private data class SearchKeys(val name: String, val aliases: List<String>)

    private val channelModels: StateFlow<Map<String, ChannelUi>> =
        combine(
            searchableCatalog,
            prefs.filterNotNull().distinctUntilChangedBy { it.customFavorites },
            epg,
        ) { (config, searchKeys), prefs, programs ->
            val favorites = prefs.favoriteIds(config.channels)
            config.channels.associate { channel ->
                val program = channel.epgId?.trim()?.let(programs::get)
                channel.id to ChannelUi(
                    id = channel.id,
                    name = channel.name,
                    logo = channel.logo?.takeIf(String::isNotBlank),
                    now = program?.now,
                    next = program?.next,
                    isFavorite = channel.id in favorites,
                    searchKey = searchKeys.getValue(channel.id).name,
                    aliasKeys = searchKeys.getValue(channel.id).aliases,
                )
            }
        }.flowOn(computeDispatcher).whileUiActive(emptyMap())

    val home: StateFlow<HomeUiState> =
        combine(catalog.filterNotNull(), channelModels, selectedCategory) { config, models, selected ->
            if (models.isEmpty()) return@combine HomeUiState()
            val category = config.validCategory(selected)
            HomeUiState(
                isLoading = false,
                categories = listOf(CategoryUi(FAVORITES_CATEGORY_ID, null)) +
                    config.categories.map { CategoryUi(it.id, it.name) },
                selectedCategoryId = category,
                channels = config.channels.mapNotNull { channel ->
                    models[channel.id]?.takeIf {
                        if (category == FAVORITES_CATEGORY_ID) it.isFavorite else channel.categoryId == category
                    }
                },
                allChannels = config.channels.mapNotNull { models[it.id] },
            )
        }.flowOn(computeDispatcher).whileUiActive(HomeUiState())

    private data class Lineup(val models: Map<String, ChannelUi>, val playlist: List<ChannelUi>)

    /** Apart from [player], so that a change of the playback state does not walk through the playlist. */
    private val lineup: Flow<Lineup> =
        combine(channelModels, playlist) { models, list -> Lineup(models, list.map { models[it.id] ?: it.toUi() }) }
            .flowOn(computeDispatcher)

    val player: StateFlow<PlayerUiState> =
        combine(
            controller.state, controller.muted, lineup, prefs.filterNotNull(), touchPolicy,
        ) { state, muted, lineup, prefs, touchPolicy ->
            val mode = resolveMode(prefs.uiMode, isTelevision)
            val policy = if (mode == PlaybackMode.TV) QualityPolicy.TV else touchPolicy
            PlayerUiState(
                playback = state,
                // A channel can vanish from the catalog while it is playing.
                channel = state.channel?.let { lineup.models[it.id] ?: it.toUi() },
                playlist = lineup.playlist,
                mode = mode,
                quality = policy.offered(prefs.qualityFor(mode)),
                aspectMode = prefs.aspectMode,
                policy = policy,
                isMuted = muted,
            )
        }.whileUiActive(PlayerUiState())

    val settings: StateFlow<SettingsUiState> =
        combine(prefs.filterNotNull(), external, messages) { prefs, external, messages ->
            SettingsUiState(
                themeMode = prefs.themeMode,
                uiMode = prefs.uiMode,
                remoteConfigUrl = prefs.remoteConfigUrl,
                remoteUrlRejected = messages.remoteUrlRejected,
                refreshStatus = messages.refresh,
                externalM3uUrl = prefs.externalM3uUrl,
                externalM3uEnabled = prefs.externalM3uEnabled,
                externalUrlRejected = messages.externalUrlRejected,
                externalStatus = external.status,
            )
        }.whileUiActive(SettingsUiState())

    init {
        viewModelScope.launch {
            channelRepository.loadLocal() // Instant list, then the network.
            catchUp()
        }
        // A TV box is often up before its Wi-Fi.
        viewModelScope.launch { connectivity.filter { it != Connectivity.OFFLINE }.collect { catchUp() } }
        viewModelScope.launch {
            // The broadcaster may have moved; the player restarts by itself on new addresses.
            controller.state.filter { (it as? PlaybackState.Failed)?.reason == FailureReason.ALL_STREAMS_FAILED }
                .collect { catchUp(LIST_MAX_AGE_ON_FAILURE_MILLIS) }
        }
        viewModelScope.launch { keepPlayerConfigured() }
        viewModelScope.launch { keepExternalPlaylistLoaded() }
        viewModelScope.launch { keepEpgFresh() }
        viewModelScope.launch {
            // At once, even if it does not play yet: the TV reopens with exactly this channel.
            controller.state.mapNotNull { it.channel?.id }
                .distinctUntilChanged()
                .collect(preferences::setLastWatchedChannel)
        }
        viewModelScope.launch {
            catalog.filterNotNull().collect { config ->
                val byId = config.channels.associateBy { it.id }
                playlist.update { list -> list.map { byId[it.id] ?: it } }
                controller.updateChannels(config.channels)
            }
        }
    }

    // ------------------------------------------------------------ Channels

    fun selectCategory(id: String) {
        selectedCategory.value = id
    }

    /** Plays a channel from the home screen; the visible category becomes the playlist. */
    fun play(channelId: String) {
        val config = catalog.value ?: return
        val channel = config.channels.find { it.id == channelId } ?: return
        val category = config.validCategory(selectedCategory.value)
        val favorites = prefs.value?.favoriteIds(config.channels).orEmpty()
        val visible = config.channels.filter {
            if (category == FAVORITES_CATEGORY_ID) it.id in favorites else it.categoryId == category
        }
        // Previous/next must lead somewhere, even from a single favorite.
        playlist.value = if (visible.size > 1 && channel in visible) visible else config.channels
        controller.play(channel, playlist.value)
    }

    /**
     * TV start (SPEC §4.2): plays the last watched channel, or the first
     * favorite on the first run. Does nothing if a channel is already on.
     */
    fun resumeLastChannel() {
        // After a restart of the UI the player may still have its channel, but the playlist is gone.
        fun isOn() = playlist.value.isNotEmpty() && controller.state.value.channel != null
        if (isOn()) return
        viewModelScope.launch {
            val prefs = prefs.filterNotNull().first()
            val lastId = controller.state.value.channel?.id ?: prefs.lastWatchedChannelId
            if (lastId != null) awaitChannel(lastId, prefs)
            if (isOn()) return@launch // The user was faster.

            val channels = catalog.filterNotNull().first().channels
            val favorites = prefs.favoriteIds(channels)
            val channel = channels.find { it.id == lastId }
                ?: channels.find { it.id in favorites }
                ?: channels.firstOrNull()
                ?: return@launch
            selectCategoryOf(channel, favorites)
            play(channel.id)
        }
    }

    /** External channels arrive later than the built-in ones; waits for them if [id] may be one. */
    private suspend fun awaitChannel(id: String, prefs: UserPreferences) {
        fun ChannelConfig.has(id: String) = channels.any { it.id == id }
        if (catalog.filterNotNull().first().has(id) || prefs.activeM3uUrl == null) return
        withTimeoutOrNull(EXTERNAL_WAIT_MILLIS) {
            val loaded = external.first { it.status is ExternalStatus.Loaded || it.status == ExternalStatus.Failed }
            if (loaded.channels.any { it.id == id }) catalog.filterNotNull().first { it.has(id) }
        }
    }

    /** Shows the tab that holds the channel on air, unless the current tab already does. */
    fun selectPlayingCategory() {
        val config = catalog.value ?: return
        val channel = config.channels.find { it.id == controller.state.value.channel?.id } ?: return
        val favorites = prefs.value?.favoriteIds(config.channels).orEmpty()
        val shown = config.validCategory(selectedCategory.value)
        val visible = if (shown == FAVORITES_CATEGORY_ID) channel.id in favorites else channel.categoryId == shown
        if (!visible) selectCategoryOf(channel, favorites)
    }

    private fun selectCategoryOf(channel: Channel, favorites: Set<String>) =
        selectCategory(if (channel.id in favorites) FAVORITES_CATEGORY_ID else channel.categoryId)

    /** Switches channel from inside the player, keeping the playlist. */
    fun zapTo(channelId: String) {
        val channel = playlist.value.find { it.id == channelId } ?: return
        controller.play(channel, playlist.value)
    }

    fun next() = controller.next()

    fun previous() = controller.previous()

    fun perform(action: PlaybackAction) = controller.perform(action)

    fun togglePause() = controller.togglePause()

    fun pause() = controller.pause()

    fun resume() = controller.resume()

    fun toggleMute() = controller.toggleMute()

    fun stopPlayback() = controller.stop()

    fun toggleFavorite(channelId: String) {
        val channels = catalog.value?.channels ?: return
        viewModelScope.launch { preferences.toggleFavorite(channelId, channels) }
    }

    // ------------------------------------------------------------ Settings

    fun setQuality(quality: VideoQuality) {
        viewModelScope.launch {
            when (app.value?.mode) {
                PlaybackMode.TOUCH -> preferences.setTouchQuality(quality)
                PlaybackMode.TV -> preferences.setTvQuality(quality)
                null -> Unit
            }
        }
    }

    /** The next way to fill the screen. Unlike the quality, one choice for both UIs. */
    fun cycleAspectMode() {
        viewModelScope.launch { preferences.cycleAspectMode() }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferences.setThemeMode(mode) }
    }

    fun setUiMode(mode: UiMode) {
        viewModelScope.launch { preferences.setUiMode(mode) }
    }

    /** "Listeyi Şimdi Yenile": channels, external playlist and (if due) the EPG. */
    fun refreshChannels() {
        if (messages.value.refresh == RefreshStatus.RUNNING) return
        messages.update { it.copy(refresh = RefreshStatus.RUNNING) }
        viewModelScope.launch {
            val updated = refreshList()
            messages.update {
                it.copy(refresh = if (updated) RefreshStatus.UPDATED else RefreshStatus.FAILED)
            }
            externalReloads.update { it + 1 }
        }
    }

    fun saveRemoteConfigUrl(url: String) {
        viewModelScope.launch {
            val accepted = preferences.setRemoteConfigUrl(url)
            messages.update { it.copy(remoteUrlRejected = !accepted, refresh = RefreshStatus.NONE) }
            if (accepted) refreshChannels()
        }
    }

    fun setExternalM3uEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setExternalM3uEnabled(enabled) }
    }

    fun saveExternalM3uUrl(url: String) {
        viewModelScope.launch {
            val accepted = preferences.setExternalM3uUrl(url)
            messages.update { it.copy(externalUrlRejected = !accepted) }
            if (accepted) externalReloads.update { it + 1 }
        }
    }

    fun resetSettings() {
        viewModelScope.launch {
            preferences.resetSettings()
            messages.value = Messages()
            refreshChannels()
        }
    }

    /** Clears feedback so it does not greet the user on the next visit. */
    fun onSettingsClosed() = messages.update {
        if (it.refresh == RefreshStatus.RUNNING) Messages(RefreshStatus.RUNNING) else Messages()
    }

    // ---------------------------------------------------------- Background

    /** The app came to the front, maybe after a night in standby, in which no timer ran. */
    fun onVisible() {
        viewModelScope.launch { catchUp() }
    }

    /** Refreshes whatever is out of date. Costs nothing if everything is recent. */
    private suspend fun catchUp(listMaxAge: Long = LIST_MAX_AGE_MILLIS) {
        // Several reasons can come at once, as at the start; one run is enough for all.
        if (catchingUp.tryLock()) {
            try {
                // A negative age means the clock was wrong back then.
                val age = listRefreshedAt?.let { clock() - it }
                if (age == null || age !in 0 until listMaxAge) refreshList()
            } finally {
                catchingUp.unlock()
            }
        }
        catalog.value?.let { epgRepository.refreshIfNeeded(it.epgUrl, it.activeEpgIds()) }
    }

    /** Returns whether the server answered; if not, the list on disk stays. */
    private suspend fun refreshList(): Boolean {
        val updated = channelRepository.refresh().source == ConfigSource.REMOTE
        if (updated) listRefreshedAt = clock()
        return updated
    }

    private suspend fun keepPlayerConfigured() {
        combine(prefs.filterNotNull(), touchPolicy) { prefs, touchPolicy ->
            val mode = resolveMode(prefs.uiMode, isTelevision)
            val policy = if (mode == PlaybackMode.TV) QualityPolicy.TV else touchPolicy
            Triple(mode, policy.offered(prefs.qualityFor(mode)), policy)
        }.distinctUntilChanged().collect { (mode, quality, policy) -> controller.configure(mode, quality, policy) }
    }

    private suspend fun keepExternalPlaylistLoaded() {
        combine(prefs.filterNotNull().map { it.activeM3uUrl }, externalReloads, ::Pair)
            .distinctUntilChanged()
            .collectLatest { (url, _) ->
                if (url == null) {
                    external.value = External(ExternalStatus.Off, emptyList())
                    return@collectLatest
                }
                external.update { it.copy(status = ExternalStatus.Loading) }
                val channels = externalPlaylist.load()
                external.value = External(
                    if (channels.isEmpty()) ExternalStatus.Failed else ExternalStatus.Loaded(channels.size),
                    channels,
                )
            }
    }

    /** The repository enforces the 12-hour throttle; asking hourly also retries failures. */
    private suspend fun keepEpgFresh() {
        catalog.filterNotNull()
            .map { it.epgUrl to it.activeEpgIds() }
            .distinctUntilChanged()
            .collectLatest { (url, ids) ->
                while (true) {
                    epgRepository.refreshIfNeeded(url, ids)
                    delay(EPG_CHECK_MILLIS)
                }
            }
    }

    // ------------------------------------------------------------- Helpers

    /** The external category disappears when the playlist is switched off. */
    private fun ChannelConfig.validCategory(id: String): String =
        if (categories.any { it.id == id }) id else FAVORITES_CATEGORY_ID

    private fun Channel.toUi() = ChannelUi(id, name, logo, now = null, next = null, isFavorite = false)

    /** Stops the minute ticker and database queries shortly after the UI goes away. */
    private fun <T> Flow<T>.whileUiActive(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    private companion object {
        const val MINUTE_MILLIS = 60_000L
        const val EPG_CHECK_MILLIS = 60 * MINUTE_MILLIS

        /** An unchanged list costs one small request (ETag). */
        const val LIST_MAX_AGE_MILLIS = 60 * MINUTE_MILLIS
        const val LIST_MAX_AGE_ON_FAILURE_MILLIS = 10 * MINUTE_MILLIS
        const val EXTERNAL_WAIT_MILLIS = 10_000L
    }
}
