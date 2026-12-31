package com.atlas.stream.ui.youtube

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.atlas.stream.data.model.PlaybackRequest
import com.atlas.stream.data.youtube.YouTubeStream
import com.atlas.stream.data.youtube.YouTubeVideo
import com.atlas.stream.ui.components.GlassPanel
import com.atlas.stream.ui.components.GlassPillButton
import com.atlas.stream.ui.components.ObsidianBackground
import com.atlas.stream.ui.components.PrimaryPillButton
import com.atlas.stream.ui.player.PlayerScreen
import com.atlas.stream.ui.rememberContainer
import com.atlas.stream.ui.theme.Champagne
import com.atlas.stream.ui.theme.Ivory
import com.atlas.stream.ui.theme.TextSecondary

private sealed interface PlaybackPhase {
    data object Loading : PlaybackPhase
    data class Ready(val stream: YouTubeStream) : PlaybackPhase
    data class Failed(val message: String) : PlaybackPhase
    data object Embedded : PlaybackPhase
}

/**
 * Resolves ad-free direct streams for a YouTube video, then plays them with the Atlas Media3 player.
 * If YouTube refuses the direct stream, the user can fall back to the embedded WebView player.
 */
@Composable
fun YouTubePlaybackScreen(video: YouTubeVideo, onBack: () -> Unit) {
    val container = rememberContainer()
    var phase by remember(video.id) { mutableStateOf<PlaybackPhase>(PlaybackPhase.Loading) }
    var attempt by remember(video.id) { mutableIntStateOf(0) }

    LaunchedEffect(video.id, attempt) {
        phase = PlaybackPhase.Loading
        phase = try {
            PlaybackPhase.Ready(container.youTubeRepository.resolveStream(video.id))
        } catch (error: Exception) {
            PlaybackPhase.Failed(error.message ?: "YouTube did not return a playable stream.")
        }
    }

    when (val current = phase) {
        is PlaybackPhase.Ready -> {
            val stream = current.stream
            PlayerScreen(
                request = PlaybackRequest(
                    itemId = "youtube:${video.id}",
                    externalUrl = stream.videoUrl,
                    externalAudioUrl = stream.audioUrl,
                    externalTitle = video.title,
                    externalSubtitle = listOfNotNull(
                        video.channel.takeIf { it.isNotBlank() },
                        stream.qualityLabel?.takeIf { it.isNotBlank() } ?: "YouTube",
                    ).joinToString(" · "),
                    externalUserAgent = YOU_TUBE_VR_USER_AGENT,
                ),
                onBack = onBack,
            )
        }

        PlaybackPhase.Embedded -> YouTubePlayerScreen(video = video, onBack = onBack)

        PlaybackPhase.Loading -> {
            BackHandler { onBack() }
            ObsidianBackground {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(
                        color = Champagne,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(42.dp),
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = video.title.ifBlank { "YouTube video" },
                        style = MaterialTheme.typography.titleMedium,
                        color = Ivory,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Getting the video stream...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }
        }

        is PlaybackPhase.Failed -> {
            BackHandler { onBack() }
            ObsidianBackground {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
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
                                text = "Could not play this video",
                                style = MaterialTheme.typography.titleLarge,
                                color = Ivory,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = current.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(22.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                GlassPillButton(
                                    text = "Back",
                                    icon = Icons.Rounded.ArrowBack,
                                    onClick = onBack,
                                )
                                PrimaryPillButton(
                                    text = "Try again",
                                    icon = Icons.Rounded.Refresh,
                                    onClick = { attempt++ },
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            GlassPillButton(
                                text = "Play with embedded player (has ads)",
                                icon = Icons.Rounded.SmartDisplay,
                                onClick = { phase = PlaybackPhase.Embedded },
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val YOU_TUBE_VR_USER_AGENT =
    "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
