package com.orderafk.sadetv.data

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.orderafk.sadetv.data.channels.ChannelRepository
import com.orderafk.sadetv.data.epg.EpgDatabase
import com.orderafk.sadetv.data.epg.EpgRepository
import com.orderafk.sadetv.data.m3u.ExternalPlaylistRepository
import com.orderafk.sadetv.data.settings.UserPreferencesRepository
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient

/** Process-wide data layer singletons, created on first use. */
class DataContainer(context: Context) {
    private val appContext = context.applicationContext

    /**
     * Shared so all features reuse one connection pool and thread pool. Setting
     * up TLS is slow on old devices, so nothing asks for it on the main thread
     * during the start; hence the getters below instead of the client itself.
     */
    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    val userPreferences: UserPreferencesRepository by lazy {
        UserPreferencesRepository(
            PreferenceDataStoreFactory.create(
                corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
                produceFile = { appContext.preferencesDataStoreFile("settings") },
            ),
        )
    }

    val channels: ChannelRepository by lazy {
        ChannelRepository(
            httpClient = ::httpClient,
            directory = File(appContext.filesDir, "channels"),
            remoteUrl = { userPreferences.preferences.first().remoteConfigUrl },
            openBundled = { appContext.assets.open(BUNDLED_CHANNELS_ASSET) },
        )
    }

    val externalPlaylist: ExternalPlaylistRepository by lazy {
        ExternalPlaylistRepository(
            httpClient = ::httpClient,
            directory = File(appContext.filesDir, "m3u"),
            activeUrl = { userPreferences.preferences.first().activeM3uUrl },
        )
    }

    val epg: EpgRepository by lazy {
        EpgRepository(
            httpClient = ::httpClient,
            database = EpgDatabase.create(appContext),
            cacheDirectory = appContext.cacheDir,
        )
    }

    companion object {
        const val BUNDLED_CHANNELS_ASSET = "default_channels.json"
    }
}
