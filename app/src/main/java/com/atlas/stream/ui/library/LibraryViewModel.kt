package com.atlas.stream.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.atlas.stream.data.local.HistoryEntity
import com.atlas.stream.data.local.WatchlistEntity
import com.atlas.stream.data.repository.LibraryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryTab(val label: String) {
    MY_LIST("My List"),
    HISTORY("History"),
}

data class LibraryUiState(
    val tab: LibraryTab = LibraryTab.MY_LIST,
    val watchlist: List<WatchlistEntity> = emptyList(),
    val history: List<HistoryEntity> = emptyList(),
)

class LibraryViewModel(
    private val libraryRepository: LibraryRepository,
) : ViewModel() {

    private val tab = MutableStateFlow(LibraryTab.MY_LIST)

    val state: StateFlow<LibraryUiState> = combine(
        tab,
        libraryRepository.watchlist,
        libraryRepository.history,
    ) { selectedTab, watchlist, history ->
        LibraryUiState(tab = selectedTab, watchlist = watchlist, history = history)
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
}
