package com.orderafk.sadetv.data.epg

import androidx.room.Room
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class EpgRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val start = Instant.parse("2026-12-21T12:00:00Z").toEpochMilli()
    private var now = start
    private lateinit var database: EpgDatabase
    private lateinit var repository: EpgRepository
    private lateinit var url: String

    @Before
    fun setUp() {
        server.start()
        url = server.url("/epg.xml.gz").toString()
        database = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            EpgDatabase::class.java,
        ).build()
        repository = EpgRepository(::OkHttpClient, database, folder.root, clock = { now })
    }

    @After
    fun tearDown() {
        database.close()
        server.shutdown()
    }

    @Test
    fun refresh_storesWindowAndServesNowAndNext() = runBlocking {
        enqueue(program("a", 0, 1, "Now"), program("a", 1, 2, "Next"), program("a", 2, 3, "Later"),
            program("a", 25, 26, "Tomorrow"), program("b", 0, 1, "Inactive"))
        assertEquals(EpgRefreshResult.REFRESHED, refresh())
        assertEquals(listOf("Now", "Next", "Later"), titles())
        assertEquals(mapOf("a" to NowAndNext("Now", "Next")), repository.observeNowAndNext(now).first())
        assertEquals("temp file removed", 0, folder.root.listFiles()!!.size)
    }

    @Test
    fun nowAndNext_handlesGapsAndChannelsIndependently() = runBlocking {
        enqueue(
            program("a", 0, 1, "A now"), program("a", 1, 2, "A next"),
            program("b", 1, 2, "B next"), program("b", 2, 3, "B later"),
            program("c", 0, 5, "C now"),
        )
        refresh(setOf("a", "b", "c"))
        assertEquals(
            mapOf(
                "a" to NowAndNext("A now", "A next"),
                "b" to NowAndNext(null, "B next"),
                "c" to NowAndNext("C now", null),
            ),
            repository.observeNowAndNext(now).first(),
        )
        assertEquals("A next", repository.observeNowAndNext(now + HOUR).first()["a"]?.now)
    }

    @Test
    fun expiredPrograms_arePrunedEvenWhenThrottledOrUnconfigured() = runBlocking {
        enqueue(program("a", 0, 1, "First"), program("a", 1, 2, "Second"), program("a", 2, 3, "Third"))
        refresh()

        now = start + HOUR // "First" ends exactly now
        assertEquals(EpgRefreshResult.STILL_FRESH, refresh())
        assertEquals(listOf("Second", "Third"), titles())

        now = start + 2 * HOUR
        assertEquals(EpgRefreshResult.NOT_CONFIGURED, repository.refreshIfNeeded(" ", setOf("a")))
        assertEquals(listOf("Third"), titles())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun throttle_lasts12HoursAndResetsOnChangeOrClockJump() = runBlocking {
        repeat(4) { enqueue(program("a", 0, 48, "Show")) }
        assertEquals(EpgRefreshResult.REFRESHED, refresh())

        now = start + 12 * HOUR - 1
        assertEquals(EpgRefreshResult.STILL_FRESH, refresh())
        now = start + 12 * HOUR
        assertEquals(EpgRefreshResult.REFRESHED, refresh())

        // A newly enabled playlist brings new ids that need data right away.
        assertEquals(EpgRefreshResult.REFRESHED, refresh(setOf("a", "b")))

        now = start // TV boxes may boot with a wrong clock and correct it later.
        assertEquals(EpgRefreshResult.REFRESHED, refresh(setOf("a", "b")))
        assertEquals(4, server.requestCount)
    }

    @Test
    fun failures_keepOldDataAndRetryNextTime() = runBlocking {
        enqueue(program("a", 0, 24, "Old"))
        refresh()
        now = start + 13 * HOUR

        // Enough valid programs to flush batches before the feed breaks off.
        val partial = (0 until 500).joinToString("") { program("a", 13, 14 + it, "New $it") }
        val failures = listOf(
            MockResponse().setResponseCode(404),
            MockResponse().setBody("<html><body>down</body></html>"),
            MockResponse().setBody("<tv>$partial<programme"),
            MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
                .setBody("<tv>$partial</tv>"),
        )
        failures.forEachIndexed { index, response ->
            server.enqueue(response)
            assertEquals("case $index", EpgRefreshResult.FAILED, refresh())
            assertEquals("case $index", listOf("Old"), titles())
        }
        assertEquals(EpgRefreshResult.FAILED, repository.refreshIfNeeded("not a url", setOf("a")))

        enqueue(program("a", 13, 14, "New"))
        assertEquals(EpgRefreshResult.REFRESHED, refresh())
        assertEquals(listOf("New"), titles())
    }

    @Test
    fun feedWithoutMatches_keepsOldDataAndIsThrottled() = runBlocking {
        enqueue(program("a", 0, 24, "Old"))
        refresh()
        now = start + 13 * HOUR

        enqueue(program("zzz", 13, 14, "Unrelated"))
        assertEquals(EpgRefreshResult.NO_MATCHES, refresh())
        assertEquals(EpgRefreshResult.STILL_FRESH, refresh())
        assertEquals(listOf("Old"), titles())
    }

    @Test
    fun noActiveIds_skipsTheDownload() = runBlocking {
        assertEquals(EpgRefreshResult.NOT_CONFIGURED, refresh(emptySet()))
        assertTrue(server.requestCount == 0)
    }

    private suspend fun refresh(ids: Set<String> = setOf("a")) = repository.refreshIfNeeded(url, ids)

    private suspend fun titles() = database.epgDao().getAll().map { it.title }

    private fun enqueue(vararg programs: String) =
        server.enqueue(MockResponse().setBody("<tv>${programs.joinToString("")}</tv>"))

    /** Hours are relative to [start]. */
    private fun program(channel: String, from: Int, to: Int, title: String) =
        """<programme start="${time(from)}" stop="${time(to)}" channel="$channel"><title>$title</title></programme>"""

    private fun time(hours: Int) = DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z")
        .withZone(ZoneOffset.UTC)
        .format(Instant.ofEpochMilli(start + hours * HOUR))

    private companion object {
        const val HOUR = 3_600_000L
    }
}
