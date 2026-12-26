package com.orderafk.sadetv.ui

import android.media.AudioManager
import android.os.Looper
import android.os.SystemClock
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import com.orderafk.sadetv.data.channels.ChannelRepository
import com.orderafk.sadetv.data.epg.EpgDatabase
import com.orderafk.sadetv.data.epg.EpgRepository
import com.orderafk.sadetv.data.m3u.ExternalPlaylistRepository
import com.orderafk.sadetv.data.settings.AspectMode
import com.orderafk.sadetv.data.settings.ThemeMode
import com.orderafk.sadetv.data.settings.UiMode
import com.orderafk.sadetv.data.settings.UserPreferences
import com.orderafk.sadetv.data.settings.UserPreferencesRepository
import com.orderafk.sadetv.data.settings.VideoQuality
import com.orderafk.sadetv.player.Connectivity
import com.orderafk.sadetv.player.FailureReason
import com.orderafk.sadetv.player.HlsTestServer
import com.orderafk.sadetv.player.PlaybackAction
import com.orderafk.sadetv.player.PlaybackMode
import com.orderafk.sadetv.player.PlaybackState
import com.orderafk.sadetv.player.QualityPolicy
import com.orderafk.sadetv.player.SadePlayerController
import com.orderafk.sadetv.player.TestRenderers
import com.orderafk.sadetv.player.VideoDecoderRule
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The view model on top of the real repositories and player, against local servers. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-land-mdpi")
class MainViewModelTest {
    @get:Rule val folder = TemporaryFolder()
    @get:Rule val videoDecoder = VideoDecoderRule()

    private val app = RuntimeEnvironment.getApplication()
    private val server = HlsTestServer()
    private val configServer = MockWebServer()
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private val storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val viewModels = ViewModelStore()

    private val connectivity = MutableStateFlow(Connectivity.ONLINE)
    private val touchPolicy = MutableStateFlow(QualityPolicy.TOUCH_BASIC)
    private var now = Instant.parse("2026-12-21T12:00:00Z").toEpochMilli()
    /** Null makes the remote list fail. */
    @Volatile private var remoteConfig: String? = null

    /** The server answers only once this is open. */
    @Volatile private var configGate = CountDownLatch(0)

    private lateinit var client: OkHttpClient
    private lateinit var database: EpgDatabase
    private lateinit var preferences: UserPreferencesRepository
    private lateinit var controller: SadePlayerController
    private lateinit var model: MainViewModel

    @Before
    fun setUp() {
        val certificate = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        configServer.useHttps(
            HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory(), false,
        )
        configServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                configGate.await(5, TimeUnit.SECONDS)
                return remoteConfig?.let { MockResponse().setBody(it) } ?: MockResponse().setResponseCode(500)
            }
        }
        configServer.start()
        val trust = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        client = OkHttpClient.Builder().sslSocketFactory(trust.sslSocketFactory(), trust.trustManager).build()

        database = Room.inMemoryDatabaseBuilder(app, EpgDatabase::class.java).build()
        val store: DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = storeScope) {
            File(folder.root, "settings.preferences_pb")
        }
        preferences = UserPreferencesRepository(store)
        controller = SadePlayerController(
            app, { client }, connectivity, MutableStateFlow(false), scope, TestRenderers(app),
        )
    }

    @After
    fun tearDown() {
        viewModels.clear()
        controller.release()
        scope.cancel()
        storeScope.cancel()
        shadowOf(Looper.getMainLooper()).idle()
        database.close()
        server.close()
        configServer.shutdown()
    }

    // -------------------------------------------------- Routing and theme

    @Test
    fun mode_followsDeviceUntilOverridden() {
        start()
        assertEquals(PlaybackMode.TOUCH, model.app.value!!.mode)
        model.setUiMode(UiMode.TV)
        await("TV") { model.app.value!!.mode == PlaybackMode.TV }
        model.setUiMode(UiMode.AUTO)
        await("back to touch") { model.app.value!!.mode == PlaybackMode.TOUCH }

        start(isTelevision = true)
        assertEquals(PlaybackMode.TV, model.app.value!!.mode)
    }

    @Test
    fun quality_isStoredPerMode() {
        start()
        model.setQuality(VideoQuality.P480)
        await("touch quality") { model.player.value.quality == VideoQuality.P480 }
        assertEquals(PlaybackMode.TOUCH, model.player.value.mode)

        model.setUiMode(UiMode.TV)
        await("TV quality") { model.player.value.mode == PlaybackMode.TV }
        assertEquals(VideoQuality.AUTO, model.player.value.quality)
        model.setQuality(VideoQuality.P1080)
        await("stored") { stored().tvQuality == VideoQuality.P1080 }
        assertEquals(VideoQuality.P480, stored().touchQuality)
    }

    @Test
    fun quality_storedChoiceAppliesOnlyWhereTheDeviceOffersIt() {
        start()
        model.setQuality(VideoQuality.P1080)
        await("stored") { stored().touchQuality == VideoQuality.P1080 }
        assertEquals("Not offered here", VideoQuality.AUTO, model.player.value.quality)
        assertEquals(VideoQuality.AUTO, controller.quality)

        touchPolicy.value = QualityPolicy.touch(maxHeight = 1080, autoMaxHeight = 1080)
        await("offered") { controller.quality == VideoQuality.P1080 }
        assertEquals(VideoQuality.P1080, model.player.value.quality)
        assertEquals(touchPolicy.value, model.player.value.policy)

        model.setUiMode(UiMode.TV)
        await("TV") { model.player.value.policy == QualityPolicy.TV }
    }

    @Test
    fun aspectMode_isSharedByBothUisAndRemembered() {
        start()
        assertEquals(AspectMode.FIT, model.player.value.aspectMode)
        model.cycleAspectMode()
        model.cycleAspectMode() // Two quick taps are two steps.
        await("stretched") { model.player.value.aspectMode == AspectMode.FILL }

        start(isTelevision = true)
        await("remembered") { model.player.value.aspectMode == AspectMode.FILL }
        model.cycleAspectMode()
        await("back to the start") { stored().aspectMode == AspectMode.FIT }
    }

    // -------------------------------------------------- Home and favorites

    @Test
    fun home_startsWithFavoritesAndFiltersByCategory() {
        start()
        val home = model.home.value
        assertEquals(listOf("favoriler", "ulusal", "haber"), home.categories.map { it.id })
        assertEquals(listOf(null, "Ulusal", "Haber"), home.categories.map { it.name })
        assertEquals("favoriler", home.selectedCategoryId)
        assertEquals(listOf("a", "c"), shown())

        model.selectCategory("ulusal")
        await("national") { shown() == listOf("a", "b") }
        assertEquals("ulusal", model.home.value.selectedCategoryId)
        model.selectCategory("haber")
        await("news") { shown() == listOf("c", "d") }
    }

    @Test
    fun allChannels_doNotDependOnTheCategory() {
        val epg = server.text("/epg.xml", "<tv>" + program("epg.c", 0, 1, "Spor") + "</tv>")
        start(config(epgUrl = epg))
        fun all() = model.home.value.allChannels
        await("programs") { all().any { it.now == "Spor" } }
        assertEquals(listOf("a", "b", "c", "d"), all().map { it.id })
        model.selectCategory("ulusal")
        await("national") { shown() == listOf("a", "b") }
        assertEquals(listOf("a", "b", "c", "d"), all().map { it.id })
    }

    @Test
    fun aliases_reachTheSearch() {
        start(config().replace(""""name":"Kanal B",""", """"name":"Kanal B","aliases":["Eski Ad","  "],"""))
        assertEquals(listOf("b"), searchChannels(model.home.value.allChannels, "eskiad").map { it.id })
    }

    @Test
    fun pauseAndMute_showInTheState_andMuteOutlivesTheChannel() {
        server.audio("a")
        server.audio("c")
        start()
        model.play("a")
        awaitPlaying("a")
        model.toggleMute()
        await("muted") { model.player.value.isMuted }
        model.togglePause()
        await("paused") { model.player.value.playback is PlaybackState.Paused }
        model.next()
        awaitPlaying("c")
        assertTrue(model.player.value.isMuted)
        model.toggleMute()
        await("sound") { !model.player.value.isMuted }
    }

    @Test
    fun play_fromAnotherCategory_keepsTheSelectedOne() {
        server.audio("d")
        start()
        model.selectCategory("ulusal")
        await("national") { shown() == listOf("a", "b") }
        model.play("d") // As found by the search.
        awaitPlaying("d")
        assertEquals(listOf("a", "b", "c", "d"), model.player.value.playlist.map { it.id })
        assertEquals("ulusal", model.home.value.selectedCategoryId)
    }

    @Test
    fun favorites_persistAcrossRestarts() {
        start()
        model.toggleFavorite("b")
        await("added") { shown() == listOf("a", "b", "c") }
        model.toggleFavorite("a")
        await("removed") { shown() == listOf("b", "c") }

        start()
        assertEquals(listOf("b", "c"), shown())
        model.selectCategory("ulusal")
        await("national") { shown() == listOf("a", "b") }
        assertEquals(listOf(false, true), model.home.value.channels.map { it.isFavorite })
    }

    // ----------------------------------------------------------------- EPG

    @Test
    fun epg_mapsNowAndNextAndFollowsTheClock() {
        val epg = server.text(
            "/epg.xml",
            "<tv>" + program("epg.a", 0, 1, "Haberler") + program("epg.a", 1, 2, "Dizi") +
                program("epg.c", 1, 2, "Spor") + "</tv>",
        )
        start(config(epgUrl = epg))
        await("programs") { ui("a").now == "Haberler" }
        assertEquals("Dizi", ui("a").next)
        assertNull("nothing on air yet", ui("c").now)
        assertEquals("Spor", ui("c").next)
        model.selectCategory("ulusal")
        await("national") { shown() == listOf("a", "b") }
        assertNull("no epgId", ui("b").now)

        now += 60 * 60_000
        await("next hour", timeoutMs = 70_000, stepMs = 500) { ui("a").now == "Dizi" }
        assertNull(ui("a").next)
    }

    // -------------------------------------------------------- Catching up

    @Test
    fun visibleAgain_refreshesTheListOnlyIfItIsOld() {
        start()
        val renamed = config().replace("Kanal A", "Yeni Ad")
        remoteConfig = renamed
        val requests = configServer.requestCount
        model.onVisible()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
        assertEquals("fresh", requests, configServer.requestCount)

        now += 60 * 60_000
        model.onVisible()
        await("renamed") { ui("a").name == "Yeni Ad" }
    }

    @Test
    fun visibleAfterStandby_refreshesTheEpgAtOnce() {
        fun feed(title: String) = server.text("/epg.xml", "<tv>${program("epg.a", 0, 2, title)}</tv>")
        start(config(epgUrl = feed("Dün")))
        await("programs") { ui("a").now == "Dün" }
        now += 24 * 60 * 60_000L // Timers stand still while the device sleeps.
        feed("Bugün")
        model.onVisible()
        await("today", timeoutMs = 65_000, stepMs = 100) { ui("a").now == "Bugün" }
    }

    @Test
    fun connectionReturns_fetchesWhatTheStartMissed() {
        connectivity.value = Connectivity.OFFLINE
        start(remote = null) // A TV box is often faster than its Wi-Fi.
        remoteConfig = config()
        // Some networks never pass Android's own check, but work.
        connectivity.value = Connectivity.UNVERIFIED
        await("remote list") { shown() == listOf("a", "c") }
    }

    @Test
    fun failedChannel_getsNewAddressesWithoutTheUser() {
        start(config().replace("/a.m3u8", "/moved.m3u8"))
        now += 10 * 60_000
        server.audio("a")
        remoteConfig = config()
        model.play("a")
        awaitPlaying("a")
    }

    @Test
    fun brokenEpgDatabase_neverHidesTheChannels() {
        database.openHelper.writableDatabase.execSQL("DROP TABLE programs")
        start()
        assertEquals(listOf("a", "c"), shown())
    }

    // ------------------------------------------------------------ Playback

    @Test
    fun play_usesTheVisibleCategoryAndRemembersTheChannel() {
        server.audio("a")
        server.audio("b")
        start()
        model.selectCategory("ulusal")
        await("national") { shown() == listOf("a", "b") }
        model.play("a")
        awaitPlaying("a")
        assertEquals(listOf("a", "b"), model.player.value.playlist.map { it.id })
        assertTrue(model.player.value.channel!!.isFavorite)
        await("last watched") { stored().lastWatchedChannelId == "a" }

        model.next()
        awaitPlaying("b")
        model.next() // Wraps around.
        awaitPlaying("a")
        model.previous()
        awaitPlaying("b")
        model.zapTo("a")
        awaitPlaying("a")

        model.toggleFavorite("a")
        await("favorite removed while playing") { !model.player.value.channel!!.isFavorite }
        assertEquals("playback goes on", "a", (model.player.value.playback as PlaybackState.Playing).channel.id)

        model.stopPlayback()
        await("stopped") { model.player.value.playback == PlaybackState.Idle }
        assertNull(model.player.value.channel)
    }

    @Test
    fun play_singleFavorite_canStillZapThroughEverything() {
        start()
        model.toggleFavorite("c")
        await("one favorite") { shown() == listOf("a") }
        model.play("a")
        await("playlist") { model.player.value.playlist.size == 4 }
    }

    @Test
    fun failedChannel_offersRetryAndNext() {
        server.status("/a.m3u8", 404)
        server.audio("c")
        start()
        model.play("a")
        await("failed") { model.player.value.playback is PlaybackState.Failed }
        val failed = model.player.value.playback as PlaybackState.Failed
        assertEquals(FailureReason.ALL_STREAMS_FAILED, failed.reason)
        assertEquals("Kanal A", model.player.value.channel?.name)
        assertEquals("remembered although it does not play", "a", stored().lastWatchedChannelId)

        model.perform(PlaybackAction.NEXT_CHANNEL)
        awaitPlaying("c")
        server.audio("a")
        model.previous()
        awaitPlaying("a")
    }

    @Test
    fun failedChannel_retryPlaysOnceTheStreamIsBack() {
        server.status("/a.m3u8", 503)
        start()
        val seen = mutableListOf<PlaybackState>()
        scope.launch { model.player.collect { seen += it.playback } }
        model.play("a")
        await("failed") { model.player.value.playback is PlaybackState.Failed }
        server.audio("a")
        model.perform(PlaybackAction.RETRY)
        awaitPlaying("a")
        assertTrue("shows progress first", seen.any { it is PlaybackState.Connecting })
    }

    @Test
    fun lostAudioFocus_pausesUntilResumed() {
        server.audio("a")
        start()
        model.play("a")
        awaitPlaying("a")
        shadowOf(app.getSystemService(AudioManager::class.java)).lastAudioFocusRequest
            .listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        await("paused") { model.player.value.playback is PlaybackState.Paused }
        assertEquals(listOf(PlaybackAction.RESUME), model.player.value.playback.actions)
        model.perform(PlaybackAction.RESUME)
        awaitPlaying("a")
    }

    // ------------------------------------------------------------ TV start

    @Test
    fun tvStart_firstRunPlaysTheFirstFavorite() {
        server.audio("a")
        start(isTelevision = true)
        model.resumeLastChannel()
        awaitPlaying("a")
        assertEquals(listOf("a", "c"), model.player.value.playlist.map { it.id })
        assertEquals(PlaybackMode.TV, controller.mode)
    }

    @Test
    fun tvStart_returnsToTheExactChannelAndItsList() {
        for (id in listOf("a", "b", "c", "d")) server.audio(id)
        start(isTelevision = true)
        model.selectCategory("haber")
        await("news") { shown() == listOf("c", "d") }
        model.play("c")
        model.next()
        // Saved at once, not only when the picture is there.
        await("d saved") { stored().lastWatchedChannelId == "d" }
        controller.stop()

        start(isTelevision = true)
        model.resumeLastChannel()
        awaitPlaying("d")
        assertEquals(listOf("c", "d"), model.player.value.playlist.map { it.id })
        assertEquals("haber", model.home.value.selectedCategoryId)

        model.resumeLastChannel() // E.g. a recreated activity: nothing to do.
        assertEquals("d", controller.state.value.channel?.id)

        // Touch mode stops playback; coming back starts it again.
        model.stopPlayback()
        model.resumeLastChannel()
        awaitPlaying("d")
    }

    @Test
    fun tvStart_waitsForAnExternalChannel() {
        server.audio("a")
        val stream = server.audio("ext")
        val list = server.text("/list.m3u", "#EXTM3U\n#EXTINF:-1,Dış 1\n$stream")
        start(isTelevision = true)
        model.saveExternalM3uUrl(list)
        model.setExternalM3uEnabled(true)
        await("loaded") { model.settings.value.externalStatus == ExternalStatus.Loaded(1) }
        model.selectCategory("harici")
        await("shown") { model.home.value.channels.singleOrNull()?.name == "Dış 1" }
        val id = shown().single()
        model.play(id)
        await("saved") { stored().lastWatchedChannelId == id }
        controller.stop()

        start(isTelevision = true)
        model.resumeLastChannel()
        awaitPlaying(id)

        // Switched off meanwhile: the first favorite instead.
        controller.stop()
        model.setExternalM3uEnabled(false)
        await("off") { !stored().externalM3uEnabled }
        start(isTelevision = true)
        model.resumeLastChannel()
        awaitPlaying("a")
    }

    @Test
    fun tvStart_recoversWhenTheRealListReplacesPlaceholders() {
        server.audio("a")
        // The same channels without addresses, as bundled with the app.
        start(config().replace(Regex("\"url\":\"[^\"]*\""), "\"url\":\"\""), isTelevision = true)
        model.resumeLastChannel()
        await("failed") { model.player.value.playback is PlaybackState.Failed }
        remoteConfig = config()
        model.refreshChannels()
        awaitPlaying("a")
    }

    @Test
    fun drawer_opensOnTheTabOfTheChannelOnAir() {
        start(isTelevision = true)
        model.selectCategory("ulusal")
        await("national") { shown() == listOf("a", "b") }
        model.play("b")
        model.selectCategory("haber") // Browsing without choosing anything.
        await("news") { shown() == listOf("c", "d") }
        model.selectPlayingCategory()
        await("back to b") { shown() == listOf("a", "b") }

        model.selectCategory("ulusal")
        model.play("a")
        model.selectPlayingCategory()
        assertEquals("a tab that has the channel stays", "ulusal", model.home.value.selectedCategoryId)
    }

    // ------------------------------------------------------------ Settings

    @Test
    fun refresh_reportsSuccessAndFailure() {
        start()
        remoteConfig = config().replace("Kanal A", "Yeni Ad")
        configGate = CountDownLatch(1)
        model.refreshChannels()
        await("running") { model.settings.value.refreshStatus == RefreshStatus.RUNNING }
        configGate.countDown()
        await("updated") { model.settings.value.refreshStatus == RefreshStatus.UPDATED }
        await("renamed") { ui("a").name == "Yeni Ad" }

        remoteConfig = null
        model.refreshChannels()
        await("failed") { model.settings.value.refreshStatus == RefreshStatus.FAILED }
        assertEquals("the last good list stays", "Yeni Ad", ui("a").name)

        model.onSettingsClosed()
        await("cleared") { model.settings.value.refreshStatus == RefreshStatus.NONE }
    }

    @Test
    fun remoteUrl_mustBeHttps() {
        start()
        val saved = model.settings.value.remoteConfigUrl
        model.saveRemoteConfigUrl("http://example.com/channels.json")
        await("rejected") { model.settings.value.remoteUrlRejected }
        assertEquals(saved, stored().remoteConfigUrl)

        val other = configServer.url("/other.json").toString()
        model.saveRemoteConfigUrl(other)
        await("accepted and fetched") { model.settings.value.refreshStatus == RefreshStatus.UPDATED }
        assertEquals(other, model.settings.value.remoteConfigUrl)
        assertTrue(!model.settings.value.remoteUrlRejected)
    }

    @Test
    fun externalCategory_existsOnlyWhileEnabledAndFilled() {
        val url = server.text("/list.m3u", "#EXTM3U\n#EXTINF:-1,Dış 1\nhttp://h/1\n#EXTINF:-1,Dış 2\nhttp://h/2")
        start()
        model.saveExternalM3uUrl("not a url")
        await("rejected") { model.settings.value.externalUrlRejected }
        model.saveExternalM3uUrl(url)
        await("saved") { model.settings.value.externalM3uUrl == url }
        assertEquals("still off", ExternalStatus.Off, model.settings.value.externalStatus)

        model.setExternalM3uEnabled(true)
        await("loaded") { model.settings.value.externalStatus == ExternalStatus.Loaded(2) }
        await("chip") { model.home.value.categories.last() == CategoryUi("harici", "Harici") }
        model.selectCategory("harici")
        await("external channels") { model.home.value.channels.map { it.name } == listOf("Dış 1", "Dış 2") }

        model.setExternalM3uEnabled(false)
        await("chip gone, favorites shown") {
            model.home.value.selectedCategoryId == "favoriler" && shown() == listOf("a", "c")
        }
        assertEquals(listOf("favoriler", "ulusal", "haber"), model.home.value.categories.map { it.id })

        model.saveExternalM3uUrl(server.status("/gone.m3u", 404))
        model.setExternalM3uEnabled(true)
        await("failure reported") { model.settings.value.externalStatus == ExternalStatus.Failed }
        assertEquals(3, model.home.value.categories.size)
    }

    @Test
    fun reset_restoresSettingsButKeepsFavorites() {
        start()
        model.toggleFavorite("b")
        model.setThemeMode(ThemeMode.DARK)
        model.setQuality(VideoQuality.P360)
        await("changed") {
            shown() == listOf("a", "b", "c") && model.app.value!!.themeMode == ThemeMode.DARK &&
                stored().touchQuality == VideoQuality.P360
        }
        // The default URL is the real one, which a test must not contact.
        client.dispatcher.executorService.shutdown()
        model.resetSettings()
        await("reset") { model.app.value!!.themeMode == ThemeMode.SYSTEM }
        assertEquals(ChannelRepository.DEFAULT_REMOTE_URL, stored().remoteConfigUrl)
        assertEquals(VideoQuality.AUTO, stored().touchQuality)
        assertEquals(listOf("a", "b", "c"), shown())
    }

    // ------------------------------------------------------------- Helpers

    /** Creates a view model as a fresh start of the app would. */
    private fun start(remote: String? = config(), isTelevision: Boolean = false) {
        viewModels.clear()
        remoteConfig = remote
        val remoteUrl = configServer.url("/channels.json").toString()
        scope.launch {
            if (stored().remoteConfigUrl == ChannelRepository.DEFAULT_REMOTE_URL) {
                preferences.setRemoteConfigUrl(remoteUrl)
            }
        }
        await("test URL stored") { stored().remoteConfigUrl == remoteUrl }

        model = MainViewModel(
            channelRepository = ChannelRepository(
                httpClient = { client },
                directory = File(folder.root, "channels"),
                remoteUrl = { preferences.preferences.first().remoteConfigUrl },
                openBundled = { BUNDLED.byteInputStream() },
            ),
            externalPlaylist = ExternalPlaylistRepository(
                { client }, File(folder.root, "m3u"),
                activeUrl = { preferences.preferences.first().activeM3uUrl },
            ),
            epgRepository = EpgRepository({ client }, database, folder.newFolder(), clock = { now }),
            preferences = preferences,
            controller = controller,
            isTelevision = isTelevision,
            externalCategoryName = "Harici",
            connectivity = connectivity,
            touchPolicy = touchPolicy,
            clock = { now },
            // Virtual time, so that the minute ticker does not take a minute.
            computeDispatcher = Dispatchers.Main,
        )
        viewModels.put("main", model)
        for (flow in listOf(model.home, model.player, model.settings)) scope.launch { flow.collect { } }
        // The bundled list is shown first and has other channel ids.
        await("list") { model.home.value.channels.any { (it.id == "bundled") == (remote == null) } }
    }

    private fun config(epgUrl: String? = null) = """
        {"version":1,"updatedAt":"2026-01-01T00:00:00Z","epgUrl":${epgUrl?.let { "\"$it\"" }},
         "categories":[{"id":"ulusal","name":"Ulusal","order":1},{"id":"haber","name":"Haber","order":2}],
         "channels":[
          ${channel("a", "ulusal", """"epgId":" epg.a ","isDefaultFavorite":true,""")},
          ${channel("b", "ulusal")},
          ${channel("c", "haber", """"epgId":"epg.c","isDefaultFavorite":true,""")},
          ${channel("d", "haber")}]}
    """.trimIndent()

    private fun channel(id: String, category: String, extra: String = "") =
        """{"id":"$id","name":"Kanal ${id.uppercase()}","categoryId":"$category",$extra
            "order":${id[0] - 'a'},"streams":[{"url":"${server.url("/$id.m3u8")}"}]}"""

    private fun program(channel: String, fromHour: Int, toHour: Int, title: String): String {
        fun time(hour: Int) = FORMAT.format(Instant.ofEpochMilli(now + hour * 3_600_000L).atOffset(ZoneOffset.UTC))
        return """<programme start="${time(fromHour)}" stop="${time(toHour)}" channel="$channel">
            <title>$title</title></programme>"""
    }

    private fun shown() = model.home.value.channels.map { it.id }

    private fun ui(id: String) = model.home.value.channels.first { it.id == id }

    /** What is on disk now, not what a view model believes. */
    private fun stored(): UserPreferences = runBlocking { preferences.preferences.first() }

    private fun <T> latest(read: () -> T): T {
        shadowOf(Looper.getMainLooper()).idle()
        return read()
    }

    private fun awaitPlaying(id: String) = await("$id plays") {
        (model.player.value.playback as? PlaybackState.Playing)?.channel?.id == id &&
            model.player.value.channel?.id == id
    }

    private fun await(what: String, timeoutMs: Long = 60_000, stepMs: Long = 20, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (!condition()) {
            if (SystemClock.elapsedRealtime() > deadline) {
                val state = if (::model.isInitialized) "${model.home.value} ${model.player.value.playback}" else ""
                throw AssertionError("Not reached: $what; $state")
            }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(stepMs))
            Thread.sleep(2)
        }
    }

    private companion object {
        /** Not the real one: its addresses must not be contacted by a test. */
        const val BUNDLED = """{"version":1,"categories":[{"id":"ulusal","name":"Ulusal"}],
            "channels":[{"id":"bundled","name":"Paket","categoryId":"ulusal","isDefaultFavorite":true}]}"""

        val FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z")
    }
}
