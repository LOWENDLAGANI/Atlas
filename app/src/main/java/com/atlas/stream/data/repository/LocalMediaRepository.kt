package com.atlas.stream.data.repository

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One video file found on the device through MediaStore. */
data class LocalVideo(
    val id: Long,
    val uri: Uri,
    val title: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long,
)

/** Lists the video files on this device. Needs the media read permission. */
class LocalMediaRepository(private val context: Context) {
    suspend fun videos(): List<LocalVideo> = withContext(Dispatchers.IO) {
        val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_ADDED,
        )
        val result = mutableListOf<LocalVideo>()
        context.contentResolver.query(
            collection,
            projection,
            null,
            null,
            "${MediaStore.Video.Media.DATE_ADDED} DESC",
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndex(MediaStore.Video.Media._ID)
            val nameIndex = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
            val durationIndex = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
            val sizeIndex = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
            val dateIndex = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)
            while (cursor.moveToNext()) {
                if (idIndex < 0) continue
                val id = cursor.getLong(idIndex)
                val name = if (nameIndex >= 0) cursor.getString(nameIndex).orEmpty() else ""
                val durationMs = if (durationIndex >= 0) cursor.getLong(durationIndex) else 0L
                val sizeBytes = if (sizeIndex >= 0) cursor.getLong(sizeIndex) else 0L
                val dateAdded = if (dateIndex >= 0) cursor.getLong(dateIndex) else 0L
                val title = name.substringBeforeLast('.').ifBlank { name }.ifBlank { "Video $id" }
                result.add(
                    LocalVideo(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id),
                        title = title,
                        durationMs = durationMs.coerceAtLeast(0L),
                        sizeBytes = sizeBytes.coerceAtLeast(0L),
                        dateAddedSec = dateAdded,
                    ),
                )
            }
        }
        result
    }
}
