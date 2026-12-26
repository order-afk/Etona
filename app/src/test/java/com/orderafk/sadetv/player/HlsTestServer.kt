package com.orderafk.sadetv.player

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer

/** Serves tiny but valid HLS streams, plus every kind of broken one. */
internal class HlsTestServer {
    private val server = MockWebServer()
    private val routes = ConcurrentHashMap<String, () -> MockResponse>()
    val requests = CopyOnWriteArrayList<RecordedRequest>()
    private val requestLock = ReentrantLock()
    private val requestArrived = requestLock.newCondition()

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requestLock.withLock {
                    requests += request
                    requestArrived.signalAll()
                }
                return routes[request.requestUrl!!.encodedPath]?.invoke()
                    ?: MockResponse().setResponseCode(404)
            }
        }
        server.start()
    }

    fun close() = server.shutdown()

    fun paths(): List<String> = requests.map { it.requestUrl!!.encodedPath }

    /**
     * Blocks in real time until [path] has been requested. The virtual time of the
     * player stands still meanwhile, so none of its timers run out.
     */
    fun awaitRequest(path: String, timeoutMs: Long = 10_000) = requestLock.withLock {
        var left = TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        while (path !in paths()) {
            if (left <= 0) throw AssertionError("Not requested within $timeoutMs ms: $path; requests=${paths()}")
            left = requestArrived.awaitNanos(left)
        }
    }

    fun url(path: String) = server.url(path).toString()

    fun status(path: String, code: Int): String = route(path) { MockResponse().setResponseCode(code) }

    fun text(path: String, body: String): String = route(path) { MockResponse().setBody(body) }

    /** Answers the first [times] requests for an existing [path] with [code]. */
    fun failFirst(path: String, times: Int, code: Int): String {
        val healthy = routes.getValue(path)
        val left = AtomicInteger(times)
        return route(path) { if (left.getAndDecrement() > 0) MockResponse().setResponseCode(code) else healthy() }
    }

    /** Accepts the connection but never answers. */
    fun hanging(path: String): String =
        route(path) { MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE) }

    /** Audio stream of 4-second segments; those from [brokenFrom] on use [broken]. */
    fun audio(
        name: String,
        segments: Int = 60,
        brokenFrom: Int = segments,
        broken: () -> MockResponse = { MockResponse().setResponseCode(404) },
    ): String {
        repeat(segments) { index ->
            route("/$name/$index.aac") {
                if (index < brokenFrom) {
                    MockResponse().setBody(Buffer().write(AAC_SEGMENT))
                } else {
                    broken()
                }
            }
        }
        val entries = (0 until segments).joinToString("\n") { "#EXTINF:4.0,\n/$name/$it.aac" }
        return text(
            "/$name.m3u8",
            "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:4\n#EXT-X-MEDIA-SEQUENCE:0\n" +
                "$entries\n#EXT-X-ENDLIST\n",
        )
    }

    /** Live window of the segments of an [audio] stream. Call again to let time pass. */
    fun live(name: String, segments: IntRange): String {
        val entries = segments.joinToString("\n") { "#EXTINF:4.0,\n/$name/$it.aac" }
        return text(
            "/$name.m3u8",
            "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:4\n#EXT-X-MEDIA-SEQUENCE:${segments.first}\n$entries\n",
        )
    }

    /** Multi-variant H.264 stream; each rung's playlist is `/<name>/<height>.m3u8`. */
    fun video(name: String, vararg heights: Int): String {
        val variants = heights.joinToString("\n") { height ->
            text(
                "/$name/$height.m3u8",
                "#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXTINF:4.0,\n/$name/$height.ts\n#EXT-X-ENDLIST\n",
            )
            hanging("/$name/$height.ts")
            "#EXT-X-STREAM-INF:BANDWIDTH=${height * 1000},CODECS=\"avc1.64001f\"," +
                "RESOLUTION=${height * 16 / 9}x$height\n/$name/$height.m3u8"
        }
        return text("/$name.m3u8", "#EXTM3U\n$variants\n")
    }

    /** Multi-variant video whose master playlist omits RESOLUTION, as some broadcasters do. */
    fun undeclaredVideo(name: String, vararg bitrates: Int): String {
        val variants = bitrates.joinToString("\n") { bitrate ->
            text(
                "/$name/$bitrate.m3u8",
                "#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXTINF:4.0,\n/$name/$bitrate.ts\n#EXT-X-ENDLIST\n",
            )
            hanging("/$name/$bitrate.ts")
            "#EXT-X-STREAM-INF:BANDWIDTH=$bitrate,CODECS=\"avc1.64001f\"\n/$name/$bitrate.m3u8"
        }
        return text("/$name.m3u8", "#EXTM3U\n$variants\n")
    }

    private fun route(path: String, response: () -> MockResponse): String {
        routes[path] = response
        return url(path)
    }

    private companion object {
        /** 172 ADTS frames of 1024 samples at 44.1 kHz: 4 seconds. The payload is never decoded. */
        val AAC_SEGMENT: ByteArray = run {
            val payload = byteArrayOf(0x21, 0x10, 0x04, 0x60, 0x8c.toByte(), 0x1c)
            val size = payload.size + 7
            val frame = byteArrayOf(
                0xff.toByte(), 0xf1.toByte(), 0x50, (0x80 or (size shr 11)).toByte(),
                (size shr 3).toByte(), (((size and 7) shl 5) or 0x1f).toByte(), 0xfc.toByte(),
            ) + payload
            ByteArray(frame.size * 172) { frame[it % frame.size] }
        }
    }
}
