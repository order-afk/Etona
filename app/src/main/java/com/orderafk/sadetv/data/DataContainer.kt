package com.orderafk.sadetv.data

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.orderafk.sadetv.R
import com.orderafk.sadetv.data.channels.Channel
import com.orderafk.sadetv.data.channels.ChannelConfig
import com.orderafk.sadetv.data.channels.ChannelRepository
import com.orderafk.sadetv.data.channels.withExternalChannels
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

    /** Shared so all features reuse one connection pool and thread pool. */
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
            client = httpClient,
            directory = File(appContext.filesDir, "channels"),
            remoteUrl = { userPreferences.preferences.first().remoteConfigUrl },
            openBundled = { appContext.assets.open(BUNDLED_CHANNELS_ASSET) },
        )
    }

    val externalPlaylist: ExternalPlaylistRepository by lazy {
        ExternalPlaylistRepository(
            client = httpClient,
            directory = File(appContext.filesDir, "m3u"),
            activeUrl = { userPreferences.preferences.first().activeM3uUrl },
        )
    }

    val epg: EpgRepository by lazy {
        EpgRepository(
            client = httpClient,
            database = EpgDatabase.create(appContext),
            cacheDirectory = appContext.cacheDir,
        )
    }

    /** Built-in channels plus [external] ones under the separate "Harici" category. */
    fun mergeExternal(config: ChannelConfig, external: List<Channel>): ChannelConfig =
        config.withExternalChannels(external, appContext.getString(R.string.category_external))

    companion object {
        const val BUNDLED_CHANNELS_ASSET = "default_channels.json"
    }
}
