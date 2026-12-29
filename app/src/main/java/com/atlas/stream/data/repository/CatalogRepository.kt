package com.atlas.stream.data.repository

import android.content.res.AssetManager
import android.util.Log
import com.atlas.stream.data.model.Catalog
import com.atlas.stream.data.model.CatalogItem
import com.atlas.stream.data.model.MediaCategory
import com.atlas.stream.data.model.PlayableMedia
import com.atlas.stream.data.model.resolve
import com.atlas.stream.data.remote.CatalogApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Curated, viewer-only catalog.
 *
 * 1. If [endpoint] is set, fetch JSON from it with Retrofit.
 * 2. Otherwise, or when the request fails, read the bundled mock feed from assets.
 * 3. Cache the result in memory for the lifetime of the process.
 */
class CatalogRepository(
    private val api: CatalogApi,
    private val assets: AssetManager,
    private val endpoint: String,
) {
    private val mutex = Mutex()

    @Volatile
    private var cache: Catalog? = null

    val isRemoteConfigured: Boolean get() = endpoint.isNotBlank()

    suspend fun catalog(forceRefresh: Boolean = false): Result<Catalog> {
        cache?.takeIf { !forceRefresh }?.let { return Result.success(it) }
        return mutex.withLock {
            cache?.takeIf { !forceRefresh }?.let { return@withLock Result.success(it) }
            runCatching {
                val loaded = loadFromRemote() ?: loadFromAssets()
                cache = loaded
                loaded
            }.onFailure { Log.w(TAG, "Catalog load failed", it) }
        }
    }

    suspend fun item(id: String): CatalogItem? = catalog().getOrNull()?.items?.firstOrNull { it.id == id }

    private suspend fun loadFromRemote(): Catalog? {
        if (!isRemoteConfigured) return null
        return runCatching { withContext(Dispatchers.IO) { api.getCatalog(endpoint) } }
            .onFailure { Log.w(TAG, "Remote catalog failed, using bundled mock feed", it) }
            .getOrNull()
    }

    private suspend fun loadFromAssets(): Catalog = withContext(Dispatchers.IO) {
        assets.open(MOCK_ASSET).bufferedReader().use { reader ->
            CatalogApi.json.decodeFromString(Catalog.serializer(), reader.readText())
        }
    }

    /** Resolve the item (and episode for series/anime) into a playable target. */
    fun resolvePlayable(catalog: Catalog, itemId: String, episodeId: String?): PlayableMedia? {
        val item = catalog.items.firstOrNull { it.id == itemId } ?: return null
        val base = catalog.serverBaseUrl
        return if (item.isEpisodic) {
            val episodes = item.episodesSorted
            val episode = episodes.firstOrNull { it.id == episodeId } ?: episodes.firstOrNull() ?: return null
            val streams = episode.sources.mapNotNull { it.resolve(base) }
            if (streams.isEmpty()) return null
            PlayableMedia(
                item = item,
                episode = episode,
                streams = streams,
                title = item.title,
                subtitle = "${episode.code} · ${episode.title}",
            )
        } else {
            val streams = item.sources.mapNotNull { it.resolve(base) }
            if (streams.isEmpty()) return null
            PlayableMedia(
                item = item,
                episode = null,
                streams = streams,
                title = item.title,
                subtitle = listOfNotNull(item.year?.toString(), item.category.singular, item.genres.firstOrNull())
                    .joinToString(" · "),
            )
        }
    }

    companion object {
        const val MOCK_ASSET = "mock_catalog.json"
        private const val TAG = "CatalogRepository"
    }
}

/** Pure, in-memory search used by the Search screen. */
fun searchCatalog(
    catalog: Catalog,
    query: String,
    category: MediaCategory?,
    genre: String?,
): List<CatalogItem> {
    val needle = query.trim().lowercase()
    return catalog.items
        .asSequence()
        .filter { category == null || it.category == category }
        .filter { genre == null || it.genres.any { g -> g.equals(genre, ignoreCase = true) } }
        .filter { item ->
            if (needle.isEmpty()) return@filter true
            item.title.lowercase().contains(needle) ||
                item.genres.any { it.lowercase().contains(needle) } ||
                item.synopsis.lowercase().contains(needle) ||
                item.category.singular.lowercase().contains(needle) ||
                item.category.label.lowercase().contains(needle)
        }
        .sortedWith(
            compareByDescending<CatalogItem> { needle.isNotEmpty() && it.title.lowercase().startsWith(needle) }
                .thenByDescending { it.featured }
                .thenByDescending { it.rating ?: 0.0 }
                .thenByDescending { it.year ?: 0 },
        )
        .toList()
}

fun Catalog.genres(): List<String> =
    items.flatMap { it.genres }.distinct().sorted()
