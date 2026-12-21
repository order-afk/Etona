package com.orderafk.sadetv.data.net

import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Streams [url] into [target] in small chunks. Must run on an IO dispatcher.
 *
 * @throws IOException on an invalid URL, a non-2xx status, a transport error,
 *   or a body larger than [maxBytes].
 */
internal suspend fun OkHttpClient.downloadTo(url: String, target: File, maxBytes: Long) {
    val httpUrl = url.toHttpUrlOrNull() ?: throw IOException("Invalid URL")
    newCall(Request.Builder().url(httpUrl).build()).execute().use { response ->
        if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
        val body = response.body ?: throw IOException("Empty body")
        target.parentFile?.mkdirs()
        target.outputStream().use { out -> body.byteStream().copyLimited(maxBytes, out::write) }
    }
}

/** Reads at most [maxBytes] as UTF-8 text; larger input is an [IOException]. */
internal suspend fun InputStream.readTextLimited(maxBytes: Long): String {
    val buffer = java.io.ByteArrayOutputStream()
    copyLimited(maxBytes, buffer::write)
    return String(buffer.toByteArray(), Charsets.UTF_8)
}

private suspend fun InputStream.copyLimited(
    maxBytes: Long,
    write: (ByteArray, Int, Int) -> Unit,
) {
    val chunk = ByteArray(16 * 1024)
    var total = 0L
    while (true) {
        currentCoroutineContext().ensureActive()
        val read = read(chunk)
        if (read < 0) return
        total += read
        if (total > maxBytes) throw IOException("Response exceeds $maxBytes bytes")
        write(chunk, 0, read)
    }
}

/** Replaces [target] with this file in one step, so readers never see a partial file. */
internal fun File.moveTo(target: File) {
    if (!renameTo(target)) {
        delete()
        throw IOException("Could not replace ${target.name}")
    }
}
