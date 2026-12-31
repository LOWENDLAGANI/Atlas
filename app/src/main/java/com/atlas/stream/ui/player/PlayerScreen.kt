package com.atlas.stream.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.atlas.stream.data.model.PlaybackRequest
import com.atlas.stream.ui.AtlasViewModels
import com.atlas.stream.ui.components.Artwork
import com.atlas.stream.ui.components.AtlasChoiceChip
import com.atlas.stream.ui.components.EyebrowText
import com.atlas.stream.ui.components.GlassIconButton
import com.atlas.stream.ui.components.GlassPanel
import com.atlas.stream.ui.components.GlassPillButton
import com.atlas.stream.ui.components.PrimaryPillButton
import com.atlas.stream.ui.components.glassBorder
import com.atlas.stream.ui.rememberContainer
import com.atlas.stream.ui.theme.Champagne
import com.atlas.stream.ui.theme.Ivory
import com.atlas.stream.ui.theme.Obsidian
import com.atlas.stream.ui.theme.TextSecondary
import com.atlas.stream.util.formatClock
import com.atlas.stream.util.formatSpeed
import kotlinx.coroutines.delay
import kotlin.math.abs

private val PLAYBACK_SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
private const val UP_NEXT_SECONDS = 10

private enum class PlayerSheet { SPEED, TRACKS }

/**
 * Full-screen custom Media3 player:
 * play/pause, 10s skip, double-tap seek, screen lock, scrubbable timeline, speed sheet,
 * quality/track/source sheet, skip intro, next-episode card with auto-play,
 * automatic progress saving.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    request: PlaybackRequest,
    onBack: () -> Unit,
) {
    val container = rememberContainer()
    val viewModel: PlayerViewModel = viewModel(factory = AtlasViewModels.player(container, request))
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var sheet by remember { mutableStateOf<PlayerSheet?>(null) }
    var lastSheet by remember { mutableStateOf<PlayerSheet?>(null) }
    var scrubMs by remember { mutableStateOf<Long?>(null) }
    var locked by remember { mutableStateOf(false) }
    var seekFlash by remember { mutableStateOf<Int?>(null) }
    var upNextDismissed by remember { mutableStateOf(false) }
    var upNextCountdown by remember { mutableIntStateOf(UP_NEXT_SECONDS) }

    // Immersive mode and keep-screen-on while the player is on screen.
    DisposableEffect(view) {
        val window = view.context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        view.keepScreenOn = true
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            view.keepScreenOn = false
        }
    }

    // Pause and save when the app goes to the background.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) viewModel.onBackground()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler {
        if (locked) locked = false else onBack()
    }

    // Auto-hide the controls while playing. Any control interaction resets the timer.
    LaunchedEffect(controlsVisible, ui.isPlaying, interactionTick, sheet, ui.ended) {
        if (sheet != null || ui.ended || ui.error != null || locked) return@LaunchedEffect
        if (controlsVisible && ui.isPlaying) {
            delay(4000)
            controlsVisible = false
        }
    }
    LaunchedEffect(ui.ended) {
        if (ui.ended) controlsVisible = true
    }
    // Reset the next-episode card for every new episode.
    LaunchedEffect(ui.upNext?.episodeId) {
        upNextDismissed = false
    }
    // Short feedback for a double-tap seek. The tick restarts the timer on a repeated tap.
    LaunchedEffect(seekFlash, interactionTick) {
        if (seekFlash != null) {
            delay(650)
            seekFlash = null
        }
    }
    // Next-episode countdown: starts when the card shows (last minute or end of the episode)
    // and runs only while the video plays or has ended. Pausing the video pauses the countdown.
    val showUpNextCard = ui.upNext != null && ui.upNextWindow && !upNextDismissed && ui.error == null
    val countdownActive = showUpNextCard && (ui.isPlaying || ui.ended) && !locked
    LaunchedEffect(countdownActive, ui.upNext?.episodeId) {
        if (!countdownActive) return@LaunchedEffect
        upNextCountdown = UP_NEXT_SECONDS
        while (upNextCountdown > 0) {
            delay(1000)
            upNextCountdown -= 1
        }
        viewModel.playNext()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        AndroidView(
            factory = { context ->
                PlayerView(context).apply {
                    useController = false
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    player = viewModel.player
                }
            },
            update = { playerView -> playerView.player = viewModel.player },
            modifier = Modifier.fillMaxSize(),
        )

        // Tap layer below the controls: show or hide the overlay. Double tap seeks 10 seconds.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(locked) {
                    detectTapGestures(
                        onTap = {
                            if (!locked) {
                                controlsVisible = !controlsVisible
                                interactionTick++
                            }
                        },
                        onDoubleTap = { offset ->
                            if (!locked) {
                                val forward = offset.x > size.width / 2f
                                viewModel.seekBy(if (forward) 10_000L else -10_000L)
                                seekFlash = if (forward) 10 else -10
                                interactionTick++
                            }
                        },
                    )
                },
        )

        // Buffering spinner stays visible even when controls are hidden.
        if ((ui.isBuffering || ui.loading) && ui.error == null) {
            CircularProgressIndicator(
                color = Champagne,
                strokeWidth = 2.5.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(44.dp),
            )
        }

        AnimatedVisibility(
            visible = controlsVisible && !locked && ui.error == null && !ui.loading,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(260)),
            modifier = Modifier.fillMaxSize(),
        ) {
            PlayerControls(
                ui = ui,
                scrubMs = scrubMs,
                onScrub = { scrubMs = it },
                onSeekTo = { target -> viewModel.seekTo(target); interactionTick++ },
                onBack = onBack,
                onClose = {
                    controlsVisible = false
                    interactionTick++
                },
                onTogglePlay = {
                    viewModel.togglePlayPause()
                    interactionTick++
                },
                onSeekBy = { delta ->
                    viewModel.seekBy(delta)
                    seekFlash = if (delta > 0) 10 else -10
                    interactionTick++
                },
                onLock = {
                    locked = true
                    sheet = null
                },
                onOpenQuality = {
                    lastSheet = PlayerSheet.TRACKS
                    sheet = PlayerSheet.TRACKS
                    interactionTick++
                },
                onOpenSpeed = {
                    lastSheet = PlayerSheet.SPEED
                    sheet = PlayerSheet.SPEED
                    interactionTick++
                },
            )
        }

        // Double-tap seek feedback.
        AnimatedVisibility(
            visible = seekFlash != null,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(300)),
            modifier = Modifier.align(if ((seekFlash ?: 0) > 0) Alignment.CenterEnd else Alignment.CenterStart),
        ) {
            val forward = (seekFlash ?: 0) > 0
            Column(
                modifier = Modifier
                    .padding(horizontal = 26.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = if (forward) Icons.Rounded.Forward10 else Icons.Rounded.Replay10,
                    contentDescription = null,
                    tint = Ivory,
                    modifier = Modifier.size(30.dp),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (forward) "+10 s" else "-10 s",
                    style = MaterialTheme.typography.labelMedium,
                    color = Ivory,
                )
            }
        }

        // Skip intro button, above the timeline on the left.
        val skipIntroVisible = ui.showSkipIntro && !locked && ui.error == null && ui.introEndMs != null
        AnimatedVisibility(
            visible = skipIntroVisible,
            enter = fadeIn(tween(260)) + slideInVertically(tween(260)) { it / 2 },
            exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(start = 18.dp, bottom = 118.dp),
        ) {
            GlassPillButton(
                text = "Skip intro",
                icon = Icons.Rounded.SkipNext,
                onClick = {
                    viewModel.skipIntro()
                    interactionTick++
                },
            )
        }

        // Next-episode card with countdown, above the timeline on the right.
        AnimatedVisibility(
            visible = showUpNextCard && !locked,
            enter = fadeIn(tween(300)) + slideInVertically(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) { it },
            exit = fadeOut(tween(220)) + slideOutVertically(tween(220)) { it },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 22.dp),
        ) {
            ui.upNext?.let { next ->
                UpNextCard(
                    next = next,
                    countdown = upNextCountdown,
                    onWatchNow = { viewModel.playNext() },
                    onDismiss = { upNextDismissed = true },
                )
            }
        }

        // Screen lock: one small unlock pill.
        AnimatedVisibility(
            visible = locked,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(200)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 28.dp),
        ) {
            GlassPillButton(
                text = "Unlock screen",
                icon = Icons.Rounded.LockOpen,
                onClick = { locked = false },
            )
        }

        // Error panel
        ui.error?.let { message ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.68f))
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                GlassPanel(
                    shape = RoundedCornerShape(28.dp),
                    borderAlpha = 0.2f,
                    modifier = Modifier.widthIn(max = 440.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 26.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = Champagne,
                            modifier = Modifier.size(30.dp),
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Playback stopped",
                            style = MaterialTheme.typography.titleLarge,
                            color = Ivory,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(22.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            GlassPillButton(
                                text = "Back",
                                icon = Icons.Rounded.ArrowBack,
                                onClick = onBack,
                            )
                            PrimaryPillButton(
                                text = "Try again",
                                icon = Icons.Rounded.Refresh,
                                onClick = {
                                    controlsVisible = true
                                    viewModel.retry()
                                },
                            )
                        }
                    }
                }
            }
        }

        // ---- Speed / tracks sheet ----
        AnimatedVisibility(
            visible = sheet != null,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(200)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { sheet = null },
            )
        }
        AnimatedVisibility(
            visible = sheet != null,
            enter = slideInVertically(
                animationSpec = spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow),
                initialOffsetY = { it },
            ) + fadeIn(tween(180)),
            exit = slideOutVertically(tween(220)) { it } + fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            lastSheet?.let { active ->
                PlayerSheetPanel(
                    sheet = active,
                    ui = ui,
                    viewModel = viewModel,
                    onDismiss = { sheet = null },
                )
            }
        }
    }
}

@Composable
private fun UpNextCard(
    next: UpNextInfo,
    countdown: Int,
    onWatchNow: () -> Unit,
    onDismiss: () -> Unit,
) {
    GlassPanel(
        modifier = Modifier.width(310.dp),
        shape = RoundedCornerShape(24.dp),
        tint = Color(0xFF26262B),
        fillTopAlpha = 0.92f,
        fillBottomAlpha = 0.86f,
        borderAlpha = 0.22f,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(width = 96.dp, height = 58.dp)
                        .clip(RoundedCornerShape(14.dp)),
                ) {
                    Artwork(
                        model = next.thumbnailUrl,
                        contentDescription = next.title,
                        fallbackTitle = next.code,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    EyebrowText("Next episode", color = Champagne)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = next.code,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                    )
                    Text(
                        text = next.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = Ivory,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                GlassIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Do not play the next episode",
                    onClick = onDismiss,
                    size = 30.dp,
                    iconSize = 15.dp,
                    fillAlpha = 0.4f,
                )
            }
            Spacer(Modifier.height(12.dp))
            PrimaryPillButton(
                text = "Play next in ${countdown.coerceAtLeast(0)} s",
                icon = Icons.Rounded.SkipNext,
                onClick = onWatchNow,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun PlayerControls(
    ui: PlayerUiState,
    scrubMs: Long?,
    onScrub: (Long?) -> Unit,
    onSeekTo: (Long) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onLock: () -> Unit,
    onOpenQuality: () -> Unit,
    onOpenSpeed: () -> Unit,
) {
    val playScale by animateFloatAsState(
        targetValue = if (ui.isPlaying) 1f else 1.04f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
        label = "playButtonScale",
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to Color.Black.copy(alpha = 0.74f),
                        0.24f to Color.Transparent,
                        0.66f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.86f),
                    ),
                ),
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 10.dp),
        ) {
            // Top bar: back, title, quality pill, speed pill, lock
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(
                    icon = Icons.Rounded.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = ui.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = Ivory,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    ui.subtitle?.takeIf { it.isNotBlank() }?.let { subtitle ->
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.64f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                PlayerPill(
                    text = ui.selectedQualityHeight?.let { "${it}p" } ?: "Auto",
                    onClick = onOpenQuality,
                )
                Spacer(Modifier.width(8.dp))
                PlayerPill(
                    text = formatSpeed(ui.speed),
                    onClick = onOpenSpeed,
                )
                Spacer(Modifier.width(8.dp))
                GlassIconButton(
                    icon = Icons.Rounded.Lock,
                    contentDescription = "Lock screen",
                    onClick = onLock,
                    size = 38.dp,
                    iconSize = 18.dp,
                )
            }

            // Center transport controls
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                ) {
                    GlassIconButton(
                        icon = Icons.Rounded.Replay10,
                        contentDescription = "Back 10 seconds",
                        onClick = { onSeekBy(-10_000L) },
                        size = 54.dp,
                        iconSize = 26.dp,
                    )
                    // Big ivory play / pause button
                    Box(
                        modifier = Modifier
                            .size(78.dp)
                            .graphicsLayer {
                                scaleX = playScale
                                scaleY = playScale
                            }
                            .clip(CircleShape)
                            .background(
                                Brush.verticalGradient(listOf(Color(0xFFFCF9F2), Color(0xFFE4DCCC))),
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(color = Obsidian),
                                onClick = onTogglePlay,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = when {
                                ui.ended -> Icons.Rounded.Replay
                                ui.isPlaying -> Icons.Rounded.Pause
                                else -> Icons.Rounded.PlayArrow
                            },
                            contentDescription = if (ui.isPlaying) "Pause" else "Play",
                            tint = Obsidian,
                            modifier = Modifier.size(38.dp),
                        )
                    }
                    GlassIconButton(
                        icon = Icons.Rounded.Forward10,
                        contentDescription = "Forward 10 seconds",
                        onClick = { onSeekBy(10_000L) },
                        size = 54.dp,
                        iconSize = 26.dp,
                    )
                }
            }

            // Timeline
            val duration = ui.durationMs.coerceAtLeast(0L)
            val shown = (scrubMs ?: ui.positionMs).coerceIn(0L, if (duration > 0L) duration else Long.MAX_VALUE)
            Column(modifier = Modifier.fillMaxWidth()) {
                Slider(
                    value = if (duration > 0L) shown.toFloat() else 0f,
                    onValueChange = { value -> onScrub(value.toLong()) },
                    onValueChangeFinished = {
                        onSeekTo(scrubMs ?: ui.positionMs)
                        onScrub(null)
                    },
                    valueRange = 0f..(if (duration > 0L) duration.toFloat() else 1f),
                    colors = SliderDefaults.colors(
                        thumbColor = Ivory,
                        activeTrackColor = Champagne,
                        inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                        activeTickColor = Color.Transparent,
                        inactiveTickColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatClock(shown),
                        style = MaterialTheme.typography.labelMedium,
                        color = Ivory,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = formatClock(duration),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.62f),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerPill(text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(Color.White.copy(alpha = 0.1f))
            .glassBorder(shape, alpha = 0.22f)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = Ivory,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerSheetPanel(
    sheet: PlayerSheet,
    ui: PlayerUiState,
    viewModel: PlayerViewModel,
    onDismiss: () -> Unit,
) {
    GlassPanel(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        tint = Color(0xFF26262B),
        fillTopAlpha = 0.95f,
        fillBottomAlpha = 0.9f,
        borderAlpha = 0.22f,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 22.dp, end = 22.dp, top = 12.dp, bottom = 22.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.28f)),
            )
            Spacer(Modifier.height(16.dp))
            when (sheet) {
                PlayerSheet.SPEED -> {
                    Text(
                        text = "Playback speed",
                        style = MaterialTheme.typography.titleLarge,
                        color = Ivory,
                    )
                    Spacer(Modifier.height(14.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PLAYBACK_SPEEDS.forEach { speed ->
                            AtlasChoiceChip(
                                text = formatSpeed(speed),
                                selected = abs(ui.speed - speed) < 0.01f,
                                onClick = { viewModel.setSpeed(speed) },
                            )
                        }
                    }
                }

                PlayerSheet.TRACKS -> {
                    Text(
                        text = "Quality & tracks",
                        style = MaterialTheme.typography.titleLarge,
                        color = Ivory,
                    )
                    Spacer(Modifier.height(14.dp))
                    Column(
                        modifier = Modifier
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        SheetSection(title = "Quality") {
                            AtlasChoiceChip(
                                text = "Auto",
                                selected = ui.selectedQualityHeight == null,
                                onClick = { viewModel.selectQuality(null) },
                            )
                            ui.videoQualities.forEach { quality ->
                                AtlasChoiceChip(
                                    text = quality.label,
                                    selected = ui.selectedQualityHeight == quality.height,
                                    onClick = { viewModel.selectQuality(quality.height) },
                                )
                            }
                        }
                        if (ui.audioTracks.size > 1) {
                            SheetSection(title = "Audio") {
                                ui.audioTracks.forEach { track ->
                                    AtlasChoiceChip(
                                        text = track.label,
                                        selected = ui.selectedAudioId == track.id,
                                        onClick = { viewModel.selectAudio(track) },
                                    )
                                }
                            }
                        }
                        if (ui.textTracks.isNotEmpty()) {
                            SheetSection(title = "Subtitles") {
                                AtlasChoiceChip(
                                    text = "Off",
                                    selected = ui.selectedTextId == null,
                                    onClick = { viewModel.selectSubtitles(null) },
                                )
                                ui.textTracks.forEach { track ->
                                    AtlasChoiceChip(
                                        text = track.label,
                                        selected = ui.selectedTextId == track.id,
                                        onClick = { viewModel.selectSubtitles(track) },
                                    )
                                }
                            }
                        }
                        if (ui.sources.size > 1) {
                            SheetSection(title = "Source") {
                                ui.sources.forEachIndexed { index, source ->
                                    AtlasChoiceChip(
                                        text = source.displayLabel,
                                        selected = ui.selectedSourceIndex == index,
                                        onClick = {
                                            viewModel.selectSource(index)
                                            onDismiss()
                                        },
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SheetSection(title: String, content: @Composable () -> Unit) {
    Column(modifier = Modifier.padding(bottom = 18.dp)) {
        EyebrowText(title, color = TextSecondary)
        Spacer(Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            content()
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
