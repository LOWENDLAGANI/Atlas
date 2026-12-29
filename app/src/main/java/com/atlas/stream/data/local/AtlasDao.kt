package com.atlas.stream.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AtlasDao {

    // ---- Watchlist ----

    @Query("SELECT * FROM watchlist ORDER BY addedAt DESC")
    fun observeWatchlist(): Flow<List<WatchlistEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM watchlist WHERE itemId = :itemId)")
    fun observeIsWatchlisted(itemId: String): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM watchlist WHERE itemId = :itemId)")
    suspend fun isWatchlisted(itemId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWatchlist(item: WatchlistEntity)

    @Query("DELETE FROM watchlist WHERE itemId = :itemId")
    suspend fun deleteWatchlist(itemId: String)

    // ---- Watch history / progress ----

    @Query("SELECT * FROM history ORDER BY updatedAt DESC LIMIT 100")
    fun observeHistory(): Flow<List<HistoryEntity>>

    /** Started, not near the end, most recent first. */
    @Query(
        "SELECT * FROM history WHERE positionMs > 5000 AND durationMs > 0 " +
            "AND positionMs * 100 < durationMs * 95 ORDER BY updatedAt DESC LIMIT 20",
    )
    fun observeContinueWatching(): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE itemId = :itemId ORDER BY updatedAt DESC LIMIT 1")
    fun observeLatestForItem(itemId: String): Flow<HistoryEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(entry: HistoryEntity)

    @Query("DELETE FROM history WHERE key = :key")
    suspend fun deleteHistory(key: String)

    @Query("DELETE FROM history")
    suspend fun clearHistory()
}
