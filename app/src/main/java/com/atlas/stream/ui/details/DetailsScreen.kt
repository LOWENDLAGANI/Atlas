package com.atlas.stream.ui.details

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.atlas.stream.data.model.CatalogItem
import com.atlas.stream.data.model.Episode
import com.atlas.stream.data.model.PlaybackRequest
import com.atlas.stream.ui.AtlasViewModels
import com.atlas.stream.ui.components.Artwork
import com.atlas.stream.ui.components.AtlasEmptyState
import com.atlas.stream.ui.components.EyebrowText
import com.atlas.stream.ui.components.GlassIconButton
import com.atlas.stream.ui.components.GlassPanel
import com.atlas.stream.ui.components.GlassPillButton
import com.atlas.stream.ui.components.GlassProgressBar
import com.atlas.stream.ui.components.PosterCard
import com.atlas.stream.ui.components.PrimaryPillButton
import com.atlas.stream.ui.components.Reveal
import com.atlas.stream.ui.components.SectionHeader
import com.atlas.stream.ui.components.glassBorder
import com.atlas.stream.data.repository.DownloadEntry
import com.atlas.stream.data.repository.DownloadState
import com.atlas.stream.ui.rememberContainer
import com.atlas.stream.ui.theme.Champagne
import com.atlas.stream.ui.theme.ChampagneSoft
import com.atlas.stream.ui.theme.Ivory
import com.atlas.stream.ui.theme.Obsidian
import com.atlas.stream.ui.theme.TextSecondary
import com.atlas.stream.ui.theme.TextTertiary

@Composable
fun DetailsScreen(
    itemId: String,
    onBack: () -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
    onItemClick: (String) -> Unit = {},
    onTrailer: (String) -> Unit = {},
) {
    val container = rememberContainer()
    val viewModel: DetailsViewModel = viewModel(factory = AtlasViewModels.details(container, itemId))
    val state by viewModel.state.collectAsStateWithLifecycle()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Obsidian),
    ) {
        when {
            state.loading -> CircularProgressIndicator(
                color = Champagne,
                strokeWidth = 2.dp,
                modifier = Modifier
                    .size(32.dp)
                    .align(Alignment.Center),
            )

            state.item == null -> AtlasEmptyState(
                icon = Icons.Rounded.SearchOff,
                title = "Title not found",
                message = "This title is no longer in the Atlas catalog.",
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 90.dp),
            )

            else -> DetailsContent(
                state = state,
                item = state.item ?: return@Box,
                onPlay = onPlay,
                onToggleWatchlist = viewModel::toggleWatchlist,
                onItemClick = onItemClick,
                onTrailer = onTrailer,
                onDownload = viewModel::download,
                onCancelDownload = viewModel::cancelDownload,
                onRemoveDownload = viewModel::removeDownload,
            )
        }

        // Fixed back button so it is always reachable.
        GlassIconButton(
            icon = Icons.Rounded.ArrowBack,
            contentDescription = "Back",
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 16.dp, top = 10.dp),
        )
    }
}

@Composable
private fun DetailsContent(
    state: DetailsUiState,
    item: CatalogItem,
    onPlay: (PlaybackRequest) -> Unit,
    onToggleWatchlist: () -> Unit,
    onItemClick: (String) -> Unit,
    onTrailer: (String) -> Unit,
    onDownload: (Episode?) -> Unit,
    onCancelDownload: (Episode?) -> Unit,
    onRemoveDownload: (Episode?) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 56.dp),
    ) {
        item(key = "backdrop") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(440.dp),
            ) {
                Artwork(
                    model = item.heroImage,
                    contentDescription = item.title,
                    fallbackTitle = item.title,
                    modifier = Modifier.fillMaxSize(),
                    alignment = Alignment.TopCenter,
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0f to Color(0x66000000),
                                    0.32f to Color.Transparent,
                                    0.68f to Obsidian.copy(alpha = 0.72f),
                                    1f to Obsidian,
                                ),
                            ),
                        ),
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EyebrowText(item.category.label)
                        if (item.featured) {
                            Box(
                                modifier = Modifier
                                    .size(4.dp)
                                    .clip(CircleShape)
                                    .background(Champagne),
                            )
                            EyebrowText("Atlas Featured")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.displaySmall,
                        color = Ivory,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item.ratingText?.let { rating ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = null,
                                    tint = Champagne,
                                    modifier = Modifier.size(15.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = rating,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Ivory,
                                )
                            }
                        }
                        Text(
                            text = listOfNotNull(
                                item.metaLine.takeIf { it.isNotBlank() },
                                item.episodeCountLabel(),
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.7f),
                        )
                    }
                    if (item.genres.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item.genres.take(3).forEach { genre -> GenreChip(genre) }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }

        item(key = "actions") {
            Reveal {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 18.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val request = state.playRequest
                        PrimaryPillButton(
                            text = state.playLabel,
                            icon = Icons.Rounded.PlayArrow,
                            onClick = { request?.let(onPlay) },
                            enabled = request != null,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(vertical = 15.dp),
                        )
                        GlassPillButton(
                            text = if (state.inWatchlist) "Saved" else "My List",
                            icon = if (state.inWatchlist) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkAdd,
                            onClick = onToggleWatchlist,
                            selected = state.inWatchlist,
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 15.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!item.isEpisodic) {
                            val download = state.downloadFor(null)
                            GlassPillButton(
                                text = when (download?.state) {
                                    DownloadState.DONE -> "Saved offline"
                                    DownloadState.DOWNLOADING, DownloadState.QUEUED -> "Downloading ${(download.progress * 100).toInt()}%"
                                    DownloadState.FAILED -> "Retry download"
                                    null -> "Download"
                                },
                                icon = when (download?.state) {
                                    DownloadState.DONE -> Icons.Rounded.DownloadDone
                                    DownloadState.DOWNLOADING, DownloadState.QUEUED -> Icons.Rounded.Downloading
                                    else -> Icons.Rounded.Download
                                },
                                onClick = {
                                    when (download?.state) {
                                        DownloadState.DONE -> onRemoveDownload(null)
                                        DownloadState.DOWNLOADING, DownloadState.QUEUED -> onCancelDownload(null)
                                        else -> onDownload(null)
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp),
                            )
                        }
                        if (!item.trailerUrl.isNullOrBlank()) {
                            GlassPillButton(
                                text = "Trailer",
                                icon = Icons.Rounded.SlowMotionVideo,
                                onClick = { item.trailerUrl?.let(onTrailer) },
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp),
                            )
                        }
                    }
                    state.downloadFor(null)?.takeIf { it.state == DownloadState.FAILED && it.error != null }?.let { failed ->
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = failed.error ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }
            }
        }

        item(key = "synopsis") {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 26.dp)) {
                item.tagline?.takeIf { it.isNotBlank() }?.let { tagline ->
                    Text(
                        text = tagline,
                        style = MaterialTheme.typography.titleLarge.copy(fontStyle = FontStyle.Italic),
                        color = ChampagneSoft,
                    )
                    Spacer(Modifier.height(14.dp))
                }
                EyebrowText("Synopsis", color = TextSecondary)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = item.synopsis.ifBlank { "No synopsis yet." },
                    style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp),
                    color = Color.White.copy(alpha = 0.82f),
                )
            }
        }

        if (item.isEpisodic && state.episodes.isNotEmpty()) {
            item(key = "episodes-header") {
                val eyebrow = listOfNotNull(
                    state.episodes.firstOrNull()?.let { "Season ${it.season}" },
                    item.episodeCountLabel(),
                ).joinToString(" · ")
                SectionHeader(
                    title = "Episodes",
                    eyebrow = eyebrow,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
                )
            }
            items(state.episodes, key = { it.id }) { episode ->
                EpisodeCard(
                    episode = episode,
                    fallbackImage = item.backdropUrl ?: item.posterUrl,
                    progress = state.progressForEpisode(episode),
                    enabled = episode.sources.isNotEmpty(),
                    highlight = state.activeResume?.episodeId == episode.id,
                    download = state.downloadFor(episode),
                    onDownload = {
                        val entry = state.downloadFor(episode)?.state
                        when (entry) {
                            DownloadState.DONE -> onRemoveDownload(episode)
                            DownloadState.DOWNLOADING, DownloadState.QUEUED -> onCancelDownload(episode)
                            else -> onDownload(episode)
                        }
                    },
                    onClick = { onPlay(state.requestForEpisode(episode)) },
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
        }

        if (state.similar.isNotEmpty()) {
            item(key = "similar-header") {
                SectionHeader(
                    title = "More like this",
                    eyebrow = "Because you picked ${item.title}",
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 30.dp, bottom = 14.dp),
                )
            }
            item(key = "similar-row") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    itemsIndexed(state.similar, key = { _, similar -> "similar-${similar.id}" }) { index, similar ->
                        Reveal(delayMillis = index.coerceAtMost(6) * 45) {
                            PosterCard(
                                item = similar,
                                onClick = { onItemClick(similar.id) },
                                modifier = Modifier.width(136.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GenreChip(text: String) {
    val shape = RoundedCornerShape(50)
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = Ivory.copy(alpha = 0.88f),
        modifier = Modifier
            .clip(shape)
            .background(Color.White.copy(alpha = 0.09f))
            .glassBorder(shape, alpha = 0.14f)
            .padding(horizontal = 11.dp, vertical = 5.dp),
    )
}

@Composable
private fun EpisodeCard(
    episode: Episode,
    fallbackImage: String?,
    progress: Float,
    enabled: Boolean,
    highlight: Boolean,
    download: DownloadEntry?,
    onDownload: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassPanel(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        fillTopAlpha = 0.56f,
        fillBottomAlpha = 0.44f,
        onClick = if (enabled) onClick else null,
        onClickLabel = "Play episode ${episode.title}",
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 122.dp, height = 76.dp)
                    .clip(RoundedCornerShape(15.dp)),
            ) {
                Artwork(
                    model = episode.thumbnailUrl ?: fallbackImage,
                    contentDescription = episode.title,
                    fallbackTitle = episode.title,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.5f)),
                            ),
                        ),
                )
                if (highlight) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Ivory.copy(alpha = 0.92f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = Obsidian,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (progress > 0f) {
                    GlassProgressBar(
                        progress = progress,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = episode.code,
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                        color = Champagne,
                    )
                    if (highlight) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "RESUME",
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                            color = TextSecondary,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    episode.durationMinutes?.let { minutes ->
                        Text(
                            text = "$minutes min",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextTertiary,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = episode.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) Ivory else TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (episode.synopsis.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = episode.synopsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                download?.takeIf { it.state == DownloadState.DOWNLOADING || it.state == DownloadState.QUEUED }?.let { entry ->
                    Spacer(Modifier.height(6.dp))
                    GlassProgressBar(progress = entry.progress, modifier = Modifier.fillMaxWidth())
                }
            }
            if (enabled) {
                Spacer(Modifier.width(8.dp))
                GlassIconButton(
                    icon = when (download?.state) {
                        DownloadState.DONE -> Icons.Rounded.DownloadDone
                        DownloadState.DOWNLOADING, DownloadState.QUEUED -> Icons.Rounded.Close
                        else -> Icons.Rounded.Download
                    },
                    contentDescription = when (download?.state) {
                        DownloadState.DONE -> "Remove download"
                        DownloadState.DOWNLOADING, DownloadState.QUEUED -> "Cancel download"
                        else -> "Download episode"
                    },
                    onClick = onDownload,
                    size = 38.dp,
                    iconSize = 18.dp,
                    fillAlpha = 0.45f,
                    tint = if (download?.state == DownloadState.DONE) Champagne else Ivory,
                )
            }
        }
    }
}
