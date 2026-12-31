package com.atlas.stream.ui.splash

import android.media.MediaPlayer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlas.stream.R
import com.atlas.stream.ui.components.EyebrowText
import com.atlas.stream.ui.theme.Champagne
import com.atlas.stream.ui.theme.EditorialSerif
import com.atlas.stream.ui.theme.Ivory
import com.atlas.stream.ui.theme.Obsidian
import com.atlas.stream.ui.theme.TextSecondary
import kotlinx.coroutines.delay

/** Short animated splash: the Atlas wordmark fades and scales in, with a soft chime. */
@Composable
fun SplashScreen() {
    val context = LocalContext.current
    val reveal = remember { Animatable(0f) }
    val glow = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        reveal.animateTo(1f, tween(durationMillis = 900, easing = FastOutSlowInEasing))
        delay(850)
        reveal.animateTo(0f, tween(durationMillis = 380))
    }
    LaunchedEffect(Unit) {
        glow.animateTo(1f, tween(durationMillis = 1400))
    }

    DisposableEffect(Unit) {
        val sound = runCatching { MediaPlayer.create(context, R.raw.atlas_intro) }.getOrNull()
        runCatching {
            sound?.setVolume(0.5f, 0.5f)
            sound?.start()
        }
        onDispose {
            runCatching {
                sound?.stop()
                sound?.release()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF18181B), Obsidian, Color(0xFF0B0B0C)),
                ),
            )
            .graphicsLayer { alpha = reveal.value },
        contentAlignment = Alignment.Center,
    ) {
        // Soft champagne glow behind the wordmark.
        Box(
            modifier = Modifier
                .size(340.dp)
                .graphicsLayer {
                    alpha = glow.value * 0.55f
                    scaleX = 0.8f + glow.value * 0.3f
                    scaleY = 0.8f + glow.value * 0.3f
                }
                .background(
                    Brush.radialGradient(
                        colors = listOf(Champagne.copy(alpha = 0.28f), Color.Transparent),
                    ),
                    shape = CircleShape,
                ),
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "ATLAS",
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontFamily = EditorialSerif,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 14.sp,
                    ),
                    color = Ivory,
                    modifier = Modifier.graphicsLayer {
                        val scale = 0.86f + reveal.value * 0.14f
                        scaleX = scale
                        scaleY = scale
                    },
                )
                Box(
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Champagne),
                )
            }
            Spacer(Modifier.height(14.dp))
            EyebrowText("Cinema, curated", color = TextSecondary)
        }
    }
}
