package com.orderafk.sadetv.data.m3u

import com.orderafk.sadetv.data.channels.Channel
import com.orderafk.sadetv.data.net.downloadTo
import com.orderafk.sadetv.data.net.moveTo
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/**
 * Optional user-supplied M3U playlist.
 *
 * @param activeUrl the playlist URL, or null while the Settings toggle is off.
 */
class ExternalPlaylistRepository(
    httpClient: () -> OkHttpClient,
    private val directory: File,
    private val activeUrl: suspend () -> String?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val client by lazy { httpClient().newBuilder().callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS).build() }
    private val mutex = Mutex()

    /**
     * Downloads the playlist, falling back to the last good copy of the *same*
     * URL. Returns an empty list when disabled or nothing is available.
     */
    suspend fun load(): List<Channel> = mutex.withLock {
        val url = activeUrl()?.trim()?.takeIf { it.isNotEmpty() } ?: return@withLock emptyList()
        withContext(ioDispatcher) {
            val cache = File(directory, "${sha256(url)}.m3u")
            fetch(url, cache) ?: readCache(cache)
        }
    }

    private suspend fun fetch(url: String, cache: File): List<Channel>? {
        val temp = File(directory, "download.tmp")
        return try {
            client.downloadTo(url, temp, MAX_BYTES)
            val channels = parse(temp)
            if (channels.isEmpty()) return null // e.g. an HTML login page: keep the good copy
            temp.moveTo(cache)
            directory.listFiles()?.forEach { if (it != cache) it.delete() }
            channels
        } catch (_: IOException) {
            null
        } finally {
            temp.delete()
        }
    }

    private fun readCache(cache: File): List<Channel> = try {
        if (cache.isFile) parse(cache) else emptyList()
    } catch (_: IOException) {
        emptyList()
    }

    private fun parse(file: File) = file.bufferedReader().use { M3uParser.parse(it) }

    private fun sha256(text: String) = MessageDigest.getInstance("SHA-256")
        .digest(text.toByteArray())
        .joinToString("") { "%02x".format(it) }

    private companion object {
        const val CALL_TIMEOUT_SECONDS = 60L
        const val MAX_BYTES = 10L * 1024 * 1024
    }
}
