package com.atlas.stream.ui.storage

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.atlas.stream.data.model.PlaybackRequest
import com.atlas.stream.data.repository.LocalVideo
import com.atlas.stream.ui.AtlasViewModels
import com.atlas.stream.ui.components.AtlasEmptyState
import com.atlas.stream.ui.components.EyebrowText
import com.atlas.stream.ui.components.GlassIconButton
import com.atlas.stream.ui.components.GlassPanel
import com.atlas.stream.ui.components.GlassPillButton
import com.atlas.stream.ui.components.ObsidianBackground
import com.atlas.stream.ui.components.PrimaryPillButton
import com.atlas.stream.ui.player.PlayerScreen
import com.atlas.stream.ui.rememberContainer
import com.atlas.stream.ui.theme.Champagne
import com.atlas.stream.ui.theme.Ivory
import com.atlas.stream.ui.theme.Obsidian
import com.atlas.stream.ui.theme.TextSecondary
import com.atlas.stream.util.formatClock
import java.util.Locale

/** "My storage" session: lists the videos on this device and plays them. */
@Composable
fun LocalStorageScreen(onSwitchMode: () -> Unit) {
    val context = LocalContext.current
    val container = rememberContainer()
    val viewModel: LocalStorageViewModel = viewModel(factory = AtlasViewModels.localStorage(container))
    val state by viewModel.state.collectAsStateWithLifecycle()
    var hasPermission by remember { mutableStateOf(hasVideoPermission(context)) }
    var deniedOnce by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf<LocalVideo?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        val granted = hasVideoPermission(context)
        hasPermission = granted
        deniedOnce = !granted
        if (granted) viewModel.refresh()
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) launcher.launch(requiredPermissions())
    }
    LaunchedEffect(hasPermission) {
        if (hasPermission) viewModel.refresh()
    }
    // Permission may change in the system settings while the app is in the background.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = hasVideoPermission(context)
                if (granted != hasPermission) hasPermission = granted
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val current = playing
    if (current != null) {
        PlayerScreen(
            request = PlaybackRequest(
                itemId = "local:${current.id}",
                externalUrl = current.uri.toString(),
                externalTitle = current.title,
            ),
            onBack = { playing = null },
        )
        return
    }

    // The system back button returns to the session choice screen instead of closing the app.
    BackHandler { onSwitchMode() }

    ObsidianBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton(
                        icon = Icons.Rounded.ArrowBack,
                        contentDescription = "Switch session",
                        onClick = onSwitchMode,
                        size = 42.dp,
                        iconSize = 20.dp,
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        EyebrowText("On this device")
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "My storage",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Ivory,
                        )
                    }
                    GlassIconButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = "Refresh device videos",
                        onClick = { if (hasPermission) viewModel.refresh() },
                        size = 42.dp,
                        iconSize = 20.dp,
                    )
                }
                if (hasPermission && state.videos.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "${state.videos.size} ${if (state.videos.size == 1) "video" else "videos"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                    )
                }
                Spacer(Modifier.height(8.dp))
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when {
                    !hasPermission -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(horizontal = 20.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            GlassPanel(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(26.dp),
                                fillTopAlpha = 0.62f,
                                fillBottomAlpha = 0.46f,
                                borderAlpha = 0.16f,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.VideoLibrary,
                                        contentDescription = null,
                                        tint = Champagne,
                                        modifier = Modifier.size(34.dp),
                                    )
                                    Spacer(Modifier.height(14.dp))
                                    Text(
                                        text = "Allow access to your videos",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = Ivory,
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = "Atlas needs your permission to list the videos on this device.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary,
                                    )
                                    Spacer(Modifier.height(20.dp))
                                    PrimaryPillButton(
                                        text = if (deniedOnce) "Open settings" else "Allow access",
                                        icon = Icons.Rounded.VideoLibrary,
                                        onClick = {
                                            if (deniedOnce) {
                                                openAppSettings(context)
                                            } else {
                                                launcher.launch(requiredPermissions())
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }

                    state.loading && state.videos.isEmpty() -> {
                        CircularProgressIndicator(
                            color = Champagne,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(40.dp),
                        )
                    }

                    state.error != null -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(horizontal = 20.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            AtlasEmptyState(
                                icon = Icons.Rounded.VideoLibrary,
                                title = "Could not read your videos",
                                message = state.error.orEmpty(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(12.dp))
                            GlassPillButton(
                                text = "Try again",
                                icon = Icons.Rounded.Refresh,
                                onClick = { viewModel.refresh() },
                            )
                        }
                    }

                    state.videos.isEmpty() -> {
                        AtlasEmptyState(
                            icon = Icons.Rounded.VideoLibrary,
                            title = "No videos on this device",
                            message = "Videos saved in your device storage or gallery will appear here.",
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 40.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(state.videos, key = { it.id }) { video ->
                                LocalVideoRow(
                                    video = video,
                                    onClick = { playing = video },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalVideoRow(video: LocalVideo, onClick: () -> Unit) {
    GlassPanel(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        fillTopAlpha = 0.56f,
        fillBottomAlpha = 0.44f,
        onClick = onClick,
        onClickLabel = "Play ${video.title}",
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
                    .clip(RoundedCornerShape(14.dp))
                    .background(Champagne.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Champagne,
                    modifier = Modifier.size(26.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = Ivory,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = buildList {
                        if (video.durationMs > 0L) add(formatClock(video.durationMs))
                        if (video.sizeBytes > 0L) add(formatFileSize(video.sizeBytes))
                    }.joinToString(" · ").ifBlank { "Video" },
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Ivory.copy(alpha = 0.92f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Obsidian,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

private fun requiredPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_VIDEO,
        "android.permission.READ_MEDIA_VISUAL_USER_SELECTED",
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun hasVideoPermission(context: Context): Boolean {
    fun granted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    return when {
        Build.VERSION.SDK_INT >= 34 ->
            granted(Manifest.permission.READ_MEDIA_VIDEO) ||
                granted("android.permission.READ_MEDIA_VISUAL_USER_SELECTED")
        Build.VERSION.SDK_INT >= 33 -> granted(Manifest.permission.READ_MEDIA_VIDEO)
        else -> granted(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
}

private fun openAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private fun formatFileSize(bytes: Long): String = when {
    bytes >= 1_000_000_000L -> String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
    bytes >= 1_000_000L -> String.format(Locale.US, "%.0f MB", bytes / 1_000_000.0)
    else -> String.format(Locale.US, "%.0f KB", bytes / 1_000.0)
}
