package com.atlas.stream.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atlas.stream.data.model.CatalogItem
import com.atlas.stream.ui.theme.Champagne
import com.atlas.stream.ui.theme.Ivory
import com.atlas.stream.ui.theme.Obsidian
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Full-bleed hero pager with:
 * - auto-advance that pauses while the user drags,
 * - vertical rail indicators on the right edge (animated pill height).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HeroCarousel(
    items: List<CatalogItem>,
    onPlay: (CatalogItem) -> Unit,
    onDetails: (CatalogItem) -> Unit,
    modifier: Modifier = Modifier,
    onTrailer: (CatalogItem) -> Unit = {},
) {
    if (items.isEmpty()) return

    val pagerState = rememberPagerState(pageCount = { items.size })
    val scope = rememberCoroutineScope()
    val isDragged by pagerState.interactionSource.collectIsDraggedAsState()

    LaunchedEffect(items.size, isDragged) {
        if (items.size <= 1 || isDragged) return@LaunchedEffect
        while (true) {
            delay(6500)
            val next = (pagerState.currentPage + 1) % items.size
            pagerState.animateScrollToPage(next)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(0.72f),
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val item = items[page]
            HeroPage(
                item = item,
                active = page == pagerState.currentPage,
                onPlay = { onPlay(item) },
                onDetails = { onDetails(item) },
                onTrailer = { onTrailer(item) },
            )
        }

        // Readability scrims: top for the wordmark, bottom to melt the image into the page.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xE60E0E0F), Color(0x880E0E0F), Color.Transparent),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Transparent,
                            Obsidian.copy(alpha = 0.62f),
                            Obsidian.copy(alpha = 0.94f),
                            Obsidian,
                        ),
                    ),
                ),
        )

        // Vertical rail indicators
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 6.dp)
                .padding(top = 30.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            repeat(items.size) { index ->
                val selected = pagerState.currentPage == index
                val height by animateDpAsState(
                    targetValue = if (selected) 24.dp else 7.dp,
                    animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
                    label = "railHeight",
                )
                val color by animateColorAsState(
                    targetValue = if (selected) Champagne else Color.White.copy(alpha = 0.32f),
                    animationSpec = tween(260),
                    label = "railColor",
                )
                Box(
                    modifier = Modifier
                        .width(24.dp)
                        .height(28.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            scope.launch { pagerState.animateScrollToPage(index) }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(height)
                            .clip(CircleShape)
                            .background(color),
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroPage(
    item: CatalogItem,
    active: Boolean,
    onPlay: () -> Unit,
    onDetails: () -> Unit,
    onTrailer: () -> Unit,
) {
    // Slow Ken Burns zoom on the active hero page.
    val zoom by animateFloatAsState(
        targetValue = if (active) 1.08f else 1f,
        animationSpec = tween(durationMillis = 7000, easing = LinearEasing),
        label = "heroZoom",
    )
    Box(modifier = Modifier.fillMaxSize()) {
        Artwork(
            model = item.heroImage,
            contentDescription = item.title,
            fallbackTitle = item.title,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                },
            contentScale = ContentScale.Crop,
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 20.dp, end = 42.dp, bottom = 24.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Champagne),
                )
                EyebrowText(if (item.featured) "Atlas Featured" else item.category.label)
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = item.title,
                style = MaterialTheme.typography.displayMedium,
                color = Ivory,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(10.dp))

            val meta = listOfNotNull(
                item.ratingText?.let { "★ $it" },
                item.year?.toString(),
                item.category.singular,
                item.episodeCountLabel() ?: item.durationMinutes?.let { "$it min" },
            ).joinToString("   ·   ")
            Text(
                text = meta,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.74f),
            )

            if (item.synopsis.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = item.synopsis,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(18.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryPillButton(
                    text = "Play",
                    icon = Icons.Rounded.PlayArrow,
                    onClick = onPlay,
                    enabled = item.hasPlayableMedia,
                )
                GlassPillButton(
                    text = "Details",
                    icon = Icons.Rounded.Info,
                    onClick = onDetails,
                )
                if (!item.trailerUrl.isNullOrBlank()) {
                    GlassPillButton(
                        text = "Trailer",
                        icon = Icons.Rounded.SlowMotionVideo,
                        onClick = onTrailer,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}
