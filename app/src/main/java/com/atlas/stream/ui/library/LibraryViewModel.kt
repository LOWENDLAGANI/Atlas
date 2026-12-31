package com.atlas.stream.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.atlas.stream.data.local.HistoryEntity
import com.atlas.stream.data.local.WatchlistEntity
import com.atlas.stream.data.repository.DownloadEntry
import com.atlas.stream.data.repository.DownloadRepository
import com.atlas.stream.data.repository.LibraryRepository
import com.atlas.stream.data.repository.ProfileRepository
import com.atlas.stream.data.repository.ViewerProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryTab(val label: String) {
    MY_LIST("My List"),
    HISTORY("History"),
    DOWNLOADS("Downloads"),
}

data class LibraryUiState(
    val tab: LibraryTab = LibraryTab.MY_LIST,
    val watchlist: List<WatchlistEntity> = emptyList(),
    val history: List<HistoryEntity> = emptyList(),
    val downloads: List<DownloadEntry> = emptyList(),
    val profile: ViewerProfile? = null,
)

class LibraryViewModel(
    private val libraryRepository: LibraryRepository,
    private val downloadRepository: DownloadRepository,
    private val profileRepository: ProfileRepository,
) : ViewModel() {

    private val tab = MutableStateFlow(LibraryTab.MY_LIST)

    val state: StateFlow<LibraryUiState> = combine(
        tab,
        libraryRepository.watchlist,
        libraryRepository.history,
        downloadRepository.downloads,
        profileRepository.current,
    ) { selectedTab, watchlist, history, downloads, profile ->
        LibraryUiState(
            tab = selectedTab,
            watchlist = watchlist,
            history = history,
            downloads = downloads.sortedByDescending { it.meta.title.lowercase() },
            profile = profile,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    fun selectTab(value: LibraryTab) {
        tab.value = value
    }

    fun removeFromWatchlist(itemId: String) {
        viewModelScope.launch { libraryRepository.removeFromWatchlist(itemId) }
    }

    fun removeHistory(entry: HistoryEntity) {
        viewModelScope.launch { libraryRepository.removeHistory(entry.key) }
    }

    fun clearHistory() {
        viewModelScope.launch { libraryRepository.clearHistory() }
    }

    fun removeDownload(entry: DownloadEntry) {
        downloadRepository.remove(entry.meta.itemId, entry.meta.episodeId)
    }

    fun cancelDownload(entry: DownloadEntry) {
        downloadRepository.cancel(entry.meta.itemId, entry.meta.episodeId)
    }

    fun openProfilePicker() {
        profileRepository.requestPicker()
    }
}
