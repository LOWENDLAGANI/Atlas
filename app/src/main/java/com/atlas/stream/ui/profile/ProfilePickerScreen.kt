package com.atlas.stream.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atlas.stream.data.repository.ViewerProfile
import com.atlas.stream.ui.components.GlassPanel
import com.atlas.stream.ui.components.GlassPillButton
import com.atlas.stream.ui.components.ObsidianBackground
import com.atlas.stream.ui.components.PrimaryPillButton
import com.atlas.stream.ui.rememberContainer
import com.atlas.stream.ui.theme.Champagne
import com.atlas.stream.ui.theme.EditorialSerif
import com.atlas.stream.ui.theme.Ivory
import com.atlas.stream.ui.theme.TextSecondary
import com.atlas.stream.ui.theme.TextTertiary

/** "Who's watching?" screen. Each profile keeps its own My List, history and progress. */
@Composable
fun ProfilePickerScreen() {
    val container = rememberContainer()
    val repository = container.profileRepository
    val profiles by repository.profiles.collectAsStateWithLifecycle()
    val current by repository.current.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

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
            Text(
                text = "Who's watching?",
                style = MaterialTheme.typography.displaySmall.copy(fontFamily = EditorialSerif),
                color = Ivory,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Each profile keeps its own My List, history and progress.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(34.dp))

            profiles.chunked(2).forEach { rowProfiles ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    rowProfiles.forEach { profile ->
                        ProfileTile(
                            profile = profile,
                            selected = current?.id == profile.id,
                            onClick = { repository.select(profile) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (rowProfiles.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            if (adding) {
                GlassPanel(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    borderAlpha = 0.2f,
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = "New profile",
                            style = MaterialTheme.typography.titleMedium,
                            color = Ivory,
                        )
                        Spacer(Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.07f))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            if (newName.isEmpty()) {
                                Text(
                                    text = "Name",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = TextTertiary,
                                )
                            }
                            BasicTextField(
                                value = newName,
                                onValueChange = { if (it.length <= 24) newName = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ivory),
                                cursorBrush = SolidColor(Champagne),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            GlassPillButton(
                                text = "Cancel",
                                icon = Icons.Rounded.Add,
                                onClick = {
                                    adding = false
                                    newName = ""
                                },
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            )
                            PrimaryPillButton(
                                text = "Create",
                                icon = Icons.Rounded.Check,
                                onClick = {
                                    if (newName.isNotBlank()) {
                                        repository.addProfile(newName)
                                        adding = false
                                        newName = ""
                                    }
                                },
                                enabled = newName.isNotBlank(),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            } else {
                ProfileTile(
                    profile = null,
                    selected = false,
                    onClick = { adding = true },
                    modifier = Modifier.width(170.dp),
                )
            }

            if (current != null) {
                Spacer(Modifier.height(26.dp))
                GlassPillButton(
                    text = "Keep current profile",
                    icon = Icons.Rounded.Check,
                    onClick = { repository.dismissPicker() },
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                )
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun ProfileTile(
    profile: ViewerProfile?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(28.dp))
                .then(
                    if (profile == null) {
                        Modifier.background(Color.White.copy(alpha = 0.07f))
                    } else {
                        Modifier.background(Brush.linearGradient(avatarColors(profile.color)))
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (profile == null) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Add profile",
                    tint = TextSecondary,
                    modifier = Modifier.size(34.dp),
                )
            } else {
                Text(
                    text = initials(profile.name),
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = EditorialSerif,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = Color(0xFF141414),
                )
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF141414).copy(alpha = 0.8f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Current profile",
                        tint = Champagne,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = profile?.name ?: "Add profile",
            style = MaterialTheme.typography.titleSmall,
            color = if (profile == null) TextSecondary else Ivory,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

private fun initials(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        parts.isEmpty() -> "?"
        parts.size == 1 -> parts[0].take(2).uppercase()
        else -> (parts[0].take(1) + parts[1].take(1)).uppercase()
    }
}

private fun avatarColors(color: String): List<Color> = when (color) {
    "mist" -> listOf(Color(0xFFBFD0E4), Color(0xFF7F97B5))
    "sage" -> listOf(Color(0xFFC7DDBE), Color(0xFF7E9E76))
    "coral" -> listOf(Color(0xFFF2C1AE), Color(0xFFC98068))
    "lilac" -> listOf(Color(0xFFD8C6E8), Color(0xFF9C84B5))
    else -> listOf(Color(0xFFF3E4C2), Color(0xFFD6B877))
}
