package com.atlas.stream.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val AtlasColorScheme = darkColorScheme(
    primary = Champagne,
    onPrimary = Ink,
    primaryContainer = ChampagneSoft,
    onPrimaryContainer = Ink,
    secondary = Mist,
    onSecondary = Ink,
    background = Obsidian,
    onBackground = TextPrimary,
    surface = ObsidianRaised,
    onSurface = TextPrimary,
    surfaceVariant = GlassTintLight,
    onSurfaceVariant = TextSecondary,
    outline = Hairline,
    outlineVariant = Color(0x14FFFFFF),
    scrim = Color(0xFF000000),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF2A0B08),
)

/** Atlas is dark-only: frosted obsidian glass with warm ivory type. */
@Composable
fun AtlasTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AtlasColorScheme,
        typography = AtlasTypography,
        content = content,
    )
}
