package com.atlas.stream.ui.storage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.atlas.stream.data.repository.LocalMediaRepository
import com.atlas.stream.data.repository.LocalVideo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LocalStorageState(
    val loading: Boolean = false,
    val videos: List<LocalVideo> = emptyList(),
    val error: String? = null,
)

class LocalStorageViewModel(
    private val repository: LocalMediaRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(LocalStorageState())
    val state: StateFlow<LocalStorageState> = _state.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            runCatching { repository.videos() }
                .onSuccess { videos -> _state.update { it.copy(loading = false, videos = videos) } }
                .onFailure { _state.update { it.copy(loading = false, error = "The device videos could not be read.") } }
        }
    }
}
