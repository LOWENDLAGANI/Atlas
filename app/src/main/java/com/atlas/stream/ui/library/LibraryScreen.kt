package com.atlas.stream.ui.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.atlas.stream.data.local.HistoryEntity
import com.atlas.stream.data.local.WatchlistEntity
import com.atlas.stream.data.model.PlaybackRequest
import com.atlas.stream.ui.AtlasViewModels
import com.atlas.stream.ui.components.Artwork
import com.atlas.stream.ui.components.AtlasEmptyState
import com.atlas.stream.ui.components.CaptionText
import com.atlas.stream.ui.components.EyebrowText
import com.atlas.stream.ui.components.GlassIconButton
import com.atlas.stream.ui.components.GlassPanel
import com.atlas.stream.ui.components.GlassPillButton
import com.atlas.stream.ui.components.GlassProgressBar
import com.atlas.stream.ui.components.ObsidianBackground
import com.atlas.stream.data.repository.DownloadEntry
import com.atlas.stream.data.repository.DownloadState
import com.atlas.stream.ui.components.RemoveBadge
import com.atlas.stream.ui.components.glassBorder
import com.atlas.stream.ui.rememberContainer
import com.atlas.stream.ui.theme.Champagne
import com.atlas.stream.ui.theme.Ink
import com.atlas.stream.ui.theme.Ivory
import com.atlas.stream.ui.theme.Obsidian
import com.atlas.stream.ui.theme.TextSecondary
import com.atlas.stream.ui.theme.TextTertiary
import com.atlas.stream.util.isFinished
import com.atlas.stream.util.progressFraction
import com.atlas.stream.util.relativeTime

@Composable
fun LibraryScreen(
    onItemClick: (String) -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
    onOpenAbout: () -> Unit,
    onSwitchSession: () -> Unit,
) {
    val container = rememberContainer()
    val viewModel: LibraryViewModel = viewModel(factory = AtlasViewModels.library(container))
    val state by viewModel.state.collectAsStateWithLifecycle()

    ObsidianBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        EyebrowText("Synced to your account")
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Your Library",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Ivory,
                        )
                    }
                    GlassIconButton(
                        icon = Icons.Rounded.Info,
                        contentDescription = "About Atlas",
                        onClick = onOpenAbout,
                        size = 42.dp,
                        iconSize = 20.dp,
                    )
                }
                if (state.profile != null) {
                    Spacer(Modifier.height(12.dp))
                    GlassPillButton(
                        text = "${state.profile?.name.orEmpty()} · Switch profile",
                        icon = Icons.Rounded.Person,
                        onClick = viewModel::openProfilePicker,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                GlassPillButton(
                    text = "Switch session",
                    icon = Icons.Rounded.SwapHoriz,
                    onClick = onSwitchSession,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                )
                Spacer(Modifier.height(16.dp))
                LibraryTabs(
                    selected = state.tab,
                    watchlistCount = state.watchlist.size,
                    historyCount = state.history.size,
                    downloadsCount = state.downloads.count { it.state == DownloadState.DONE },
                    onSelect = viewModel::selectTab,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when (state.tab) {
                    LibraryTab.MY_LIST -> {
                        if (state.watchlist.isEmpty()) {
                            AtlasEmptyState(
                                icon = Icons.Rounded.BookmarkBorder,
                                title = "Nothing saved yet",
                                message = "Tap My List on any title to keep it here for later. It follows your account on every device.",
                                modifier = Modifier.align(Alignment.TopCenter),
                            )
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(3),
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 130.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                items(state.watchlist, key = { it.itemId }) { entry ->
                                    SavedCard(
                                        entry = entry,
                                        onClick = { onItemClick(entry.itemId) },
                                        onRemove = { viewModel.removeFromWatchlist(entry.itemId) },
                                    )
                                }
                            }
                        }
                    }

                    LibraryTab.DOWNLOADS -> {
                        if (state.downloads.isEmpty()) {
                            AtlasEmptyState(
                                icon = Icons.Rounded.Download,
                                title = "No downloads yet",
                                message = "Tap Download on a movie or an episode to watch it without a network. Only MP4 sources can be saved.",
                                modifier = Modifier.align(Alignment.TopCenter),
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 130.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(state.downloads, key = { it.key }) { entry ->
                                    DownloadRow(
                                        entry = entry,
                                        onClick = {
                                            if (entry.state == DownloadState.DONE) {
                                                onPlay(
                                                    PlaybackRequest(
                                                        itemId = entry.meta.itemId,
                                                        episodeId = entry.meta.episodeId,
                                                        startPositionMs = 0L,
                                                        sourceIndex = 0,
                                                    ),
                                                )
                                            }
                                        },
                                        onCancel = { viewModel.cancelDownload(entry) },
                                        onRetry = {
                                            // Failed entries cannot retry without the catalog item; remove them.
                                            viewModel.removeDownload(entry)
                                        },
                                        onRemove = { viewModel.removeDownload(entry) },
                                    )
                                }
                            }
                        }
                    }

                    LibraryTab.HISTORY -> {
                        if (state.history.isEmpty()) {
                            AtlasEmptyState(
                                icon = Icons.Rounded.History,
                                title = "No watch history",
                                message = "Titles you play will appear here. Your progress follows your account on every device.",
                                modifier = Modifier.align(Alignment.TopCenter),
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 130.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                item(key = "history-header") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        CaptionText("${state.history.size} ${if (state.history.size == 1) "title" else "titles"}")
                                        Spacer(Modifier.weight(1f))
                                        Text(
                                            text = "Clear all",
                                            color = Champagne,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .clickable { viewModel.clearHistory() }
                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                                items(state.history, key = { it.key }) { entry ->
                                    HistoryRow(
                                        entry = entry,
                                        onClick = {
                                            onPlay(
                                                PlaybackRequest(
                                                    itemId = entry.itemId,
                                                    episodeId = entry.episodeId?.takeIf { it.isNotBlank() },
                                                    startPositionMs = if (entry.isFinished) 0L else entry.positionMs,
                                                    sourceIndex = 0,
                                                ),
                                            )
                                        },
                                        onRemove = { viewModel.removeHistory(entry) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryTabs(
    selected: LibraryTab,
    watchlistCount: Int,
    historyCount: Int,
    downloadsCount: Int,
    onSelect: (LibraryTab) -> Unit,
) {
    GlassPanel(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        fillTopAlpha = 0.62f,
        fillBottomAlpha = 0.46f,
        borderAlpha = 0.16f,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(5.dp)
                .height(44.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LibraryTab.entries.forEach { tab ->
                val isSelected = selected == tab
                val count = when (tab) {
                    LibraryTab.MY_LIST -> watchlistCount
                    LibraryTab.HISTORY -> historyCount
                    LibraryTab.DOWNLOADS -> downloadsCount
                }
                val fill by animateColorAsState(
                    targetValue = if (isSelected) Champagne else Color.Transparent,
                    animationSpec = tween(240),
                    label = "libraryTabFill",
                )
                val foreground by animateColorAsState(
                    targetValue = if (isSelected) Ink else Color.White.copy(alpha = 0.72f),
                    animationSpec = tween(240),
                    label = "libraryTabForeground",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(22.dp))
                        .background(fill)
                        .clickable(
                            interactionSource = remember(tab) { MutableInteractionSource() },
                            indication = null,
                        ) { onSelect(tab) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (tab == LibraryTab.DOWNLOADS) tab.label else "${tab.label} · $count",
                        color = foreground,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedCard(
    entry: WatchlistEntity,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClickLabel = "Open ${entry.title}", onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(shape),
        ) {
            Artwork(
                model = entry.posterUrl,
                contentDescription = entry.title,
                fallbackTitle = entry.title,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to Color.Transparent,
                                0.6f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.6f),
                            ),
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .glassBorder(shape, alpha = 0.16f),
            )
            RemoveBadge(
                contentDescription = "Remove ${entry.title} from My List",
                onClick = onRemove,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(7.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = entry.title,
            style = MaterialTheme.typography.titleSmall,
            color = Ivory,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = entry.category.lowercase().replaceFirstChar { it.uppercase() },
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

@Composable
private fun HistoryRow(
    entry: HistoryEntity,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val progress = entry.progressFraction()
    GlassPanel(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        fillTopAlpha = 0.56f,
        fillBottomAlpha = 0.44f,
        onClick = onClick,
        onClickLabel = "Play ${entry.title}",
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 104.dp, height = 68.dp)
                    .clip(RoundedCornerShape(14.dp)),
            ) {
                Artwork(
                    model = entry.backdropUrl ?: entry.posterUrl,
                    contentDescription = entry.title,
                    fallbackTitle = entry.title,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.16f)),
                )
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
                if (progress > 0f && !entry.isFinished) {
                    GlassProgressBar(
                        progress = progress,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = Ivory,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                entry.subtitle?.takeIf { it.isNotBlank() }?.let { subtitle ->
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    text = when {
                        entry.isFinished -> "Finished · ${relativeTime(entry.updatedAt)}"
                        progress > 0f -> "${(progress * 100).toInt()}% watched · ${relativeTime(entry.updatedAt)}"
                        else -> relativeTime(entry.updatedAt)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (entry.isFinished) TextTertiary else Champagne,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(6.dp))
            GlassIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "Remove ${entry.title} from history",
                onClick = onRemove,
                size = 34.dp,
                iconSize = 16.dp,
                fillAlpha = 0.4f,
            )
        }
    }
}
