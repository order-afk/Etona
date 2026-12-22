package com.orderafk.sadetv.data.epg

import androidx.room.withTransaction
import com.orderafk.sadetv.data.net.downloadTo
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

enum class EpgRefreshResult {
    /** New data stored. */
    REFRESHED,

    /** Last refresh is under 12 hours old; nothing downloaded. */
    STILL_FRESH,

    /** No feed URL or no channel with an EPG id. */
    NOT_CONFIGURED,

    /** Valid feed without any program for our channels; old data kept. */
    NO_MATCHES,

    /** Network, parse or storage failure; old data kept, next call retries. */
    FAILED,
}

/** Program titles; null where the feed has a gap. */
data class NowAndNext(val now: String?, val next: String?)

/** Keeps the next 24 hours of program data for active channels in Room. */
class EpgRepository(
    httpClient: () -> OkHttpClient,
    private val database: EpgDatabase,
    private val cacheDirectory: File,
    private val parser: XmltvParser = XmltvParser(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val client by lazy { httpClient().newBuilder().callTimeout(CALL_TIMEOUT_MINUTES, TimeUnit.MINUTES).build() }
    private val dao = database.epgDao()
    private val mutex = Mutex()

    /** Current and next program per EPG id at [nowMillis]. */
    fun observeNowAndNext(nowMillis: Long): Flow<Map<String, NowAndNext>> =
        dao.observeNowAndNext(nowMillis).map { programs ->
            programs.groupBy { it.epgId }.mapValues { (_, list) ->
                NowAndNext(
                    now = list.firstOrNull { it.startMillis <= nowMillis }?.title,
                    next = list.firstOrNull { it.startMillis > nowMillis }?.title,
                )
            }
        }

    /**
     * Prunes expired programs, then refreshes at most once every 12 hours.
     * Never throws (except for cancellation): EPG is optional.
     */
    suspend fun refreshIfNeeded(epgUrl: String?, activeIds: Set<String>): EpgRefreshResult =
        mutex.withLock {
            try {
                withContext(ioDispatcher) { refresh(epgUrl?.trim().orEmpty(), activeIds) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Deliberately broad: feeds are third-party input and XML parsers
                // and SQLite throw various runtime exceptions.
                EpgRefreshResult.FAILED
            }
        }

    private suspend fun refresh(url: String, activeIds: Set<String>): EpgRefreshResult {
        val now = clock()
        dao.deleteExpired(now)
        if (url.isEmpty() || activeIds.isEmpty()) return EpgRefreshResult.NOT_CONFIGURED

        val state = EpgRefreshState(now, fingerprint = "$url#${activeIds.sorted().hashCode()}")
        val previous = dao.getRefreshState()
        if (previous != null && previous.fingerprint == state.fingerprint) {
            // A negative age means the clock was wrong back then: refresh.
            val age = now - previous.refreshedAtMillis
            if (age in 0 until REFRESH_INTERVAL_MILLIS) return EpgRefreshResult.STILL_FRESH
        }

        // Download to disk first: constant RAM, and a dropped connection never
        // reaches the database or holds a transaction open.
        val temp = File(cacheDirectory, "epg-download.tmp")
        try {
            client.downloadTo(url, temp, MAX_DOWNLOAD_BYTES)
            val stored = replacePrograms(temp, activeIds, now, state)
            if (stored) return EpgRefreshResult.REFRESHED
            // Throttle this too, or every launch would download a useless feed.
            dao.setRefreshState(state)
            return EpgRefreshResult.NO_MATCHES
        } finally {
            temp.delete()
        }
    }

    /** All-or-nothing swap: a parse failure rolls back to the previous programs. */
    private suspend fun replacePrograms(
        feed: File,
        activeIds: Set<String>,
        now: Long,
        state: EpgRefreshState,
    ): Boolean = try {
        database.withTransaction {
            dao.deleteAll()
            val count = feed.inputStream().use { input ->
                parser.parse(input, activeIds, now, now + WINDOW_MILLIS, dao::insertAll)
            }
            if (count == 0) throw NoMatchesException()
            dao.setRefreshState(state)
        }
        true
    } catch (_: NoMatchesException) {
        false
    }

    private class NoMatchesException : Exception()

    companion object {
        const val WINDOW_MILLIS = 24L * 60 * 60 * 1000
        const val REFRESH_INTERVAL_MILLIS = 12L * 60 * 60 * 1000
        private const val CALL_TIMEOUT_MINUTES = 5L
        private const val MAX_DOWNLOAD_BYTES = 150L * 1024 * 1024
    }
}
