package com.atlas.stream.data.repository

import com.atlas.stream.data.local.AtlasDatabase
import com.atlas.stream.data.local.HistoryEntity
import com.atlas.stream.data.local.WatchlistEntity
import com.atlas.stream.data.model.CatalogItem
import com.atlas.stream.data.model.PlayableMedia
import kotlinx.coroutines.flow.Flow

/** Offline watchlist and watch progress, stored with Room. */
class LibraryRepository(database: AtlasDatabase) {
    private val dao = database.dao()

    val watchlist: Flow<List<WatchlistEntity>> = dao.observeWatchlist()
    val history: Flow<List<HistoryEntity>> = dao.observeHistory()
    val continueWatching: Flow<List<HistoryEntity>> = dao.observeContinueWatching()

    fun isInWatchlist(itemId: String): Flow<Boolean> = dao.observeIsWatchlisted(itemId)

    fun latestProgress(itemId: String): Flow<HistoryEntity?> = dao.observeLatestForItem(itemId)

    /** Returns true when the item was added, false when it was removed. */
    suspend fun toggleWatchlist(item: CatalogItem): Boolean {
        return if (dao.isWatchlisted(item.id)) {
            dao.deleteWatchlist(item.id)
            false
        } else {
            dao.upsertWatchlist(
                WatchlistEntity(
                    itemId = item.id,
                    title = item.title,
                    category = item.category.name,
                    genres = item.genres.joinToString("|"),
                    posterUrl = item.posterUrl,
                    backdropUrl = item.backdropUrl,
                    addedAt = System.currentTimeMillis(),
                ),
            )
            true
        }
    }

    suspend fun removeFromWatchlist(itemId: String) = dao.deleteWatchlist(itemId)

    suspend fun saveProgress(media: PlayableMedia, positionMs: Long, durationMs: Long) {
        if (durationMs <= 0L) return
        val episodeId = media.episode?.id
        val clamped = positionMs.coerceIn(0L, durationMs)
        dao.upsertHistory(
            HistoryEntity(
                key = historyKey(media.item.id, episodeId),
                itemId = media.item.id,
                episodeId = episodeId,
                title = media.title,
                subtitle = media.subtitle,
                posterUrl = media.item.posterUrl,
                backdropUrl = media.item.backdropUrl,
                category = media.item.category.name,
                positionMs = clamped,
                durationMs = durationMs,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun removeHistory(key: String) = dao.deleteHistory(key)

    suspend fun clearHistory() = dao.clearHistory()

    companion object {
        fun historyKey(itemId: String, episodeId: String?): String = "$itemId|${episodeId.orEmpty()}"
    }
}
