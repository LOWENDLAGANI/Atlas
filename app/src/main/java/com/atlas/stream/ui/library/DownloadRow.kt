package com.atlas.stream.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atlas.stream.data.repository.DownloadEntry
import com.atlas.stream.data.repository.DownloadState
import com.atlas.stream.ui.components.Artwork
import com.atlas.stream.ui.components.GlassIconButton
import com.atlas.stream.ui.components.GlassPanel
import com.atlas.stream.ui.components.GlassProgressBar
import com.atlas.stream.ui.theme.Champagne
import com.atlas.stream.ui.theme.Ivory
import com.atlas.stream.ui.theme.Obsidian
import com.atlas.stream.ui.theme.TextSecondary
import com.atlas.stream.ui.theme.TextTertiary
import java.util.Locale

@Composable
internal fun DownloadRow(
    entry: DownloadEntry,
    onClick: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
) {
    val done = entry.state == DownloadState.DONE
    GlassPanel(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        fillTopAlpha = 0.56f,
        fillBottomAlpha = 0.44f,
        onClick = if (done) onClick else null,
        onClickLabel = if (done) "Play ${entry.meta.title} offline" else null,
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
                    model = entry.meta.backdropUrl ?: entry.meta.posterUrl,
                    contentDescription = entry.meta.title,
                    fallbackTitle = entry.meta.title,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.16f)),
                )
                if (done) {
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
                } else if (entry.state == DownloadState.DOWNLOADING || entry.state == DownloadState.QUEUED) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DownloadDone,
                            contentDescription = null,
                            tint = Champagne,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                if (entry.state == DownloadState.DOWNLOADING || entry.state == DownloadState.QUEUED) {
                    GlassProgressBar(
                        progress = entry.progress,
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
                    text = entry.meta.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = Ivory,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                entry.meta.subtitle?.takeIf { it.isNotBlank() }?.let { subtitle ->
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
                    text = when (entry.state) {
                        DownloadState.DONE -> "Saved offline · ${formatBytes(entry.bytes)}"
                        DownloadState.DOWNLOADING -> "Downloading ${(entry.progress * 100).toInt()}% · ${formatBytes(entry.bytes)} of ${formatBytes(entry.totalBytes)}"
                        DownloadState.QUEUED -> "Waiting to download…"
                        DownloadState.FAILED -> entry.error ?: "Download failed"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = when (entry.state) {
                        DownloadState.DONE -> Champagne
                        DownloadState.FAILED -> TextTertiary
                        else -> TextSecondary
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(6.dp))
            when (entry.state) {
                DownloadState.DONE -> GlassIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Remove download of ${entry.meta.title}",
                    onClick = onRemove,
                    size = 34.dp,
                    iconSize = 16.dp,
                    fillAlpha = 0.4f,
                )
                DownloadState.DOWNLOADING, DownloadState.QUEUED -> GlassIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Cancel download of ${entry.meta.title}",
                    onClick = onCancel,
                    size = 34.dp,
                    iconSize = 16.dp,
                    fillAlpha = 0.4f,
                )
                DownloadState.FAILED -> GlassIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "Remove failed download",
                    onClick = onRetry,
                    size = 34.dp,
                    iconSize = 16.dp,
                    fillAlpha = 0.4f,
                )
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes <= 0L -> "0 MB"
    bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.0f MB", bytes / (1024.0 * 1024.0))
    else -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
}
