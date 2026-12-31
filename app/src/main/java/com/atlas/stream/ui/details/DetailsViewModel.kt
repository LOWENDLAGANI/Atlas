package com.atlas.stream.ui.details

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.atlas.stream.data.local.HistoryEntity
import com.atlas.stream.data.model.CatalogItem
import com.atlas.stream.data.model.Episode
import com.atlas.stream.data.model.PlaybackRequest
import com.atlas.stream.data.model.StreamFormat
import com.atlas.stream.data.model.resolve
import com.atlas.stream.data.repository.CatalogRepository
import com.atlas.stream.data.repository.DownloadEntry
import com.atlas.stream.data.repository.DownloadRepository
import com.atlas.stream.data.repository.DownloadState
import com.atlas.stream.data.repository.LibraryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DetailsUiState(
    val loading: Boolean = true,
    val item: CatalogItem? = null,
    val inWatchlist: Boolean = false,
    val resume: HistoryEntity? = null,
    val similar: List<CatalogItem> = emptyList(),
    val downloads: List<DownloadEntry> = emptyList(),
) {
    val episodes: List<Episode>
        get() = item?.episodesSorted.orEmpty()

    /** Latest progress entry, only while the title is not finished. */
    val activeResume: HistoryEntity?
        get() = resume?.takeIf { it.durationMs > 0L && it.positionMs * 100 < it.durationMs * 95 }

    /** What the big Play/Resume button starts. Null when nothing is playable. */
    val playRequest: PlaybackRequest?
        get() {
            val item = item ?: return null
            if (item.isEpisodic) {
                val resume = activeResume
                val target = episodes.firstOrNull { it.id == resume?.episodeId && it.sources.isNotEmpty() }
                    ?: episodes.firstOrNull { it.sources.isNotEmpty() }
                    ?: return null
                return PlaybackRequest(
                    itemId = item.id,
                    episodeId = target.id,
                    startPositionMs = if (resume?.episodeId == target.id) resume.positionMs else 0L,
                )
            }
            if (item.sources.isEmpty()) return null
            val resume = activeResume?.takeIf { it.episodeId == null }
            return PlaybackRequest(itemId = item.id, episodeId = null, startPositionMs = resume?.positionMs ?: 0L)
        }

    val playLabel: String
        get() = if (activeResume != null) "Resume" else "Play"

    fun requestForEpisode(episode: Episode): PlaybackRequest {
        val resume = activeResume
        return PlaybackRequest(
            itemId = item?.id.orEmpty(),
            episodeId = episode.id,
            startPositionMs = if (resume?.episodeId == episode.id) resume.positionMs else 0L,
        )
    }

    fun progressForEpisode(episode: Episode): Float {
        val resume = activeResume ?: return 0f
        if (resume.episodeId != episode.id || resume.durationMs <= 0L) return 0f
        return (resume.positionMs.toFloat() / resume.durationMs.toFloat()).coerceIn(0f, 1f)
    }

    /** Download state for the movie (episode = null) or for one episode. */
    fun downloadFor(episode: Episode?): DownloadEntry? {
        val itemId = item?.id ?: return null
        return downloads.firstOrNull { it.meta.itemId == itemId && it.meta.episodeId == episode?.id }
    }
}

class DetailsViewModel(
    private val catalogRepository: CatalogRepository,
    private val libraryRepository: LibraryRepository,
    private val downloadRepository: DownloadRepository,
    private val itemId: String,
) : ViewModel() {

    private val loading = MutableStateFlow(true)
    private val item = MutableStateFlow<CatalogItem?>(null)
    private val similar = MutableStateFlow<List<CatalogItem>>(emptyList())

    val state: StateFlow<DetailsUiState> = combine(
        item,
        loading,
        libraryRepository.isInWatchlist(itemId),
        libraryRepository.latestProgress(itemId),
        downloadRepository.downloads,
    ) { loaded, isLoading, saved, resume, downloads ->
        DetailsUiState(
            loading = isLoading,
            item = loaded,
            inWatchlist = saved,
            resume = resume,
            similar = similar.value,
            downloads = downloads,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailsUiState())

    init {
        viewModelScope.launch {
            val loadedItem = catalogRepository.item(itemId)
            item.value = loadedItem
            if (loadedItem != null) {
                val catalog = catalogRepository.catalog().getOrNull()
                similar.value = catalog?.items
                    ?.filter { it.id != loadedItem.id && it.category == loadedItem.category }
                    ?.sortedByDescending { candidate ->
                        candidate.genres.count { genre -> loadedItem.genres.any { it.equals(genre, ignoreCase = true) } }
                    }
                    ?.take(12)
                    .orEmpty()
            }
            loading.value = false
        }
    }

    fun toggleWatchlist() {
        val current = item.value ?: return
        viewModelScope.launch { libraryRepository.toggleWatchlist(current) }
    }

    /** Start (or retry) an offline download for the movie (episode = null) or one episode. */
    fun download(episode: Episode?) {
        val current = item.value ?: return
        viewModelScope.launch {
            val loaded = catalogRepository.catalog().getOrNull() ?: return@launch
            val playable = catalogRepository.resolvePlayable(loaded, current.id, episode?.id) ?: return@launch
            // Prefer an MP4 source; other formats fall through so the user gets a clear error.
            val stream = playable.streams.firstOrNull { it.format == StreamFormat.MP4 }
                ?: playable.streams.firstOrNull()
                ?: return@launch
            downloadRepository.download(current, episode, stream)
        }
    }

    fun cancelDownload(episode: Episode?) {
        downloadRepository.cancel(itemId, episode?.id)
    }

    fun removeDownload(episode: Episode?) {
        downloadRepository.remove(itemId, episode?.id)
    }
}
