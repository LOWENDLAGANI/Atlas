package com.atlas.stream.data.repository

import android.util.Log
import com.atlas.stream.data.auth.AuthRepository
import com.atlas.stream.data.local.HistoryEntity
import com.atlas.stream.data.local.WatchlistEntity
import com.atlas.stream.data.model.CatalogItem
import com.atlas.stream.data.model.PlayableMedia
import com.atlas.stream.data.remote.HistoryRow
import com.atlas.stream.data.remote.LibraryApi
import com.atlas.stream.data.remote.WatchlistRow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException

/**
 * Watchlist and watch progress for the signed-in user, per viewer profile.
 *
 * Rows are stored in Supabase (`public.watchlist` / `public.history`), so the same
 * account and profile see the same list and progress on every device. The repository
 * keeps an in-memory copy that drives the UI and writes changes to the server.
 */
class LibraryRepository(
    private val api: LibraryApi,
    private val authRepository: AuthRepository,
    private val profileRepository: ProfileRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _watchlist = MutableStateFlow<List<WatchlistEntity>>(emptyList())
    private val _history = MutableStateFlow<List<HistoryEntity>>(emptyList())
    private val lastPushAt = mutableMapOf<String, Long>()
    private val refreshMutex = Mutex()

    val watchlist: Flow<List<WatchlistEntity>> = _watchlist
    val history: Flow<List<HistoryEntity>> = _history

    /** Started, not near the end, most recent first. */
    val continueWatching: Flow<List<HistoryEntity>> = _history.map { entries ->
        entries.filter { it.positionMs > 5000L && it.durationMs > 0L && it.positionMs * 100 < it.durationMs * 95 }
            .take(20)
    }

    fun isInWatchlist(itemId: String): Flow<Boolean> =
        _watchlist.map { list -> list.any { it.itemId == itemId } }

    fun latestProgress(itemId: String): Flow<HistoryEntity?> =
        _history.map { list -> list.filter { it.itemId == itemId }.maxByOrNull { it.updatedAt } }

    init {
        scope.launch {
            combine(authRepository.session, profileRepository.current) { session, profile ->
                session to profile
            }.collect { (session, profile) ->
                lastPushAt.clear()
                if (session == null || profile == null) {
                    _watchlist.value = emptyList()
                    _history.value = emptyList()
                } else {
                    refresh()
                }
            }
        }
    }

    private fun profileId(): String? = profileRepository.current.value?.id

    suspend fun refresh() {
        refreshMutex.withLock {
            val profileId = profileId() ?: run {
                _watchlist.value = emptyList()
                _history.value = emptyList()
                return
            }
            runCatching {
                val watch = authed { token -> api.watchlist(token, "eq.$profileId") }
                if (profileId() != profileId) return
                _watchlist.value = watch.map { it.toEntity() }.sortedByDescending { it.addedAt }
                val historyRows = authed { token -> api.history(token, "eq.$profileId") }
                if (profileId() != profileId) return
                _history.value = historyRows.map { it.toEntity() }.sortedByDescending { it.updatedAt }
            }.onFailure { Log.w(TAG, "Library refresh failed", it) }
        }
    }

    /** Returns true when the item was added, false when it was removed. */
    suspend fun toggleWatchlist(item: CatalogItem): Boolean {
        val existing = _watchlist.value.any { it.itemId == item.id }
        if (existing) {
            removeFromWatchlist(item.id)
            return false
        }
        val session = authRepository.session.value ?: return false
        val profileId = profileId() ?: return false
        val entity = WatchlistEntity(
            itemId = item.id,
            title = item.title,
            category = item.category.name,
            genres = item.genres.joinToString("|"),
            posterUrl = item.posterUrl,
            backdropUrl = item.backdropUrl,
            addedAt = System.currentTimeMillis(),
        )
        _watchlist.value = (listOf(entity) + _watchlist.value.filterNot { it.itemId == item.id })
            .sortedByDescending { it.addedAt }
        runCatching {
            authed { token ->
                api.upsertWatchlist(
                    token,
                    WatchlistRow(
                        userId = session.userId,
                        profileId = profileId,
                        itemId = entity.itemId,
                        title = entity.title,
                        category = entity.category,
                        genres = entity.genres,
                        posterUrl = entity.posterUrl,
                        backdropUrl = entity.backdropUrl,
                        addedAt = entity.addedAt,
                    ),
                )
            }
        }.onFailure { Log.w(TAG, "Watchlist add failed", it) }
        return true
    }

    suspend fun removeFromWatchlist(itemId: String) {
        val profileId = profileId() ?: return
        _watchlist.value = _watchlist.value.filterNot { it.itemId == itemId }
        runCatching {
            authed { token -> api.deleteWatchlist(token, "eq.$profileId", "eq.$itemId") }
        }.onFailure { Log.w(TAG, "Watchlist remove failed", it) }
    }

    suspend fun saveProgress(media: PlayableMedia, positionMs: Long, durationMs: Long) {
        if (durationMs <= 0L) return
        val session = authRepository.session.value ?: return
        val profileId = profileId() ?: return
        val episodeId = media.episode?.id
        val clamped = positionMs.coerceIn(0L, durationMs)
        val now = System.currentTimeMillis()
        val key = historyKey(media.item.id, episodeId)
        val entity = HistoryEntity(
            key = key,
            itemId = media.item.id,
            episodeId = episodeId,
            title = media.title,
            subtitle = media.subtitle,
            posterUrl = media.item.posterUrl,
            backdropUrl = media.item.backdropUrl,
            category = media.item.category.name,
            positionMs = clamped,
            durationMs = durationMs,
            updatedAt = now,
        )
        _history.value = (listOf(entity) + _history.value.filterNot { it.key == key })
            .sortedByDescending { it.updatedAt }
            .take(100)

        // The player saves every ~2 seconds; push to the server less often. Always
        // push the finished state.
        val finished = clamped >= durationMs
        val last = lastPushAt[key] ?: 0L
        if (!finished && now - last < PUSH_INTERVAL_MS) return
        lastPushAt[key] = now
        runCatching {
            authed { token ->
                api.upsertHistory(
                    token,
                    HistoryRow(
                        userId = session.userId,
                        profileId = profileId,
                        itemId = entity.itemId,
                        episodeId = entity.episodeId.orEmpty(),
                        title = entity.title,
                        subtitle = entity.subtitle,
                        posterUrl = entity.posterUrl,
                        backdropUrl = entity.backdropUrl,
                        category = entity.category,
                        positionMs = entity.positionMs,
                        durationMs = entity.durationMs,
                        updatedAt = entity.updatedAt,
                    ),
                )
            }
        }.onFailure { Log.w(TAG, "Progress save failed", it) }
    }

    suspend fun removeHistory(key: String) {
        val profileId = profileId() ?: return
        _history.value = _history.value.filterNot { it.key == key }
        val (itemId, episodeId) = splitKey(key)
        runCatching {
            authed { token ->
                api.deleteHistory(token, "eq.$profileId", "eq.$itemId", "eq.${episodeId.orEmpty()}")
            }
        }.onFailure { Log.w(TAG, "History remove failed", it) }
    }

    suspend fun clearHistory() {
        val profileId = profileId() ?: return
        _history.value = emptyList()
        lastPushAt.clear()
        runCatching {
            authed { token -> api.clearHistory(token, "eq.$profileId", "gte.0") }
        }.onFailure { Log.w(TAG, "History clear failed", it) }
    }

    private suspend fun <T> authed(block: suspend (token: String) -> T): T {
        val first = authRepository.validAccessToken() ?: throw IllegalStateException("Not signed in")
        return try {
            block("Bearer $first")
        } catch (e: HttpException) {
            if (e.code() == 401) {
                val fresh = authRepository.forceRefresh() ?: throw IllegalStateException("Session expired")
                block("Bearer $fresh")
            } else {
                throw e
            }
        }
    }

    companion object {
        private const val TAG = "LibraryRepository"
        private const val PUSH_INTERVAL_MS = 5_000L

        fun historyKey(itemId: String, episodeId: String?): String = "$itemId|${episodeId.orEmpty()}"

        private fun splitKey(key: String): Pair<String, String?> {
            val index = key.indexOf('|')
            if (index < 0) return key to null
            val itemId = key.substring(0, index)
            val episodeId = key.substring(index + 1)
            return itemId to episodeId.takeIf { it.isNotEmpty() }
        }
    }
}
