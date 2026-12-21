package com.orderafk.sadetv.data.epg

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "programs",
    primaryKeys = ["epgId", "startMillis"],
    indices = [Index("stopMillis")],
)
data class EpgProgram(
    val epgId: String,
    val startMillis: Long,
    val stopMillis: Long,
    val title: String,
)

/** Single row that drives the refresh throttle. */
@Entity(tableName = "refresh_state")
data class EpgRefreshState(
    val refreshedAtMillis: Long,
    /** Identifies the feed URL + channel set; a change bypasses the throttle. */
    val fingerprint: String,
    @PrimaryKey val id: Int = 0,
)

@Dao
interface EpgDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(programs: List<EpgProgram>)

    @Query("DELETE FROM programs")
    suspend fun deleteAll()

    @Query("DELETE FROM programs WHERE stopMillis <= :nowMillis")
    suspend fun deleteExpired(nowMillis: Long): Int

    @Query("SELECT * FROM programs ORDER BY epgId, startMillis")
    suspend fun getAll(): List<EpgProgram>

    /** Programs on air at [nowMillis] across all channels (channel grid). */
    @Query("SELECT * FROM programs WHERE startMillis <= :nowMillis AND stopMillis > :nowMillis")
    fun observeOnAir(nowMillis: Long): Flow<List<EpgProgram>>

    /** The current program (if any) and the following ones of one channel. */
    @Query(
        "SELECT * FROM programs WHERE epgId = :epgId AND stopMillis > :nowMillis " +
            "ORDER BY startMillis LIMIT :limit",
    )
    fun observeUpcoming(epgId: String, nowMillis: Long, limit: Int): Flow<List<EpgProgram>>

    @Query("SELECT * FROM refresh_state WHERE id = 0")
    suspend fun getRefreshState(): EpgRefreshState?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setRefreshState(state: EpgRefreshState)
}

@Database(entities = [EpgProgram::class, EpgRefreshState::class], version = 1)
abstract class EpgDatabase : RoomDatabase() {
    abstract fun epgDao(): EpgDao

    companion object {
        fun create(context: Context): EpgDatabase =
            Room.databaseBuilder(context, EpgDatabase::class.java, "epg.db")
                // Room picks TRUNCATE on low-RAM devices, where a refresh would block UI reads.
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                // Pure cache: losing it on a schema change is fine.
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
