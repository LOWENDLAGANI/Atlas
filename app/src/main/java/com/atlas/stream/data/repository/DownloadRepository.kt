package com.atlas.stream.data.repository

import android.content.Context
import android.util.Log
import com.atlas.stream.data.model.CatalogItem
import com.atlas.stream.data.model.Episode
import com.atlas.stream.data.model.ResolvedStream
import com.atlas.stream.data.model.StreamFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class DownloadState { QUEUED, DOWNLOADING, DONE, FAILED }

@Serializable
data class DownloadMeta(
    val id: String,
    val itemId: String,
    val episodeId: String? = null,
    val title: String,
    val subtitle: String? = null,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val url: String,
    val fileName: String,
)

data class DownloadEntry(
    val meta: DownloadMeta,
    val state: DownloadState = DownloadState.QUEUED,
    val progress: Float = 0f,
    val bytes: Long = 0L,
    val totalBytes: Long = 0L,
    val error: String? = null,
) {
    val key: String get() = downloadKey(meta.itemId, meta.episodeId)
}

fun downloadKey(itemId: String, episodeId: String?): String = "$itemId|${episodeId.orEmpty()}"

/**
 * Offline downloads of progressive (MP4) sources.
 *
 * Files are saved to app storage so they play without a network. Metadata is kept in
 * SharedPreferences so the list survives restarts. The player uses a finished download
 * instead of the remote link when one exists.
 *
 * Each download writes to its own temporary part file (named with the download id), so
 * cancelling or restarting a download can never mix bytes with another job.
 */
class DownloadRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("atlas_downloads", Context.MODE_PRIVATE)
    private val dir = File(appContext.filesDir, "downloads").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val jobs = mutableMapOf<String, Job>()

    private val _downloads = MutableStateFlow(load())
    val downloads: StateFlow<List<DownloadEntry>> = _downloads.asStateFlow()

    private fun load(): List<DownloadEntry> {
        val raw = prefs.getString(KEY_META, null) ?: return emptyList()
        val metas = runCatching { json.decodeFromString<List<DownloadMeta>>(raw) }.getOrDefault(emptyList())
        return metas.mapNotNull { meta ->
            val file = File(dir, meta.fileName)
            if (file.exists() && file.length() > 0L) {
                DownloadEntry(meta = meta, state = DownloadState.DONE, progress = 1f, bytes = file.length(), totalBytes = file.length())
            } else {
                null
            }
        }
    }

    /** Only finished downloads are written to disk metadata; states are memory-only. */
    private fun persist(entries: List<DownloadEntry>) {
        val done = entries.filter { it.state == DownloadState.DONE }.map { it.meta }
        prefs.edit().putString(KEY_META, json.encodeToString(done)).apply()
    }

    /** Change the list and write the metadata. Use for structural changes. */
    private fun update(transform: (List<DownloadEntry>) -> List<DownloadEntry>) {
        val next = _downloads.updateAndGet { transform(it) }
        persist(next)
    }

    /** Change the list in memory only (progress ticks). */
    private fun updateMemory(transform: (List<DownloadEntry>) -> List<DownloadEntry>) {
        _downloads.update { transform(it) }
    }

    private fun partFile(meta: DownloadMeta) = File(dir, meta.fileName + "." + meta.id + ".part")

    /** Path of a finished download for this title/episode, or null. */
    fun localPath(itemId: String, episodeId: String?): String? {
        val entry = _downloads.value.firstOrNull {
            it.meta.itemId == itemId && it.meta.episodeId == episodeId && it.state == DownloadState.DONE
        } ?: return null
        val file = File(dir, entry.meta.fileName)
        return if (file.exists() && file.length() > 0L) file.absolutePath else null
    }

    fun entryFor(itemId: String, episodeId: String?): DownloadEntry? =
        _downloads.value.firstOrNull { it.meta.itemId == itemId && it.meta.episodeId == episodeId }

    /** Start (or restart) a download. Only progressive MP4 sources can be saved. */
    fun download(item: CatalogItem, episode: Episode?, stream: ResolvedStream) {
        val episodeId = episode?.id
        val key = downloadKey(item.id, episodeId)
        val meta = metaFor(item, episode, stream, key)
        // Any running job for this key stops first, and its old file is removed.
        jobs.remove(key)?.cancel()
        _downloads.value.firstOrNull { it.key == key }?.let { old ->
            File(dir, old.meta.fileName).delete()
            partFile(old.meta).delete()
        }
        if (stream.format != StreamFormat.MP4) {
            val failed = DownloadEntry(
                meta = meta,
                state = DownloadState.FAILED,
                error = "Only MP4 sources can be saved for offline use.",
            )
            update { list -> list.filterNot { it.key == key } + failed }
            return
        }
        val entry = DownloadEntry(meta = meta, state = DownloadState.QUEUED)
        update { list -> list.filterNot { it.key == key } + entry }

        jobs[key] = scope.launch {
            val part = partFile(meta)
            val target = File(dir, meta.fileName)
            var written = 0L
            var call: okhttp3.Call? = null
            try {
                update { list -> list.map { if (it.key == key && it.meta.id == meta.id) it.copy(state = DownloadState.DOWNLOADING) else it } }
                val request = Request.Builder().url(stream.url).build()
                call = client.newCall(request)
                // A cancelled job also cancels the network call, so the socket does not stay open.
                val job = currentCoroutineContext()[Job]
                job?.invokeOnCompletion { call?.cancel() }
                call.execute().use { response ->
                    if (!response.isSuccessful) error("Server returned HTTP ${response.code}")
                    val contentType = response.header("Content-Type").orEmpty().lowercase()
                    if (contentType.startsWith("text/") || contentType.contains("json") || contentType.contains("html")) {
                        error("The link did not return a video file.")
                    }
                    val body = response.body ?: error("Empty response")
                    val total = body.contentLength()
                    body.byteStream().use { input ->
                        part.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var lastTick = 0L
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                written += read
                                val now = System.currentTimeMillis()
                                if (now - lastTick > 250L) {
                                    lastTick = now
                                    val p = if (total > 0) (written.toFloat() / total.toFloat()) else 0f
                                    updateMemory { list ->
                                        list.map {
                                            if (it.key == key && it.meta.id == meta.id) {
                                                it.copy(progress = p, bytes = written, totalBytes = total)
                                            } else {
                                                it
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (total > 0 && written != total) error("The download stopped before the end.")
                }
                currentCoroutineContext().ensureActive()
                if (part.length() <= 0L) error("The downloaded file is empty.")
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) error("Could not save the file")
                val size = target.length()
                update { list ->
                    list.map {
                        if (it.key == key && it.meta.id == meta.id) {
                            it.copy(state = DownloadState.DONE, progress = 1f, bytes = size, totalBytes = size)
                        } else {
                            it
                        }
                    }
                }
            } catch (c: CancellationException) {
                part.delete()
                throw c
            } catch (t: Throwable) {
                Log.w(TAG, "Download failed", t)
                part.delete()
                // Only mark the entry as failed when it is still the active job for this key.
                val currentEntry = _downloads.value.firstOrNull { it.key == key }
                if (currentEntry != null && currentEntry.meta.id == meta.id) {
                    update { list ->
                        list.map {
                            if (it.key == key && it.meta.id == meta.id) {
                                it.copy(state = DownloadState.FAILED, error = t.message ?: "Download failed")
                            } else {
                                it
                            }
                        }
                    }
                }
            } finally {
                if (jobs[key]?.isActive != true) jobs.remove(key)
            }
        }
    }

    fun cancel(itemId: String, episodeId: String?) {
        val key = downloadKey(itemId, episodeId)
        jobs.remove(key)?.cancel()
        _downloads.value.firstOrNull { it.key == key }?.let { entry ->
            File(dir, entry.meta.fileName).delete()
            partFile(entry.meta).delete()
        }
        update { list -> list.filterNot { it.key == key } }
    }

    fun remove(itemId: String, episodeId: String?) {
        cancel(itemId, episodeId)
    }

    /** Drop a failed entry without touching any file (there is none). */
    fun dismissError(itemId: String, episodeId: String?) {
        val key = downloadKey(itemId, episodeId)
        update { list -> list.filterNot { it.key == key && it.state == DownloadState.FAILED } }
    }

    private fun metaFor(item: CatalogItem, episode: Episode?, stream: ResolvedStream, key: String): DownloadMeta {
        val id = UUID.randomUUID().toString()
        val safeKey = key.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return DownloadMeta(
            id = id,
            itemId = item.id,
            episodeId = episode?.id,
            title = item.title,
            subtitle = episode?.let { "${it.code} · ${it.title}" },
            posterUrl = item.posterUrl,
            backdropUrl = item.backdropUrl,
            url = stream.url,
            fileName = "$safeKey-${id.take(8)}.mp4",
        )
    }

    private companion object {
        const val TAG = "DownloadRepository"
        const val KEY_META = "meta_v1"
    }
}
