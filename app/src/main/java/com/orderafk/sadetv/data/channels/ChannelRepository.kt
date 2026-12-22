package com.orderafk.sadetv.data.channels

import com.orderafk.sadetv.data.net.moveTo
import com.orderafk.sadetv.data.net.readTextLimited
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

enum class ConfigSource { REMOTE, CACHE, BUNDLED }

data class LoadedConfig(val config: ChannelConfig, val source: ConfigSource)

/**
 * Loads `channels.json` with the fallback chain remote -> cached file ->
 * bundled asset. A failure at any step is silent; there is always a result.
 *
 * On launch, call [loadLocal] for an instant list and then [refresh].
 */
class ChannelRepository(
    httpClient: () -> OkHttpClient,
    private val directory: File,
    private val remoteUrl: suspend () -> String,
    private val openBundled: () -> InputStream,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    // An https -> http redirect must not downgrade the config download.
    private val client by lazy {
        httpClient().newBuilder()
            .followSslRedirects(false)
            .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    private val cacheFile = File(directory, "channels.json")
    private val metaFile = File(directory, "channels.meta.json")
    private val mutex = Mutex()

    private val _state = MutableStateFlow<LoadedConfig?>(null)
    val state: StateFlow<LoadedConfig?> = _state.asStateFlow()

    /** Cached file, else bundled asset. Never touches the network. */
    suspend fun loadLocal(): LoadedConfig = publish { readLocal() }

    /** Remote, else cached file, else bundled asset. */
    suspend fun refresh(): LoadedConfig = publish {
        fetchRemote()?.let { LoadedConfig(it, ConfigSource.REMOTE) } ?: readLocal()
    }

    private suspend fun publish(load: suspend () -> LoadedConfig): LoadedConfig =
        mutex.withLock {
            withContext(ioDispatcher) { load() }.also { _state.value = it }
        }

    private suspend fun readLocal(): LoadedConfig =
        readCache()?.let { LoadedConfig(it, ConfigSource.CACHE) }
            ?: LoadedConfig(
                ChannelConfigParser.parse(openBundled().use { it.readTextLimited(MAX_BYTES) }),
                ConfigSource.BUNDLED,
            )

    private fun readCache(): ChannelConfig? = try {
        if (cacheFile.isFile) ChannelConfigParser.parse(cacheFile.readText()) else null
    } catch (_: IOException) {
        null
    } catch (_: SerializationException) {
        null
    }

    private suspend fun fetchRemote(): ChannelConfig? {
        val url = remoteUrl().trim()
        val httpUrl = url.toHttpUrlOrNull()?.takeIf { it.isHttps } ?: return null
        return try {
            val request = Request.Builder().url(httpUrl)
            // Only revalidate a cached copy that is still readable.
            val cached = readCache()
            if (cached != null) {
                readMeta()?.takeIf { it.url == url }?.let { request.header("If-None-Match", it.etag) }
            }
            client.newCall(request.build()).execute().use { response ->
                when {
                    response.code == 304 -> cached
                    !response.isSuccessful -> null
                    else -> {
                        val text = response.body?.byteStream()?.readTextLimited(MAX_BYTES).orEmpty()
                        ChannelConfigParser.parse(text)
                            .also { writeCache(text, url, response.header("ETag")) }
                    }
                }
            }
        } catch (_: IOException) {
            null
        } catch (_: SerializationException) {
            null
        }
    }

    private fun readMeta(): CacheMeta? = try {
        if (metaFile.isFile) Json.decodeFromString<CacheMeta>(metaFile.readText()) else null
    } catch (_: IOException) {
        null
    } catch (_: SerializationException) {
        null
    }

    private fun writeCache(text: String, url: String, etag: String?) {
        try {
            directory.mkdirs()
            // Drop the old ETag first: a crash midway must not pair it with a new body.
            metaFile.delete()
            File(directory, "channels.json.tmp").apply { writeText(text) }.moveTo(cacheFile)
            if (etag != null) metaFile.writeText(Json.encodeToString(CacheMeta(url, etag)))
        } catch (_: IOException) {
            // Full disk: the freshly parsed config is still usable for this session.
        }
    }

    @Serializable
    private data class CacheMeta(val url: String, val etag: String)

    companion object {
        /** Strictly https; also enforced for this host in network_security_config.xml. */
        const val DEFAULT_REMOTE_URL =
            "https://raw.githubusercontent.com/order-afk/sade-tv-data/main/channels.json"

        private const val CALL_TIMEOUT_SECONDS = 10L
        private const val MAX_BYTES = 2L * 1024 * 1024
    }
}
