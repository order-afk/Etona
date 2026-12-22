package com.orderafk.sadetv.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.orderafk.sadetv.data.channels.Channel
import com.orderafk.sadetv.data.channels.ChannelRepository
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UserPreferencesRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    private lateinit var job: Job
    private lateinit var store: DataStore<Preferences>
    private lateinit var repository: UserPreferencesRepository

    private val channels = listOf(
        Channel("trt1", "TRT 1", "ulusal", isDefaultFavorite = true),
        Channel("atv", "ATV", "ulusal", isDefaultFavorite = true),
        Channel("ntv", "NTV", "haber"),
    )

    @Before fun setUp() = open()

    @After fun tearDown() = runBlocking { job.cancelAndJoin() }

    private fun open() {
        job = Job()
        store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) {
            File(folder.root, "settings.preferences_pb")
        }
        repository = UserPreferencesRepository(store)
    }

    private suspend fun current() = repository.preferences.first()

    @Test
    fun defaults() = runBlocking {
        assertEquals(UserPreferences(), current())
        assertEquals(ChannelRepository.DEFAULT_REMOTE_URL, current().remoteConfigUrl)
        assertNull(current().activeM3uUrl)
    }

    @Test
    fun allValues_surviveReopening() = runBlocking {
        repository.setThemeMode(ThemeMode.DARK)
        repository.setUiMode(UiMode.TV)
        repository.setLastWatchedChannel("ntv")
        repository.setRemoteConfigUrl(" https://example.com/c.json ")
        repository.setExternalM3uUrl("http://example.com/list.m3u")
        repository.setExternalM3uEnabled(true)
        repository.setTouchQuality(VideoQuality.P360)
        repository.setTvQuality(VideoQuality.P1080)
        repository.cycleAspectMode()
        repository.toggleFavorite("ntv", channels)

        job.cancelAndJoin()
        open()
        assertEquals(
            UserPreferences(
                themeMode = ThemeMode.DARK,
                uiMode = UiMode.TV,
                customFavorites = setOf("trt1", "atv", "ntv"),
                lastWatchedChannelId = "ntv",
                remoteConfigUrl = "https://example.com/c.json",
                externalM3uUrl = "http://example.com/list.m3u",
                externalM3uEnabled = true,
                touchQuality = VideoQuality.P360,
                tvQuality = VideoQuality.P1080,
                aspectMode = AspectMode.ZOOM,
            ),
            current(),
        )
    }

    @Test
    fun favorites_startFromDefaultsAndCanBeEmptied() = runBlocking {
        assertEquals(setOf("trt1", "atv"), current().favoriteIds(channels))
        repository.toggleFavorite("trt1", channels)
        assertEquals(setOf("atv"), current().favoriteIds(channels))
        repository.toggleFavorite("atv", channels)
        // An emptied list stays empty instead of reverting to the defaults.
        assertEquals(emptySet<String>(), current().favoriteIds(channels))
    }

    @Test
    fun remoteUrl_mustBeHttpsAndBlankRestoresDefault() = runBlocking {
        assertFalse(repository.setRemoteConfigUrl("http://example.com/c.json"))
        assertFalse(repository.setRemoteConfigUrl("nonsense"))
        assertEquals(ChannelRepository.DEFAULT_REMOTE_URL, current().remoteConfigUrl)
        assertTrue(repository.setRemoteConfigUrl("https://example.com/c.json"))
        assertTrue(repository.setRemoteConfigUrl(""))
        assertEquals(ChannelRepository.DEFAULT_REMOTE_URL, current().remoteConfigUrl)
    }

    @Test
    fun m3uUrl_isActiveOnlyWhileEnabled() = runBlocking {
        assertFalse(repository.setExternalM3uUrl("ftp://example.com/x"))
        repository.setExternalM3uUrl("http://example.com/x")
        assertNull(current().activeM3uUrl)
        repository.setExternalM3uEnabled(true)
        assertEquals("http://example.com/x", current().activeM3uUrl)
        repository.setExternalM3uEnabled(false)
        assertNull(current().activeM3uUrl)
        assertEquals("URL is kept while off", "http://example.com/x", current().externalM3uUrl)
    }

    @Test
    fun reset_restoresSettingsButKeepsPersonalData() = runBlocking {
        repository.setThemeMode(ThemeMode.DARK)
        repository.setExternalM3uEnabled(true)
        repository.toggleFavorite("ntv", channels)
        repository.setLastWatchedChannel("ntv")
        repository.resetSettings()
        assertEquals(
            UserPreferences(customFavorites = setOf("trt1", "atv", "ntv"), lastWatchedChannelId = "ntv"),
            current(),
        )
    }

    @Test
    fun aspectMode_cyclesAndSurvivesReopening() = runBlocking {
        assertEquals(AspectMode.FIT, current().aspectMode)
        for (expected in listOf(AspectMode.ZOOM, AspectMode.FILL, AspectMode.FIT, AspectMode.ZOOM, AspectMode.FILL)) {
            repository.cycleAspectMode()
            assertEquals(expected, current().aspectMode)
        }
        job.cancelAndJoin()
        open()
        assertEquals(AspectMode.FILL, current().aspectMode)

        store.edit { it[UserPreferencesRepository.Keys.ASPECT_MODE] = "REMOVED_MODE" }
        assertEquals(AspectMode.FIT, current().aspectMode)
        repository.cycleAspectMode()
        assertEquals(AspectMode.ZOOM, current().aspectMode)
    }

    @Test
    fun quality_outsideTheTvOptionsIsRefused_andUnknownValuesAreIgnored() = runBlocking<Unit> {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.setTvQuality(VideoQuality.P1440) }
        }
        store.edit {
            it[UserPreferencesRepository.Keys.TOUCH_QUALITY] = "P4320"
            it[UserPreferencesRepository.Keys.TV_QUALITY] = "P360"
            it[UserPreferencesRepository.Keys.THEME_MODE] = "REMOVED_MODE"
        }
        assertEquals(VideoQuality.AUTO, current().touchQuality)
        assertEquals(VideoQuality.AUTO, current().tvQuality)
        assertEquals(ThemeMode.SYSTEM, current().themeMode)
    }
}
