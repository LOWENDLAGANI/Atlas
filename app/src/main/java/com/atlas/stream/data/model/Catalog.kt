package com.atlas.stream.data.model

import kotlinx.serialization.Serializable
import java.util.Locale

/**
 * The whole Atlas catalog comes from one JSON feed. See README.md for the feed contract.
 */
@Serializable
data class Catalog(
    val version: Int = 1,
    val title: String = "Atlas",
    /** Base URL used to resolve stream sources that are hosted on your own server. */
    val serverBaseUrl: String? = null,
    val items: List<CatalogItem> = emptyList(),
)

@Serializable
enum class MediaCategory(val label: String) {
    ANIME("Anime"),
    MOVIE("Movies"),
    SERIES("Series"),
    VIDEO("Videos");

    val isEpisodic: Boolean get() = this == ANIME || this == SERIES

    val singular: String
        get() = when (this) {
            ANIME -> "Anime"
            MOVIE -> "Movie"
            SERIES -> "Series"
            VIDEO -> "Video"
        }
}

/** AUTO lets Atlas pick the Media3 source from the URL / format. */
@Serializable
enum class StreamFormat { AUTO, MP4, HLS, DASH }

@Serializable
data class StreamSource(
    /** Absolute URL for an external stream, or a path relative to [Catalog.serverBaseUrl] when [hostedOnServer] is true. */
    val url: String,
    val format: StreamFormat = StreamFormat.AUTO,
    val hostedOnServer: Boolean = false,
    val label: String? = null,
)

@Serializable
data class Episode(
    val id: String,
    val title: String,
    val season: Int = 1,
    val number: Int = 1,
    val synopsis: String = "",
    val durationMinutes: Int? = null,
    /** Start and end of the intro, in milliseconds. Null = no skip-intro button. */
    val introStartMs: Long? = null,
    val introEndMs: Long? = null,
    val thumbnailUrl: String? = null,
    val sources: List<StreamSource> = emptyList(),
) {
    /** "S01 E02" */
    val code: String
        get() = "S%02d E%02d".format(Locale.US, season, number)
}

@Serializable
data class CatalogItem(
    val id: String,
    val title: String,
    val category: MediaCategory,
    val genres: List<String> = emptyList(),
    val synopsis: String = "",
    val tagline: String? = null,
    val year: Int? = null,
    val rating: Double? = null,
    /** Runtime for movies and videos. Episodes carry their own value. */
    val durationMinutes: Int? = null,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val featured: Boolean = false,
    /** Optional trailer URL. Played from the details screen and the hero. */
    val trailerUrl: String? = null,
    /** Default intro range for every episode, in milliseconds. */
    val introStartMs: Long? = null,
    val introEndMs: Long? = null,
    /** Playable sources for movies and videos. */
    val sources: List<StreamSource> = emptyList(),
    /** Episodes for series and anime. */
    val episodes: List<Episode> = emptyList(),
) {
    val isEpisodic: Boolean get() = category.isEpisodic
    val heroImage: String? get() = backdropUrl ?: posterUrl

    val episodesSorted: List<Episode>
        get() = episodes.sortedWith(compareBy({ it.season }, { it.number }))

    val ratingText: String?
        get() = rating?.let { String.format(Locale.US, "%.1f", it) }

    /** "2025 · Movie · 14 min" */
    val metaLine: String
        get() = listOfNotNull(
            year?.toString(),
            category.singular,
            durationMinutes?.let { "$it min" },
        ).joinToString(" · ")

    val hasPlayableMedia: Boolean
        get() = if (isEpisodic) episodes.any { it.sources.isNotEmpty() } else sources.isNotEmpty()

    fun episodeCountLabel(): String? {
        if (!isEpisodic || episodes.isEmpty()) return null
        val seasons = episodes.map { it.season }.distinct().size
        return if (seasons > 1) "$seasons seasons" else "${episodes.size} episodes"
    }
}
