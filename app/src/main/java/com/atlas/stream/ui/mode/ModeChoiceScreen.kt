package com.atlas.stream.ui.mode

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atlas.stream.ui.components.EyebrowText
import com.atlas.stream.ui.components.GlassPanel
import com.atlas.stream.ui.components.ObsidianBackground
import com.atlas.stream.ui.rememberContainer
import com.atlas.stream.ui.theme.Champagne
import com.atlas.stream.ui.theme.EditorialSerif
import com.atlas.stream.ui.theme.Ivory
import com.atlas.stream.ui.theme.TextSecondary

/** The two places to watch from in this session. */
enum class AppMode { ATLAS, STORAGE, YOUTUBE }

/** "Where do you want to watch?" screen, shown after the profile step. */
@Composable
fun ModeChoiceScreen(onSelect: (AppMode) -> Unit) {
    val container = rememberContainer()
    val profile by container.profileRepository.current.collectAsStateWithLifecycle()

    ObsidianBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(28.dp))
            profile?.let { viewer ->
                EyebrowText("${viewer.name} · Choose a source", color = Champagne)
                Spacer(Modifier.height(10.dp))
            }
            Text(
                text = "Where do you want to watch?",
                style = MaterialTheme.typography.displaySmall.copy(fontFamily = EditorialSerif),
                color = Ivory,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Choose a session. You can switch again at any time.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(34.dp))

            ModeCard(
                title = "Atlas",
                message = "The curated catalog for your account. Needs a connection.",
                icon = Icons.Rounded.Movie,
                onClick = { onSelect(AppMode.ATLAS) },
            )
            Spacer(Modifier.height(16.dp))
            ModeCard(
                title = "My storage",
                message = "Play the videos saved on this device. No connection needed.",
                icon = Icons.Rounded.VideoLibrary,
                onClick = { onSelect(AppMode.STORAGE) },
            )
            Spacer(Modifier.height(16.dp))
            ModeCard(
                title = "YouTube",
                message = "Search YouTube or paste a link. Plays in YouTube's embedded player.",
                icon = Icons.Rounded.OndemandVideo,
                onClick = { onSelect(AppMode.YOUTUBE) },
            )
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun ModeCard(
    title: String,
    message: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    GlassPanel(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        fillTopAlpha = 0.66f,
        fillBottomAlpha = 0.46f,
        borderAlpha = 0.18f,
        onClick = onClick,
        onClickLabel = title,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Champagne,
                modifier = Modifier.size(34.dp),
            )
            Spacer(Modifier.size(16.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = Ivory,
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}
