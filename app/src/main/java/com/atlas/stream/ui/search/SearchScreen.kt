package com.atlas.stream.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.atlas.stream.data.model.MediaCategory
import com.atlas.stream.ui.AtlasViewModels
import com.atlas.stream.ui.components.AtlasChoiceChip
import com.atlas.stream.ui.components.AtlasEmptyState
import com.atlas.stream.ui.components.AtlasErrorState
import com.atlas.stream.ui.components.EyebrowText
import com.atlas.stream.ui.components.GlassPanel
import com.atlas.stream.ui.components.ObsidianBackground
import com.atlas.stream.ui.components.PosterCard
import com.atlas.stream.ui.rememberContainer
import com.atlas.stream.ui.theme.Champagne
import com.atlas.stream.ui.theme.Ivory
import com.atlas.stream.ui.theme.TextSecondary
import com.atlas.stream.ui.theme.TextTertiary

@Composable
fun SearchScreen(
    onItemClick: (String) -> Unit,
) {
    val container = rememberContainer()
    val viewModel: SearchViewModel = viewModel(factory = AtlasViewModels.search(container))
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current

    ObsidianBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
                EyebrowText("Discover")
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Search the Atlas",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Ivory,
                )
                Spacer(Modifier.height(16.dp))
                SearchField(
                    value = state.input,
                    onValueChange = viewModel::onQueryChange,
                    onClear = { viewModel.onQueryChange("") },
                )
            }

            // Recent searches, shown while the search field is empty.
            if (state.input.isBlank() && state.category == null && state.genre == null && state.recent.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EyebrowText("Recent searches", color = TextSecondary)
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "Clear",
                        color = Champagne,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { viewModel.clearRecent() }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.recent.forEach { term ->
                        AtlasChoiceChip(
                            text = term,
                            selected = false,
                            onClick = { viewModel.onQueryChange(term) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Category chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AtlasChoiceChip(
                    text = "All",
                    selected = state.category == null,
                    onClick = { viewModel.onCategorySelected(null) },
                )
                MediaCategory.entries.forEach { category ->
                    AtlasChoiceChip(
                        text = category.label,
                        selected = state.category == category,
                        onClick = { viewModel.onCategorySelected(category) },
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            // Genre chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AtlasChoiceChip(
                    text = "All genres",
                    selected = state.genre == null,
                    onClick = { viewModel.onGenreSelected(null) },
                )
                state.genres.forEach { genre ->
                    AtlasChoiceChip(
                        text = genre,
                        selected = state.genre == genre,
                        onClick = { viewModel.onGenreSelected(genre) },
                    )
                }
            }

            // Result count + reset
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = when {
                        state.loading -> "Loading…"
                        state.isFiltered -> "${state.results.size} ${if (state.results.size == 1) "title" else "titles"} found"
                        else -> "${state.results.size} titles to explore"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary,
                )
                Spacer(Modifier.weight(1f))
                if (state.isFiltered) {
                    Text(
                        text = "Reset",
                        color = Champagne,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable {
                                viewModel.clearFilters()
                                focusManager.clearFocus()
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when {
                    state.loading && state.results.isEmpty() -> CircularProgressIndicator(
                        color = Champagne,
                        strokeWidth = 2.dp,
                        modifier = Modifier
                            .size(32.dp)
                            .align(Alignment.Center),
                    )

                    state.error != null && state.results.isEmpty() -> AtlasErrorState(
                        title = "The feed is out of reach",
                        message = state.error ?: "",
                        onRetry = viewModel::load,
                        modifier = Modifier.align(Alignment.Center),
                    )

                    state.results.isEmpty() -> AtlasEmptyState(
                        icon = if (state.isFiltered) Icons.Rounded.SearchOff else Icons.Rounded.Search,
                        title = if (state.isFiltered) "No matches" else "Nothing here yet",
                        message = if (state.isFiltered) {
                            "Try another title or clear a filter to see more of the collection."
                        } else {
                            "The catalog is empty. Add titles to your feed and they will show up here."
                        },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )

                    else -> LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 130.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        items(state.results, key = { it.id }) { item ->
                            PosterCard(
                                item = item,
                                onClick = {
                                    focusManager.clearFocus()
                                    viewModel.recordSearch(state.query)
                                    onItemClick(item.id)
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    onClear: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    GlassPanel(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        fillTopAlpha = 0.7f,
        fillBottomAlpha = 0.5f,
        borderAlpha = 0.18f,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = Champagne,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(
                        text = "Titles, genres, moods…",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextTertiary,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ivory),
                    cursorBrush = SolidColor(Champagne),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (value.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.1f))
                        .clickable(onClick = onClear),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        tint = Ivory,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
    }
}
