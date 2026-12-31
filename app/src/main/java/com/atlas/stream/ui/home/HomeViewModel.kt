package com.atlas.stream.ui.home

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.atlas.stream.data.local.HistoryEntity
import com.atlas.stream.data.model.Catalog
import com.atlas.stream.data.model.CatalogItem
import com.atlas.stream.data.model.MediaCategory
import com.atlas.stream.data.repository.CatalogRepository
import com.atlas.stream.data.repository.LibraryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

data class HomeSection(
    val category: MediaCategory,
    val title: String,
    val eyebrow: String,
    val items: List<CatalogItem>,
)

data class HomeUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val hero: List<CatalogItem> = emptyList(),
    val continueWatching: List<HistoryEntity> = emptyList(),
    /** Ranked row with big numbers, like a Top 10. */
    val topTen: List<CatalogItem> = emptyList(),
    /** Recent titles, shown as wide backdrop cards. */
    val newest: List<CatalogItem> = emptyList(),
    /** Highest rated titles, shown as wide backdrop cards. */
    val topRated: List<CatalogItem> = emptyList(),
    val sections: List<HomeSection> = emptyList(),
)

class HomeViewModel(
    private val catalogRepository: CatalogRepository,
    libraryRepository: LibraryRepository,
) : ViewModel() {

    private val catalog = MutableStateFlow<Catalog?>(null)
    private val loading = MutableStateFlow(true)
    private val error = MutableStateFlow<String?>(null)

    val state: StateFlow<HomeUiState> = combine(
        catalog,
        libraryRepository.continueWatching,
        loading,
        error,
    ) { loaded, continueWatching, isLoading, loadError ->
        HomeUiState(
            loading = isLoading,
            error = loadError,
            hero = heroItems(loaded),
            continueWatching = continueWatching,
            topTen = topTen(loaded),
            newest = newest(loaded),
            topRated = topRated(loaded),
            sections = buildSections(loaded),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    init {
        load()
    }

    fun retry() = load()

    private fun load() {
        viewModelScope.launch {
            loading.value = catalog.value == null
            error.value = null
            catalogRepository.catalog().onSuccess { loaded ->
                catalog.value = loaded
                loading.value = false
            }.onFailure { throwable ->
                Log.w(TAG, "Home catalog load failed", throwable)
                loading.value = false
                error.value = "The Atlas feed could not be loaded. Check your connection and try again."
            }
        }
    }

    private fun heroItems(catalog: Catalog?): List<CatalogItem> {
        if (catalog == null) return emptyList()
        val featured = catalog.items.filter { it.featured }
        return if (featured.isNotEmpty()) featured else catalog.items.take(3)
    }

    private fun topTen(catalog: Catalog?): List<CatalogItem> {
        if (catalog == null) return emptyList()
        return catalog.items
            .sortedWith(
                compareByDescending<CatalogItem> { it.featured }
                    .thenByDescending { it.rating ?: 0.0 }
                    .thenByDescending { it.year ?: 0 },
            )
            .take(10)
    }

    private fun newest(catalog: Catalog?): List<CatalogItem> {
        if (catalog == null) return emptyList()
        val thisYear = Calendar.getInstance().get(Calendar.YEAR)
        val dated = catalog.items.filter { (it.year ?: 0) > 0 }
        val recent = dated.filter { (it.year ?: 0) >= thisYear - 1 }
        val pool = if (recent.isNotEmpty()) recent else dated
        return pool.sortedByDescending { it.year ?: 0 }.take(10)
    }

    private fun topRated(catalog: Catalog?): List<CatalogItem> {
        if (catalog == null) return emptyList()
        return catalog.items
            .filter { (it.rating ?: 0.0) > 0.0 }
            .sortedByDescending { it.rating ?: 0.0 }
            .take(10)
    }

    private fun buildSections(catalog: Catalog?): List<HomeSection> {
        if (catalog == null) return emptyList()
        return MediaCategory.entries.mapNotNull { category ->
            val items = catalog.items.filter { it.category == category }
            if (items.isEmpty()) {
                null
            } else {
                HomeSection(
                    category = category,
                    title = category.label,
                    eyebrow = eyebrowFor(category),
                    items = items,
                )
            }
        }
    }

    private fun eyebrowFor(category: MediaCategory): String = when (category) {
        MediaCategory.ANIME -> "Hand-picked animation"
        MediaCategory.MOVIE -> "Feature films"
        MediaCategory.SERIES -> "Episodic stories"
        MediaCategory.VIDEO -> "Short films & videos"
    }

    private companion object {
        const val TAG = "HomeViewModel"
    }
}
