package com.orderafk.sadetv.data.m3u

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ExternalPlaylistRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    private val server = MockWebServer()
    private var url: String? = null
    private val repository by lazy {
        ExternalPlaylistRepository(::OkHttpClient, folder.root, activeUrl = { url })
    }

    @Before fun setUp() = server.start()

    @After fun tearDown() = server.shutdown()

    @Test
    fun disabled_makesNoRequest() = runBlocking {
        assertEquals(emptyList<String>(), names())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun failures_useLastGoodCopyOfTheSameUrlOnly() = runBlocking {
        url = server.url("/a.m3u").toString()
        server.enqueue(MockResponse().setBody("#EXTM3U\n#EXTINF:-1,A\nhttp://h/a"))
        assertEquals(listOf("A"), names())

        server.enqueue(MockResponse().setResponseCode(503))
        assertEquals(listOf("A"), names())
        server.enqueue(MockResponse().setBody("<html>expired</html>"))
        assertEquals(listOf("A"), names())

        url = server.url("/b.m3u").toString()
        server.enqueue(MockResponse().setResponseCode(503))
        assertEquals(emptyList<String>(), names())

        url = null
        assertEquals(emptyList<String>(), names())
    }

    private suspend fun names() = repository.load().map { it.name }
}
