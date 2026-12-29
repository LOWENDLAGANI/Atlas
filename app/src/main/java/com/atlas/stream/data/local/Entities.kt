package com.atlas.stream.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "watchlist")
data class WatchlistEntity(
    @PrimaryKey val itemId: String,
    val title: String,
    val category: String,
    /** Genres joined with '|'. */
    val genres: String,
    val posterUrl: String?,
    val backdropUrl: String?,
    val addedAt: Long,
)

@Entity(tableName = "history")
data class HistoryEntity(
    /** "$itemId|$episodeId" - a single title can keep progress for many episodes. */
    @PrimaryKey val key: String,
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
