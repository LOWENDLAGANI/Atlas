package com.atlas.stream.data.model

/** Resolved, ready-to-play stream. */
data class ResolvedStream(
    val url: String,
    val format: StreamFormat,
    val label: String?,
    val hostedOnServer: Boolean,
) {
    val displayLabel: String
        get() = label?.takeIf { it.isNotBlank() } ?: format.name
}

/** What the player needs to start: the title, an optional episode, and where to resume. */
data class PlaybackRequest(
    val itemId: String,
    val episodeId: String? = null,
    val startPositionMs: Long = 0L,
    val sourceIndex: Int = 0,
    /** Direct media URL that does not come from the catalog (device file or YouTube stream). */
    val externalUrl: String? = null,
    /** Optional separate audio stream, merged with [externalUrl] (YouTube high quality). */
    val externalAudioUrl: String? = null,
    /** Shown as the player title for external media. */
    val externalTitle: String? = null,
    /** Shown as the player subtitle for external media. */
    val externalSubtitle: String? = null,
    /** User agent sent when loading the external stream. */
    val externalUserAgent: String? = null,
)

/** A fully resolved playback target. */
data class PlayableMedia(
    val item: CatalogItem,
    val episode: Episode?,
    val streams: List<ResolvedStream>,
    val title: String,
    val subtitle: String?,
)

/**
 * Resolve a stream for playback.
 * - [StreamSource.hostedOnServer] = true: [StreamSource.url] is joined to [serverBaseUrl].
 * - [StreamSource.hostedOnServer] = false: [StreamSource.url] is used as an external direct URL.
 * - [StreamFormat.AUTO]: format is inferred from the URL path (.m3u8 -> HLS, .mpd -> DASH, else MP4).
 */
fun StreamSource.resolve(serverBaseUrl: String?): ResolvedStream? {
    val trimmed = url.trim()
    if (trimmed.isEmpty()) return null
    val absolute = if (hostedOnServer && !trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
        val base = serverBaseUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        base.trimEnd('/') + "/" + trimmed.trimStart('/')
    } else {
        trimmed
    }
    val resolvedFormat = if (format != StreamFormat.AUTO) format else inferFormat(absolute)
    return ResolvedStream(
        url = absolute,
        format = resolvedFormat,
        label = label,
        hostedOnServer = hostedOnServer,
    )
}

fun inferFormat(url: String): StreamFormat {
    val path = url.substringBefore('?').substringBefore('#').lowercase()
    return when {
        path.endsWith(".m3u8") -> StreamFormat.HLS
        path.endsWith(".mpd") -> StreamFormat.DASH
        else -> StreamFormat.MP4
    }
}

/** Builds a playback request that starts at the first episode for episodic titles. */
fun CatalogItem.toPlayRequest(positionMs: Long = 0L): PlaybackRequest =
    PlaybackRequest(
        itemId = id,
        episodeId = if (isEpisodic) episodesSorted.firstOrNull()?.id else null,
        startPositionMs = positionMs,
    )
