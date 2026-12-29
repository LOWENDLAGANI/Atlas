package com.atlas.stream.ui.search

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.atlas.stream.data.model.Catalog
import com.atlas.stream.data.model.CatalogItem
import com.atlas.stream.data.model.MediaCategory
import com.atlas.stream.data.repository.CatalogRepository
import com.atlas.stream.data.repository.genres
import com.atlas.stream.data.repository.searchCatalog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SearchUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val query: String = "",
    val category: MediaCategory? = null,
    val genre: String? = null,
    val genres: List<String> = emptyList(),
    val results: List<CatalogItem> = emptyList(),
) {
    val isFiltered: Boolean get() = query.isNotBlank() || category != null || genre != null
}

private data class CatalogState(
    val catalog: Catalog?,
    val loading: Boolean,
    val error: String?,
)

class SearchViewModel(
    private val catalogRepository: CatalogRepository,
) : ViewModel() {

    private val catalog = MutableStateFlow<Catalog?>(null)
    private val loading = MutableStateFlow(true)
    private val error = MutableStateFlow<String?>(null)
    private val query = MutableStateFlow("")
    private val category = MutableStateFlow<MediaCategory?>(null)
    private val genre = MutableStateFlow<String?>(null)

    private val catalogState = combine(catalog, loading, error) { loaded, isLoading, loadError ->
        CatalogState(loaded, isLoading, loadError)
    }

    val state: StateFlow<SearchUiState> = combine(
        catalogState,
        query,
        category,
        genre,
    ) { source, q, selectedCategory, selectedGenre ->
        SearchUiState(
            loading = source.loading,
            error = source.error,
            query = q,
            category = selectedCategory,
            genre = selectedGenre,
            genres = source.catalog?.genres().orEmpty(),
            results = source.catalog?.let { searchCatalog(it, q, selectedCategory, selectedGenre) }.orEmpty(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            loading.value = catalog.value == null
            error.value = null
            catalogRepository.catalog().onSuccess { loaded ->
                catalog.value = loaded
                loading.value = false
            }.onFailure { throwable ->
                Log.w(TAG, "Search catalog load failed", throwable)
                loading.value = false
                error.value = "The Atlas feed could not be loaded. Check your connection and try again."
            }
        }
    }

    fun onQueryChange(value: String) {
        query.value = value
    }

    fun onCategorySelected(value: MediaCategory?) {
        category.value = if (category.value == value) null else value
    }

    fun onGenreSelected(value: String?) {
        genre.value = if (genre.value == value) null else value
    }

    fun clearFilters() {
        query.value = ""
        category.value = null
        genre.value = null
    }

    private companion object {
        const val TAG = "SearchViewModel"
    }
}
