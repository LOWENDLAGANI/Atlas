package com.atlas.stream.util

import android.text.format.DateUtils
import com.atlas.stream.data.local.HistoryEntity
import com.atlas.stream.data.model.MediaCategory
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** "1:05:09" or "4:05" */
fun formatClock(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

/** "18 min left", "45 sec left", "1 hr 12 min left" */
fun formatRemaining(ms: Long): String {
    val seconds = (ms.coerceAtLeast(0L) / 1000L)
    return when {
        seconds < 60 -> "${seconds.coerceAtLeast(1)} sec left"
        seconds < 3600 -> "${((seconds + 30) / 60)} min left"
        else -> {
            val hours = seconds / 3600
            val minutes = (seconds % 3600) / 60
            if (minutes == 0L) "$hours hr left" else "$hours hr $minutes min left"
        }
    }
}

fun formatSpeed(speed: Float): String {
    if (abs(speed - speed.roundToInt()) < 0.01f) return "${speed.roundToInt()}x"
    return String.format(Locale.US, "%.2f", speed).trimEnd('0').trimEnd('.') + "x"
}

fun HistoryEntity.progressFraction(): Float =
    if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)

val HistoryEntity.isFinished: Boolean
    get() = durationMs > 0L && positionMs * 100 >= durationMs * 95

val HistoryEntity.categoryOrNull: MediaCategory?
    get() = runCatching { MediaCategory.valueOf(category) }.getOrNull()

fun relativeTime(epochMs: Long): String =
    DateUtils.getRelativeTimeSpanString(epochMs, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
