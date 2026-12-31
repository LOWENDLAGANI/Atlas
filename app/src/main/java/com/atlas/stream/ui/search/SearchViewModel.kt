package com.atlas.stream.ui.search

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.atlas.stream.data.model.Catalog
import com.atlas.stream.data.model.CatalogItem
import com.atlas.stream.data.model.MediaCategory
import com.atlas.stream.data.repository.CatalogRepository
import com.atlas.stream.data.repository.genres
import com.atlas.stream.data.repository.searchCatalog
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class SearchUiState(
    val loading: Boolean = true,
    val error: String? = null,
    /** Text in the search field, updated at once. */
    val input: String = "",
    /** Search text after the short typing pause, used for results. */
    val query: String = "",
    val category: MediaCategory? = null,
    val genre: String? = null,
    val genres: List<String> = emptyList(),
    val results: List<CatalogItem> = emptyList(),
    val recent: List<String> = emptyList(),
) {
    val isFiltered: Boolean get() = input.isNotBlank() || category != null || genre != null
}

private data class CatalogState(
    val catalog: Catalog?,
    val loading: Boolean,
    val error: String?,
)

@OptIn(FlowPreview::class)
class SearchViewModel(
    private val catalogRepository: CatalogRepository,
    context: Context,
) : ViewModel() {

    private val prefs = context.applicationContext
        .getSharedPreferences("atlas_search", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    private val catalog = MutableStateFlow<Catalog?>(null)
    private val loading = MutableStateFlow(true)
    private val error = MutableStateFlow<String?>(null)
    private val query = MutableStateFlow("")
    private val category = MutableStateFlow<MediaCategory?>(null)
    private val genre = MutableStateFlow<String?>(null)
    private val recent = MutableStateFlow(loadRecent())

    private val catalogState = combine(catalog, loading, error) { loaded, isLoading, loadError ->
        CatalogState(loaded, isLoading, loadError)
    }

    private val inputAndRecent = combine(query, recent) { input, recentSearches -> input to recentSearches }

    val state: StateFlow<SearchUiState> = combine(
        catalogState,
        inputAndRecent,
        query.debounce(220),
        category,
        genre,
    ) { source, (input, recentSearches), q, selectedCategory, selectedGenre ->
        SearchUiState(
            loading = source.loading,
            error = source.error,
            input = input,
            query = q,
            category = selectedCategory,
            genre = selectedGenre,
            genres = source.catalog?.genres().orEmpty(),
            results = source.catalog?.let { searchCatalog(it, q, selectedCategory, selectedGenre) }.orEmpty(),
            recent = recentSearches,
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

    /** Remember a search term, like the recent searches list on Netflix. */
    fun recordSearch(term: String) {
        val clean = term.trim()
        if (clean.length < 2) return
        val next = (listOf(clean) + recent.value.filterNot { it.equals(clean, ignoreCase = true) }).take(8)
        recent.value = next
        prefs.edit().putString(KEY_RECENT, json.encodeToString(next)).apply()
    }

    fun clearRecent() {
        recent.value = emptyList()
        prefs.edit().remove(KEY_RECENT).apply()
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

    private fun loadRecent(): List<String> {
        val raw = prefs.getString(KEY_RECENT, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    private companion object {
        const val TAG = "SearchViewModel"
        const val KEY_RECENT = "recent_v1"
    }
}
