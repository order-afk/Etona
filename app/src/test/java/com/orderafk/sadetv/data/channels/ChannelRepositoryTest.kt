package com.orderafk.sadetv.data.channels

import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChannelRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    private val server = MockWebServer()
    private lateinit var client: OkHttpClient
    private lateinit var url: String

    @Before
    fun setUp() {
        val certificate = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val clientTls =
            HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        server.useHttps(serverTls.sslSocketFactory(), false)
        server.start()
        url = server.url("/channels.json").toString()
        client = OkHttpClient.Builder()
            .sslSocketFactory(clientTls.sslSocketFactory(), clientTls.trustManager)
            .readTimeout(500, TimeUnit.MILLISECONDS)
            .build()
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun remoteSuccess_isUsedAndCached() = runBlocking {
        server.enqueue(ok("remote"))
        repository().refresh().assertIs("remote", ConfigSource.REMOTE)

        // A new process starts from the cached copy without any request.
        repository().loadLocal().assertIs("remote", ConfigSource.CACHE)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun remoteFailures_fallBackToCache() = runBlocking {
        server.enqueue(ok("good"))
        repository().refresh()

        val failures = mapOf(
            "404" to MockResponse().setResponseCode(404),
            "500" to MockResponse().setResponseCode(500),
            "html" to MockResponse().setBody("<html>login</html>"),
            "truncated" to MockResponse().setBody(json("bad").dropLast(20)),
            "no fields" to MockResponse().setBody("{}"),
            "no channels" to MockResponse().setBody("""{"categories":[],"channels":[]}"""),
            "dropped" to MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST),
            "timeout" to MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE),
        )
        for ((name, response) in failures) {
            // Keep OkHttp's silent connection retry from consuming the next response.
            client.connectionPool.evictAll()
            server.enqueue(response)
            repository().refresh().assertIs("good", ConfigSource.CACHE, name)
        }
    }

    @Test
    fun remoteFailureWithoutCache_fallsBackToBundled() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))
        repository().refresh().assertIs("bundled", ConfigSource.BUNDLED)
    }

    @Test
    fun corruptCache_fallsBackToBundled() = runBlocking {
        File(folder.root, "channels.json").writeText("{ not json")
        server.enqueue(MockResponse().setResponseCode(500))
        repository().refresh().assertIs("bundled", ConfigSource.BUNDLED)
    }

    @Test
    fun etag_isRevalidatedAnd304UsesCachedBody() = runBlocking {
        server.enqueue(ok("v1").setHeader("ETag", "\"abc\""))
        repository().refresh()
        assertNull(server.takeRequest().getHeader("If-None-Match"))

        server.enqueue(MockResponse().setResponseCode(304))
        repository().refresh().assertIs("v1", ConfigSource.REMOTE)
        assertEquals("\"abc\"", server.takeRequest().getHeader("If-None-Match"))
    }

    @Test
    fun etag_isNotSentForAnotherUrlOrCorruptCache() = runBlocking {
        server.enqueue(ok("v1").setHeader("ETag", "\"abc\""))
        repository().refresh()
        server.takeRequest()

        server.enqueue(MockResponse().setResponseCode(404))
        repository(server.url("/other.json").toString()).refresh()
        assertNull(server.takeRequest().getHeader("If-None-Match"))

        File(folder.root, "channels.json").writeText("broken")
        server.enqueue(ok("v2"))
        repository().refresh().assertIs("v2", ConfigSource.REMOTE)
        assertNull(server.takeRequest().getHeader("If-None-Match"))
    }

    @Test
    fun cleartextOrInvalidUrl_isNeverRequested() = runBlocking {
        // A working plain-http server, so only the https rule can reject it.
        val plain = MockWebServer().apply { start() }
        try {
            plain.enqueue(ok("cleartext"))
            for (bad in listOf(plain.url("/channels.json").toString(), "not a url", "")) {
                repository(bad).refresh().assertIs("bundled", ConfigSource.BUNDLED, bad)
            }
            assertEquals(0, plain.requestCount)
        } finally {
            plain.shutdown()
        }
    }

    @Test
    fun redirectToCleartext_isNotFollowed() = runBlocking {
        val plain = MockWebServer().apply { start() }
        try {
            plain.enqueue(ok("downgraded"))
            server.enqueue(
                MockResponse().setResponseCode(302).setHeader("Location", plain.url("/x").toString()),
            )
            repository().refresh().assertIs("bundled", ConfigSource.BUNDLED)
            assertEquals(0, plain.requestCount)
        } finally {
            plain.shutdown()
        }
    }

    @Test
    fun defaultRemoteUrl_isHttps() {
        assertEquals("https://", ChannelRepository.DEFAULT_REMOTE_URL.take(8))
    }

    private fun repository(remote: String = url) = ChannelRepository(
        httpClient = { client },
        directory = folder.root,
        remoteUrl = { remote },
        openBundled = { json("bundled").byteInputStream() },
    )

    private fun LoadedConfig.assertIs(name: String, expected: ConfigSource, case: String = "") {
        assertEquals(case, expected, source)
        assertEquals(case, name, config.channels.single().name)
    }

    private fun ok(name: String) = MockResponse().setBody(json(name))

    private fun json(name: String) =
        """{"categories":[{"id":"c","name":"C"}],"channels":[{"id":"x","name":"$name","categoryId":"c"}]}"""
}
