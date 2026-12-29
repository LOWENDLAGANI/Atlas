package com.atlas.stream.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.atlas.stream.ui.theme.Champagne
import com.atlas.stream.ui.theme.Ink

enum class AtlasTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    HOME("home", "Home", Icons.Outlined.Home, Icons.Rounded.Home),
    SEARCH("search", "Search", Icons.Outlined.Search, Icons.Rounded.Search),
    LIBRARY("library", "Library", Icons.Outlined.Bookmarks, Icons.Rounded.Bookmarks),
}

/** Floating glass pill with three tabs. The selected tab expands into a champagne pill. */
@Composable
fun AtlasBottomBar(
    currentRoute: String?,
    onSelect: (AtlasTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassPanel(
        modifier = modifier
            .padding(horizontal = 30.dp)
            .navigationBarsPadding()
            .padding(bottom = 10.dp)
            .fillMaxWidth(),
        shape = RoundedCornerShape(32.dp),
        fillTopAlpha = 0.78f,
        fillBottomAlpha = 0.62f,
        borderAlpha = 0.2f,
    ) {
        Row(
            modifier = Modifier
                .padding(6.dp)
                .height(54.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AtlasTab.entries.forEach { tab ->
                val selected = currentRoute == tab.route
                val tint by animateColorAsState(
                    targetValue = if (selected) Ink else Color.White.copy(alpha = 0.7f),
                    animationSpec = tween(240),
                    label = "tabTint",
                )
                val fill by animateColorAsState(
                    targetValue = if (selected) Champagne else Color.Transparent,
                    animationSpec = tween(240),
                    label = "tabFill",
                )
                val shape = RoundedCornerShape(26.dp)
                val interaction = remember(tab) { MutableInteractionSource() }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(shape)
                        .background(fill)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClickLabel = tab.label,
                        ) { onSelect(tab) },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.icon,
                            contentDescription = tab.label,
                            tint = tint,
                            modifier = Modifier.size(21.dp),
                        )
                        AnimatedVisibility(
                            visible = selected,
                            enter = fadeIn(tween(200)) + expandHorizontally(tween(220)),
                            exit = fadeOut(tween(120)) + shrinkHorizontally(tween(160)),
                        ) {
                            Text(
                                text = tab.label,
                                color = Ink,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}
