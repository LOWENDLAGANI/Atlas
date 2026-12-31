package com.atlas.stream.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.atlas.stream.data.model.CatalogItem
import com.atlas.stream.data.model.PlaybackRequest
import com.atlas.stream.data.model.toPlayRequest
import com.atlas.stream.ui.AtlasViewModels
import com.atlas.stream.ui.components.AtlasErrorState
import com.atlas.stream.ui.components.ContinueWatchingRow
import com.atlas.stream.ui.components.EyebrowText
import com.atlas.stream.ui.components.GlassIconButton
import com.atlas.stream.ui.components.GlassPanel
import com.atlas.stream.ui.components.HeroCarousel
import com.atlas.stream.ui.components.ObsidianBackground
import com.atlas.stream.ui.components.PosterCard
import com.atlas.stream.ui.components.Reveal
import com.atlas.stream.ui.components.SectionHeader
import com.atlas.stream.ui.components.WideCard
import com.atlas.stream.ui.rememberContainer
import com.atlas.stream.ui.theme.Champagne
import com.atlas.stream.ui.theme.EditorialSerif
import com.atlas.stream.ui.theme.Ivory
import com.atlas.stream.ui.theme.ObsidianRaised
import com.atlas.stream.ui.theme.TextSecondary

@Composable
fun HomeScreen(
    onItemClick: (String) -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
    onOpenSearch: () -> Unit,
    onTrailer: (String) -> Unit = {},
) {
    val container = rememberContainer()
    val viewModel: HomeViewModel = viewModel(factory = AtlasViewModels.home(container))
    val state by viewModel.state.collectAsStateWithLifecycle()

    ObsidianBackground {
        when {
            state.loading && state.hero.isEmpty() -> HomeLoading()
            state.error != null && state.hero.isEmpty() -> AtlasErrorState(
                title = "The feed is out of reach",
                message = state.error ?: "",
                onRetry = viewModel::retry,
                modifier = Modifier
                    .align(Alignment.Center)
                    .statusBarsPadding(),
            )
            else -> HomeContent(
                state = state,
                onItemClick = onItemClick,
                onPlay = onPlay,
                onTrailer = onTrailer,
            )
        }

        // Wordmark floats above the hero artwork.
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 22.dp, end = 16.dp, top = 10.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "ATLAS",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = EditorialSerif,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 7.sp,
                ),
                color = Ivory,
            )
            Box(
                modifier = Modifier
                    .padding(start = 4.dp)
                    .offset(y = 6.dp)
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(Champagne),
            )
            Spacer(Modifier.weight(1f))
            GlassIconButton(
                icon = Icons.Rounded.Search,
                contentDescription = "Search",
                onClick = onOpenSearch,
                size = 42.dp,
                iconSize = 20.dp,
            )
        }
    }
}

@Composable
private fun HomeContent(
    state: HomeUiState,
    onItemClick: (String) -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
    onTrailer: (String) -> Unit,
) {
    var revealIndex = 0
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 124.dp),
    ) {
        item(key = "hero") {
            HeroCarousel(
                items = state.hero,
                onPlay = { item -> onPlay(item.toPlayRequest()) },
                onDetails = { item -> onItemClick(item.id) },
                onTrailer = { item -> item.trailerUrl?.let(onTrailer) },
            )
        }

        if (state.continueWatching.isNotEmpty()) {
            item(key = "continue-header") {
                Reveal {
                    SectionHeader(
                        title = "Continue Watching",
                        eyebrow = "Pick up where you left off",
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 14.dp),
                    )
                }
            }
            item(key = "continue-row") {
                Reveal(delayMillis = 60) {
                    ContinueWatchingRow(
                        entries = state.continueWatching,
                        onPlay = { entry ->
                            onPlay(
                                PlaybackRequest(
                                    itemId = entry.itemId,
                                    episodeId = entry.episodeId,
                                    startPositionMs = entry.positionMs,
                                    sourceIndex = 0,
                                ),
                            )
                        },
                    )
                }
            }
        }

        if (state.topTen.isNotEmpty()) {
            item(key = "top10-header") {
                Reveal {
                    SectionHeader(
                        title = "Top 10 Today",
                        eyebrow = "Most watched on Atlas",
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 30.dp, bottom = 14.dp),
                    )
                }
            }
            item(key = "top10-row") {
                WideRow(
                    items = state.topTen,
                    ranked = true,
                    onItemClick = onItemClick,
                )
            }
        }

        if (state.newest.isNotEmpty()) {
            item(key = "new-header") {
                Reveal {
                    SectionHeader(
                        title = "New this year",
                        eyebrow = "Fresh on Atlas",
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 30.dp, bottom = 14.dp),
                    )
                }
            }
            item(key = "new-row") {
                WideRow(
                    items = state.newest,
                    ranked = false,
                    onItemClick = onItemClick,
                    revealStart = revealIndex,
                )
            }
            revealIndex += 4
        }

        if (state.topRated.isNotEmpty()) {
            item(key = "rated-header") {
                Reveal {
                    SectionHeader(
                        title = "Top rated",
                        eyebrow = "Loved by viewers",
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 30.dp, bottom = 14.dp),
                    )
                }
            }
            item(key = "rated-row") {
                WideRow(
                    items = state.topRated,
                    ranked = false,
                    onItemClick = onItemClick,
                    revealStart = revealIndex,
                )
            }
            revealIndex += 4
        }

        items(state.sections, key = { "section-${it.category.name}" }) { section ->
            Column(modifier = Modifier.padding(top = 30.dp)) {
                Reveal {
                    SectionHeader(
                        title = section.title,
                        eyebrow = section.eyebrow,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
                Spacer(Modifier.height(14.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    itemsIndexed(section.items, key = { _, item -> item.id }) { index, item ->
                        Reveal(delayMillis = (index.coerceAtMost(6)) * 45) {
                            PosterCard(
                                item = item,
                                onClick = { onItemClick(item.id) },
                                modifier = Modifier.width(136.dp),
                            )
                        }
                    }
                }
            }
        }

        if (state.sections.isNotEmpty()) {
            item(key = "footer") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(1.dp)
                            .background(Champagne.copy(alpha = 0.5f)),
                    )
                    Spacer(Modifier.height(14.dp))
                    EyebrowText("Curated by Atlas", color = TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun WideRow(
    items: List<CatalogItem>,
    ranked: Boolean,
    onItemClick: (String) -> Unit,
    revealStart: Int = 0,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(if (ranked) 12.dp else 14.dp),
    ) {
        itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
            Reveal(delayMillis = ((index - revealStart).coerceIn(0, 6)) * 45) {
                WideCard(
                    item = item,
                    rank = if (ranked) index + 1 else null,
                    onClick = { onItemClick(item.id) },
                )
            }
        }
    }
}

@Composable
private fun HomeLoading() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        GlassPanel(
            shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
            borderAlpha = 0.18f,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 34.dp, vertical = 30.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(
                    color = Champagne,
                    trackColor = ObsidianRaised,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(30.dp),
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Opening the Atlas…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
