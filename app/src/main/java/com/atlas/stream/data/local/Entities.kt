package com.atlas.stream.data.local

/**
 * In-memory models for the user library. The rows live in Supabase
 * (`public.watchlist` and `public.history`) and follow the user across devices.
 */
data class WatchlistEntity(
    val itemId: String,
    val title: String,
    val category: String,
    /** Genres joined with '|'. */
    val genres: String,
    val posterUrl: String?,
    val backdropUrl: String?,
    val addedAt: Long,
)

data class HistoryEntity(
    /** "$itemId|$episodeId" - a single title can keep progress for many episodes. */
    val key: String,
    val itemId: String,
    val episodeId: String?,
    val title: String,
    val subtitle: String?,
    val posterUrl: String?,
    val backdropUrl: String?,
    val category: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
)
