package com.atlas.stream.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.atlas.stream.ui.theme.EditorialSerif
import com.atlas.stream.ui.theme.Ivory

/**
 * Remote artwork with a designed fallback: a dark gradient with the title's initial,
 * so every card looks intentional while an image loads or if it fails.
 */
@Composable
fun Artwork(
    model: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    fallbackTitle: String = "",
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    initialStyle: Boolean = true,
) {
    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                listOf(Color(0xFF2A2A2F), Color(0xFF1A1A1E), Color(0xFF101012)),
            ),
        ),
        contentAlignment = Alignment.Center,
    ) {
        if (initialStyle && fallbackTitle.isNotBlank()) {
            Text(
                text = fallbackTitle.trim().take(1).uppercase(),
                style = MaterialTheme.typography.displayLarge.copy(
                    fontFamily = EditorialSerif,
                    fontWeight = FontWeight.Bold,
                ),
                color = Ivory.copy(alpha = 0.10f),
            )
        }
        if (!model.isNullOrBlank()) {
            val context = LocalContext.current
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(model)
                    .crossfade(350)
                    .build(),
                contentDescription = contentDescription,
                contentScale = contentScale,
                alignment = alignment,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}
