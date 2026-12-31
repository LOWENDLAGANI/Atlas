package com.atlas.stream.data.youtube

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.util.Locale
import java.util.concurrent.TimeUnit

/** One YouTube video found by search or a pasted link. */
data class YouTubeVideo(
    val id: String,
    val title: String,
    val channel: String,
    val durationText: String,
    val thumbnailUrl: String,
) {
    val watchUrl: String get() = "https://www.youtube.com/watch?v=$id"

    /** Official embedded player page. */
    val embedUrl: String get() = "https://www.youtube.com/embed/$id?autoplay=1&playsinline=1&rel=0"
}

/** Finds a video ID in a YouTube link or a bare 11-character ID. */
object YouTubeLinks {
    private val patterns = listOf(
        Regex("""youtu\.be/([A-Za-z0-9_-]{11})"""),
        Regex("""[?&]v=([A-Za-z0-9_-]{11})"""),
        Regex("""youtube\.com/(?:shorts|embed|live|v)/([A-Za-z0-9_-]{11})"""),
    )
    private val plainId = Regex("""^[A-Za-z0-9_-]{11}$""")

    fun videoId(input: String): String? {
        val text = input.trim()
        if (plainId.matches(text)) return text
        for (pattern in patterns) {
            val match = pattern.find(text) ?: continue
            return match.groupValues[1]
        }
        return null
    }
}

class YouTubeException(message: String) : Exception(message)

/** Direct playable streams for one video. [audioUrl] is null for a muxed file. */
data class YouTubeStream(
    val videoUrl: String,
    val audioUrl: String?,
    val qualityLabel: String?,
)

/**
 * Small YouTube client: public InnerTube search, oEmbed metadata and direct stream resolution.
 * Streams come from the Android VR client endpoint, so they have no ad breaks.
 */
class YouTubeRepository {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    suspend fun search(query: String): List<YouTubeVideo> = withContext(Dispatchers.IO) {
        val country = Locale.getDefault().country.ifBlank { "US" }
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", "WEB")
                    put("clientVersion", WEB_CLIENT_VERSION)
                    put("hl", "en")
                    put("gl", country)
                }
            }
            put("query", query)
        }.toString()
        val request = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/search")
            .header("Content-Type", "application/json")
            .header("User-Agent", USER_AGENT)
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("YouTube search failed (${response.code})")
            val root = json.parseToJsonElement(response.body?.string().orEmpty())
            val found = mutableListOf<YouTubeVideo>()
            collectVideoRenderers(root, found)
            found.distinctBy { it.id }.take(SEARCH_LIMIT)
        }
    }

    @Volatile
    private var visitor: String? = null

    private fun visitorData(): String? {
        visitor?.let { return it }
        synchronized(this) {
            visitor?.let { return it }
            val fetched = runCatching {
                val request = Request.Builder()
                    .url("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
                    .header("User-Agent", USER_AGENT)
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val html = response.body?.string().orEmpty()
                    VISITOR_REGEX.find(html)?.groupValues?.getOrNull(1)
                }
            }.onFailure { Log.w(TAG, "visitorData fetch failed", it) }.getOrNull()
            visitor = fetched
            return fetched
        }
    }

    /**
     * Resolves ad-free direct streams for [videoId] through the Android VR client.
     * Picks the best video up to 1080p plus a separate audio stream, or the muxed 360p file.
     */
    suspend fun resolveStream(videoId: String): YouTubeStream = withContext(Dispatchers.IO) {
        val visitorId = visitorData()
        val country = Locale.getDefault().country.ifBlank { "US" }
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", VR_CLIENT_NAME)
                    put("clientVersion", VR_CLIENT_VERSION)
                    put("hl", "en")
                    put("gl", country)
                    put("osName", "Android")
                    put("osVersion", "12L")
                    put("deviceMake", "Oculus")
                    put("deviceModel", "Quest 3")
                    put("androidSdkVersion", 32)
                    put("buildId", "SQ3A.220605.009.A1")
                    if (!visitorId.isNullOrBlank()) put("visitorData", visitorId)
                }
            }
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }.toString()
        val builder = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/player")
            .header("Content-Type", "application/json")
            .header("User-Agent", VR_USER_AGENT)
            .header("X-YouTube-Client-Name", VR_CLIENT_ID)
            .header("X-YouTube-Client-Version", VR_CLIENT_VERSION)
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
        if (!visitorId.isNullOrBlank()) builder.header("X-Goog-Visitor-Id", visitorId)

        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw YouTubeException("YouTube refused the stream request (${response.code}).")
            }
            val root = json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject
            val status = root["playabilityStatus"] as? JsonObject
            val statusCode = status?.primitive("status").orEmpty()
            if (statusCode != "OK") {
                val reason = status?.primitive("reason").orEmpty()
                val message = when (statusCode) {
                    "LOGIN_REQUIRED" ->
                        "YouTube asked for a sign-in check for this video. Try again, or use the embedded player."
                    "AGE_CHECK_REQUIRED", "AGE_VERIFICATION_REQUIRED" ->
                        "This video is age-restricted and needs a signed-in YouTube account."
                    "UNPLAYABLE", "ERROR" ->
                        "This video is not available on YouTube" +
                            (if (reason.isNotBlank()) " ($reason)" else "") + "."
                    else -> reason.ifBlank { "YouTube did not allow this video to play." }
                }
                throw YouTubeException(message)
            }
            val streaming = root["streamingData"] as? JsonObject
                ?: throw YouTubeException("YouTube returned no stream for this video.")

            val adaptive = streaming.objects("adaptiveFormats").filter { it.primitive("url") != null }
            val video = adaptive
                .filter { it.primitive("mimeType").orEmpty().startsWith("video/mp4") }
                .filter { (it.int("height") ?: 0) in 1..1080 }
                .maxByOrNull { it.int("height") ?: 0 }
            val audioTracks = adaptive
                .filter { it.primitive("mimeType").orEmpty().startsWith("audio/") }
                .sortedByDescending { it.int("bitrate") ?: 0 }
            val audio = audioTracks.firstOrNull { it.primitive("mimeType").orEmpty().startsWith("audio/mp4") }
                ?: audioTracks.firstOrNull()

            if (video != null && audio != null) {
                return@use YouTubeStream(
                    videoUrl = video.primitive("url").orEmpty(),
                    audioUrl = audio.primitive("url"),
                    qualityLabel = video.primitive("qualityLabel"),
                )
            }

            val progressive = streaming.objects("formats")
                .filter { it.primitive("url") != null }
                .filter { it.primitive("mimeType").orEmpty().startsWith("video/mp4") }
                .maxByOrNull { it.int("height") ?: 0 }
            if (progressive != null) {
                return@use YouTubeStream(
                    videoUrl = progressive.primitive("url").orEmpty(),
                    audioUrl = null,
                    qualityLabel = progressive.primitive("qualityLabel"),
                )
            }

            throw YouTubeException(
                "This video has no direct stream. It may be a live stream or a members-only video. Use the embedded player instead.",
            )
        }
    }

    // ---- Signed-in feed (YouTube Data API v3, OAuth token) ----

    /** Channel name of the signed-in account, used as the account label. */
    suspend fun channelTitle(token: String): String? = withContext(Dispatchers.IO) {
        val url = "https://www.googleapis.com/youtube/v3/channels".toHttpUrl().newBuilder()
            .addQueryParameter("part", "snippet")
            .addQueryParameter("mine", "true")
            .build()
        val items = apiGetJson(url.toString(), token).objects("items")
        items.firstOrNull()?.let { item -> (item["snippet"] as? JsonObject)?.primitive("title") }
    }

    /** Videos the user liked, newest first. */
    suspend fun likedVideos(token: String): List<YouTubeVideo> = withContext(Dispatchers.IO) {
        val url = "https://www.googleapis.com/youtube/v3/videos".toHttpUrl().newBuilder()
            .addQueryParameter("part", "snippet,contentDetails")
            .addQueryParameter("myRating", "like")
            .addQueryParameter("maxResults", "25")
            .build()
        apiGetJson(url.toString(), token).objects("items").mapNotNull(::parseApiVideo)
    }

    /**
     * Latest uploads from the user's subscriptions.
     * Reads the subscription list, then the uploads playlist of the newest channels.
     */
    suspend fun feedVideos(token: String): List<YouTubeVideo> = withContext(Dispatchers.IO) {
        val subsUrl = "https://www.googleapis.com/youtube/v3/subscriptions".toHttpUrl().newBuilder()
            .addQueryParameter("part", "snippet")
            .addQueryParameter("mine", "true")
            .addQueryParameter("order", "alphabetical")
            .addQueryParameter("maxResults", "50")
            .build()
        val subs = apiGetJson(subsUrl.toString(), token).objects("items").mapNotNull { item ->
            val snippet = item["snippet"] as? JsonObject ?: return@mapNotNull null
            val channelId = (snippet["resourceId"] as? JsonObject)?.primitive("channelId") ?: return@mapNotNull null
            val title = snippet.primitive("title").orEmpty()
            if (channelId.startsWith("UC") && channelId.length > 2) title to ("UU" + channelId.drop(2)) else null
        }.take(MAX_FEED_CHANNELS)
        if (subs.isEmpty()) return@withContext emptyList()

        val uploads = coroutineScope {
            subs.map { (channelTitle, playlistId) ->
                async {
                    runCatching {
                        val url = "https://www.googleapis.com/youtube/v3/playlistItems".toHttpUrl().newBuilder()
                            .addQueryParameter("part", "snippet")
                            .addQueryParameter("playlistId", playlistId)
                            .addQueryParameter("maxResults", "3")
                            .build()
                        apiGetJson(url.toString(), token).objects("items").mapNotNull { item ->
                            val snippet = item["snippet"] as? JsonObject ?: return@mapNotNull null
                            val videoId = (snippet["resourceId"] as? JsonObject)?.primitive("videoId")
                                ?: return@mapNotNull null
                            val video = YouTubeVideo(
                                id = videoId,
                                title = snippet.primitive("title").orEmpty().ifBlank { "YouTube video" },
                                channel = snippet.primitive("videoOwnerChannelTitle").orEmpty().ifBlank { channelTitle },
                                durationText = "",
                                thumbnailUrl = thumbnailOf(snippet, videoId),
                            )
                            snippet.primitive("publishedAt").orEmpty() to video
                        }
                    }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten()
        }
        uploads.sortedByDescending { it.first }.map { it.second }.distinctBy { it.id }.take(30)
    }

    /** Title and channel of one video, from the public oEmbed endpoint. */
    suspend fun metadata(videoId: String): Pair<String, String>? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("https://www.youtube.com/oembed?format=json&url=https://www.youtube.com/watch?v=$videoId")
                .header("User-Agent", USER_AGENT)
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching null
                val obj = json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject
                val title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val channel = obj["author_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (title.isBlank()) null else title to channel
            }
        }.onFailure { Log.w(TAG, "oEmbed failed", it) }.getOrNull()
    }

    private fun collectVideoRenderers(element: JsonElement, out: MutableList<YouTubeVideo>) {
        when (element) {
            is JsonObject -> {
                element["videoRenderer"]?.let { renderer ->
                    val obj = renderer as? JsonObject
                    obj?.let(::parseVideo)?.let(out::add)
                }
                element.values.forEach { collectVideoRenderers(it, out) }
            }
            is JsonArray -> element.forEach { collectVideoRenderers(it, out) }
            else -> Unit
        }
    }

    private fun parseVideo(obj: JsonObject): YouTubeVideo? {
        val id = obj.primitive("videoId")?.takeIf { it.isNotBlank() } ?: return null
        val title = textOf(obj["title"])?.takeIf { it.isNotBlank() } ?: return null
        val channel = textOf(obj["ownerText"])
            ?: textOf(obj["longBylineText"])
            ?: textOf(obj["shortBylineText"])
            ?: ""
        val duration = textOf(obj["lengthText"]).orEmpty()
        val thumbnail = obj["thumbnail"]
            ?.let { it as? JsonObject }
            ?.get("thumbnails")
            ?.let { it as? JsonArray }
            ?.lastOrNull()
            ?.let { it as? JsonObject }
            ?.primitive("url")
            ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"
        return YouTubeVideo(
            id = id,
            title = title,
            channel = channel,
            durationText = duration,
            thumbnailUrl = thumbnail,
        )
    }

    /** Reads "simpleText" or the first item of "runs". */
    private fun textOf(element: JsonElement?): String? {
        if (element == null) return null
        if (element is JsonObject) {
            element.primitive("simpleText")?.let { return it }
            val runs = element["runs"] as? JsonArray ?: return null
            return runs.mapNotNull { run ->
                (run as? JsonObject)?.primitive("text")
            }.joinToString("").takeIf { it.isNotBlank() }
        }
        return null
    }

    private fun JsonObject.primitive(key: String): String? {
        val value = this[key] ?: return null
        return runCatching { value.jsonPrimitive.contentOrNull }.getOrNull()
    }

    private fun JsonObject.int(key: String): Int? = primitive(key)?.toIntOrNull()

    /** Maps one YouTube Data API video resource to a list item. */
    private fun parseApiVideo(item: JsonObject): YouTubeVideo? {
        val id = item.primitive("id")?.takeIf { it.isNotBlank() } ?: return null
        val snippet = item["snippet"] as? JsonObject ?: return null
        val duration = (item["contentDetails"] as? JsonObject)?.primitive("duration").let(::formatIsoDuration)
        return YouTubeVideo(
            id = id,
            title = snippet.primitive("title").orEmpty().ifBlank { "YouTube video" },
            channel = snippet.primitive("channelTitle").orEmpty(),
            durationText = duration,
            thumbnailUrl = thumbnailOf(snippet, id),
        )
    }

    private fun thumbnailOf(snippet: JsonObject, videoId: String): String {
        val thumbs = (snippet["thumbnails"] as? JsonObject)
        listOf("high", "medium", "default").forEach { size ->
            (thumbs?.get(size) as? JsonObject)?.primitive("url")?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
    }

    /** "PT1H2M3S" -> "1:02:03", "PT12M3S" -> "12:03" */
    private fun formatIsoDuration(value: String?): String {
        if (value.isNullOrBlank()) return ""
        val match = ISO_DURATION_REGEX.find(value) ?: return ""
        val hours = match.groupValues[1].toLongOrNull() ?: 0L
        val minutes = match.groupValues[2].toLongOrNull() ?: 0L
        val seconds = match.groupValues[3].toLongOrNull() ?: 0L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    private fun apiGetJson(url: String, token: String): JsonObject {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("User-Agent", USER_AGENT)
            .build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = runCatching {
                    val error = json.parseToJsonElement(text).jsonObject["error"] as? JsonObject
                    error?.primitive("message")
                }.getOrNull()
                throw YouTubeException(message ?: "YouTube API error (${response.code}).")
            }
            return json.parseToJsonElement(text).jsonObject
        }
    }

    private fun JsonObject.objects(key: String): List<JsonObject> =
        (this[key] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()

    private companion object {
        const val TAG = "YouTubeRepository"
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        const val WEB_CLIENT_VERSION = "2.20241202.07.00"
        const val SEARCH_LIMIT = 30
        const val VR_CLIENT_NAME = "ANDROID_VR"
        const val VR_CLIENT_VERSION = "1.65.10"
        const val VR_CLIENT_ID = "28"
        const val VR_USER_AGENT =
            "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        const val MAX_FEED_CHANNELS = 12
        val VISITOR_REGEX = Regex("\"visitorData\":\"([^\"]+)\"")
        val ISO_DURATION_REGEX = Regex("PT(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?")
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
