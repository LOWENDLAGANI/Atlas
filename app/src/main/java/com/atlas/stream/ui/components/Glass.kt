package com.atlas.stream.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.atlas.stream.ui.theme.Champagne
import com.atlas.stream.ui.theme.ChampagneSoft
import com.atlas.stream.ui.theme.GlassTintDark
import com.atlas.stream.ui.theme.GlassTintLight
import com.atlas.stream.ui.theme.Ink
import com.atlas.stream.ui.theme.Ivory
import com.atlas.stream.ui.theme.Obsidian
import com.atlas.stream.ui.theme.TextSecondary

private val GlassSheen = Brush.verticalGradient(
    colors = listOf(Color.White.copy(alpha = 0.08f), Color.Transparent),
    endY = 90f,
)

/** Base obsidian canvas with two very soft accent glows. */
@Composable
fun ObsidianBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF18181B), Obsidian, Color(0xFF0F0F10)),
                ),
            )
            .drawBehind {
                drawGlow(Offset(size.width * 0.88f, size.height * 0.04f), size.width * 0.95f, Champagne)
                drawGlow(Offset(size.width * 0.05f, size.height * 0.72f), size.width * 0.85f, Color(0xFF7C8FA8))
            },
        content = content,
    )
}

private fun DrawScope.drawGlow(center: Offset, radius: Float, color: Color) {
    drawRect(
        Brush.radialGradient(
            colors = listOf(color.copy(alpha = 0.075f), Color.Transparent),
            center = center,
            radius = radius,
        ),
    )
}

/**
 * Translucent dark glass panel: soft vertical tint, hairline gradient border and a top sheen.
 * When [onClick] is set, the panel gets a spring press-scale and a bounded ripple.
 */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    tint: Color = GlassTintLight,
    fillTopAlpha: Float = 0.66f,
    fillBottomAlpha: Float = 0.42f,
    borderAlpha: Float = 0.15f,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
        label = "glassPress",
    )
    val fill = Brush.verticalGradient(
        listOf(
            tint.copy(alpha = fillTopAlpha),
            GlassTintDark.copy(alpha = fillBottomAlpha),
        ),
    )
    val border = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = borderAlpha * 1.9f),
            Color.White.copy(alpha = borderAlpha * 0.4f),
            Color.White.copy(alpha = borderAlpha * 0.7f),
        ),
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(fill)
            .background(GlassSheen)
            .border(1.dp, border, shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = ripple(color = Color.White),
                        onClickLabel = onClickLabel,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            ),
        content = content,
    )
}

/** Light border for images and custom surfaces. */
fun Modifier.glassBorder(shape: Shape, alpha: Float = 0.16f): Modifier = border(
    width = 1.dp,
    brush = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = alpha * 1.9f),
            Color.White.copy(alpha = alpha * 0.4f),
            Color.White.copy(alpha = alpha * 0.7f),
        ),
    ),
    shape = shape,
)

/** High-contrast ivory pill for the primary action. */
@Composable
fun PrimaryPillButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 24.dp, vertical = 13.dp),
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow),
        label = "primaryPress",
    )
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFFFCF9F2), Color(0xFFE7E0D1))))
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = Obsidian),
                enabled = enabled,
                onClick = onClick,
            )
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        Icon(icon, contentDescription = null, tint = Obsidian, modifier = Modifier.size(20.dp))
        Text(
            text = text,
            color = Obsidian,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Translucent glass pill for secondary actions. */
@Composable
fun GlassPillButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow),
        label = "glassPillPress",
    )
    val shape = RoundedCornerShape(50)
    val fill by animateColorAsState(
        targetValue = if (selected) Champagne.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.09f),
        animationSpec = tween(220),
        label = "glassPillFill",
    )
    val contentColor = if (selected) Ink else Ivory
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(fill)
            .glassBorder(shape, alpha = if (selected) 0.12f else 0.2f)
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = Color.White),
                onClick = onClick,
            )
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(7.dp),
    ) {
        Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(18.dp))
        Text(
            text = text,
            color = contentColor,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Circular glass icon button. */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    tint: Color = Ivory,
    fillAlpha: Float = 0.6f,
) {
    GlassPanel(
        modifier = modifier.size(size),
        shape = CircleShape,
        fillTopAlpha = fillAlpha,
        fillBottomAlpha = fillAlpha * 0.6f,
        borderAlpha = 0.2f,
        onClick = onClick,
        onClickLabel = contentDescription,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier
                .size(iconSize)
                .align(Alignment.Center),
        )
    }
}

/** Pill chip used for filters, quality, speed, tracks and sources. */
@Composable
fun AtlasChoiceChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow),
        label = "chipPress",
    )
    val shape = RoundedCornerShape(50)
    val fill by animateColorAsState(
        targetValue = if (selected) Champagne else Color.White.copy(alpha = 0.07f),
        animationSpec = tween(220),
        label = "chipFill",
    )
    val foreground by animateColorAsState(
        targetValue = if (selected) Ink else Color.White.copy(alpha = 0.82f),
        animationSpec = tween(220),
        label = "chipForeground",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) Color.White.copy(alpha = 0.4f) else Color.White.copy(alpha = 0.14f),
        animationSpec = tween(220),
        label = "chipBorder",
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(fill)
            .border(1.dp, borderColor, shape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = Color.White),
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = foreground,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

/** Small, tracked-out uppercase label. */
@Composable
fun EyebrowText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Champagne,
) {
    Text(
        text = text.uppercase(),
        modifier = modifier,
        color = color,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
    )
}

/** Editorial section heading: small eyebrow above a serif title. */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (eyebrow != null) {
                EyebrowText(eyebrow)
                Spacer(Modifier.height(4.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = Ivory,
            )
        }
        trailing?.invoke()
    }
}

/** Thin glass progress track with a champagne fill. */
@Composable
fun GlassProgressBar(progress: Float, modifier: Modifier = Modifier) {
    val fraction = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .height(4.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.14f)),
    ) {
        if (fraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fraction)
                    .clip(RoundedCornerShape(50))
                    .background(Brush.horizontalGradient(listOf(Champagne, ChampagneSoft))),
            )
        }
    }
}

/** Shared muted caption, e.g. "12 titles". */
@Composable
fun CaptionText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.labelMedium,
        color = TextSecondary,
    )
}
