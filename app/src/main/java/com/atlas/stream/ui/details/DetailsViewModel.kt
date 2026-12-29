package com.atlas.stream.ui.details

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.atlas.stream.data.local.HistoryEntity
import com.atlas.stream.data.model.CatalogItem
import com.atlas.stream.data.model.Episode
import com.atlas.stream.data.model.PlaybackRequest
import com.atlas.stream.data.repository.CatalogRepository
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
}

class DetailsViewModel(
    private val catalogRepository: CatalogRepository,
    private val libraryRepository: LibraryRepository,
    private val itemId: String,
) : ViewModel() {

    private val loading = MutableStateFlow(true)
    private val item = MutableStateFlow<CatalogItem?>(null)

    val state: StateFlow<DetailsUiState> = combine(
        item,
        loading,
        libraryRepository.isInWatchlist(itemId),
        libraryRepository.latestProgress(itemId),
    ) { loaded, isLoading, saved, resume ->
        DetailsUiState(
            loading = isLoading,
            item = loaded,
            inWatchlist = saved,
            resume = resume,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailsUiState())

    init {
        viewModelScope.launch {
            item.value = catalogRepository.item(itemId)
            loading.value = false
        }
    }

    fun toggleWatchlist() {
        val current = item.value ?: return
        viewModelScope.launch { libraryRepository.toggleWatchlist(current) }
    }
}
