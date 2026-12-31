package com.atlas.stream.ui.player

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.atlas.stream.data.model.Catalog
import com.atlas.stream.data.model.CatalogItem
import com.atlas.stream.data.model.Episode
import com.atlas.stream.data.model.MediaCategory
import com.atlas.stream.data.model.PlayableMedia
import com.atlas.stream.data.model.PlaybackRequest
import com.atlas.stream.data.model.ResolvedStream
import com.atlas.stream.data.model.StreamFormat
import com.atlas.stream.data.model.StreamSource
import com.atlas.stream.data.repository.CatalogRepository
import com.atlas.stream.data.repository.DownloadRepository
import com.atlas.stream.data.repository.LibraryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.Locale

data class VideoQuality(val height: Int) {
    val label: String get() = "${height}p"
}

data class AudioTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val id: String,
    val label: String,
)

data class TextTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val id: String,
    val label: String,
)

/** The episode that plays after the current one. */
data class UpNextInfo(
    val episodeId: String,
    val code: String,
    val title: String,
    val thumbnailUrl: String?,
)

data class PlayerUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val title: String = "",
    val subtitle: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedMs: Long = 0L,
    val speed: Float = 1f,
    val videoQualities: List<VideoQuality> = emptyList(),
    /** null = Auto */
    val selectedQualityHeight: Int? = null,
    val audioTracks: List<AudioTrackOption> = emptyList(),
    val selectedAudioId: String? = null,
    val textTracks: List<TextTrackOption> = emptyList(),
    /** null = subtitles off */
    val selectedTextId: String? = null,
    val sources: List<ResolvedStream> = emptyList(),
    val selectedSourceIndex: Int = 0,
    val ended: Boolean = false,
    /** Next episode, when the title is episodic and a next episode exists. */
    val upNext: UpNextInfo? = null,
    /** True when the next-episode card should show (end of the episode / credits). */
    val upNextWindow: Boolean = false,
    /** True while the player is inside the saved intro range. */
    val showSkipIntro: Boolean = false,
    /** Where "Skip intro" jumps to, in milliseconds. */
    val introEndMs: Long? = null,
)

/**
 * Owns one ExoPlayer for one playback target.
 * Watches the player, exposes UI state, and saves progress to Supabase every ~2 seconds,
 * on pause, on end, on background and when the screen is closed.
 * Also handles skip-intro, next-episode auto-play and offline files.
 */
@OptIn(UnstableApi::class)
class PlayerViewModel(
    private val appContext: Context,
    private val catalogRepository: CatalogRepository,
    private val libraryRepository: LibraryRepository,
    private val downloadRepository: DownloadRepository,
    private val request: PlaybackRequest,
) : ViewModel() {

    private val _ui = MutableStateFlow(PlayerUiState())
    val ui: StateFlow<PlayerUiState> = _ui.asStateFlow()

    // Netflix-like startup: a small start buffer and a large steady-state buffer.
    val player: ExoPlayer = ExoPlayer.Builder(appContext)
        .setTrackSelector(DefaultTrackSelector(appContext))
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 2_000,
                    /* maxBufferMs = */ 15_000,
                    /* bufferForPlaybackMs = */ 500,
                    /* bufferForPlaybackAfterRebufferMs = */ 1_000,
                )
                .build(),
        )
        .build()

    private var catalog: Catalog? = null
    private var media: PlayableMedia? = null
    private var currentSourceIndex: Int = request.sourceIndex
    private var pollTicks: Int = 0
    private var activeStream: ResolvedStream? = null
    private var formatCandidates: List<StreamFormat> = emptyList()
    private var candidateIndex: Int = 0
    private var attemptStartMs: Long = 0L
    /** True only after the player is ready with the current source. Blocks stale saves. */
    private var sourceReady: Boolean = false
    /** True while the current source is a finished offline file. */
    private var usingLocalFile: Boolean = false
    /** True when the player plays external media (device file or YouTube stream). */
    private val isExternalMedia: Boolean get() = request.externalUrl != null
    private var lastPlayNextAt: Long = 0L
    /** Stream URL -> format that played OK in this session. */
    private val workingFormats = mutableMapOf<String, StreamFormat>()

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _ui.update { it.copy(isPlaying = isPlaying) }
            if (!isPlaying) persistProgress()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> _ui.update { it.copy(isBuffering = true) }
                Player.STATE_READY -> {
                    sourceReady = true
                    activeStream?.let { stream ->
                        formatCandidates.getOrNull(candidateIndex)?.let { workingFormats[stream.url] = it }
                    }
                    _ui.update {
                        it.copy(
                            isBuffering = false,
                            error = null,
                            ended = false,
                            durationMs = player.duration.takeIf { d -> d > 0L } ?: it.durationMs,
                        )
                    }
                    refreshTracks()
                }
                Player.STATE_ENDED -> {
                    _ui.update { it.copy(isBuffering = false, isPlaying = false, ended = true, upNextWindow = it.upNext != null) }
                    persistProgress(finished = true)
                }
                Player.STATE_IDLE -> _ui.update { it.copy(isBuffering = false) }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            refreshTracks()
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.w(TAG, "Playback error", error)
            val stream = activeStream
            val playable = media
            // An offline file that fails to play falls back to the remote link.
            if (usingLocalFile && playable != null) {
                Log.w(TAG, "Offline file failed, use the remote stream")
                val resumeAt = player.currentPosition.takeIf { it > 0L } ?: attemptStartMs
                startPlayback(playable, currentSourceIndex, resumeAt, forceRemote = true)
                return
            }
            if (error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED &&
                !isExternalMedia &&
                stream != null && candidateIndex + 1 < formatCandidates.size
            ) {
                candidateIndex++
                val next = formatCandidates[candidateIndex]
                Log.w(TAG, "Container not supported, retry stream as $next")
                sourceReady = false
                _ui.update { it.copy(isBuffering = true, error = null) }
                player.setMediaSource(buildMediaSource(appContext, stream, next), attemptStartMs)
                player.prepare()
                player.playWhenReady = true
                return
            }
            _ui.update { it.copy(isBuffering = false, isPlaying = false, error = describeError(error)) }
        }
    }

    init {
        player.addListener(listener)
        viewModelScope.launch { load() }
        viewModelScope.launch {
            while (isActive) {
                val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                val position = player.currentPosition.coerceAtLeast(0L)
                _ui.update { current ->
                    current.copy(
                        positionMs = position,
                        durationMs = if (duration > 0L) duration else current.durationMs,
                        bufferedMs = player.bufferedPosition.coerceAtLeast(0L),
                        showSkipIntro = shouldShowSkipIntro(position),
                        upNextWindow = shouldShowUpNext(position, current.durationMs, current.ended),
                    )
                }
                if (player.isPlaying) {
                    pollTicks++
                    if (pollTicks >= 4) {
                        pollTicks = 0
                        persistProgress()
                    }
                }
                delay(500)
            }
        }
    }

    private suspend fun load() {
        _ui.update { it.copy(loading = true, error = null) }
        if (request.externalUrl != null) {
            loadExternalMedia(request.externalUrl)
            return
        }
        val loadedCatalog = catalogRepository.catalog().getOrElse { throwable ->
            Log.w(TAG, "Catalog load failed", throwable)
            _ui.update { it.copy(loading = false, error = "The catalog could not be loaded. Check your connection and try again.") }
            return
        }
        catalog = loadedCatalog
        val playable = catalogRepository.resolvePlayable(loadedCatalog, request.itemId, request.episodeId)
        if (playable == null) {
            _ui.update { it.copy(loading = false, error = "This title is not available right now.") }
            return
        }
        media = playable
        _ui.update { it.copy(title = playable.title, subtitle = playable.subtitle, sources = playable.streams) }
        startPlayback(
            playable = playable,
            sourceIndex = request.sourceIndex.coerceIn(0, (playable.streams.size - 1).coerceAtLeast(0)),
            startPositionMs = request.startPositionMs,
        )
    }

    /** Build a playable target for a device file or a direct URL, without using the catalog. */
    private fun loadExternalMedia(url: String) {
        val name = request.externalTitle?.takeIf { it.isNotBlank() }
            ?: Uri.parse(url).lastPathSegment?.takeIf { it.isNotBlank() }
            ?: "Video"
        val isFile = url.startsWith("content://") || url.startsWith("file://")
        val item = CatalogItem(
            id = request.itemId.ifBlank { "external:$url" },
            title = name,
            category = MediaCategory.VIDEO,
            sources = listOf(StreamSource(url = url, format = StreamFormat.MP4)),
        )
        val playable = PlayableMedia(
            item = item,
            episode = null,
            streams = listOf(
                ResolvedStream(
                    url = url,
                    format = StreamFormat.MP4,
                    label = if (isFile) "On this device" else "Direct stream",
                    hostedOnServer = false,
                ),
            ),
            title = name,
            subtitle = request.externalSubtitle?.takeIf { it.isNotBlank() } ?: if (isFile) "My storage" else null,
        )
        media = playable
        _ui.update { it.copy(title = playable.title, subtitle = playable.subtitle, sources = playable.streams) }
        startPlayback(playable = playable, sourceIndex = 0, startPositionMs = request.startPositionMs)
    }

    private fun startPlayback(
        playable: PlayableMedia,
        sourceIndex: Int,
        startPositionMs: Long,
        forceRemote: Boolean = false,
    ) {
        val stream = playable.streams.getOrNull(sourceIndex)
        if (stream == null) {
            _ui.update { it.copy(loading = false, isBuffering = false, error = "No playable stream is configured for this title.") }
            return
        }
        currentSourceIndex = sourceIndex
        pollTicks = 0
        sourceReady = false

        // Play a finished offline download instead of the remote link.
        val localPath = if (forceRemote) null else downloadRepository.localPath(playable.item.id, playable.episode?.id)
        usingLocalFile = localPath != null
        val effectiveStream = if (localPath != null) {
            stream.copy(url = Uri.fromFile(File(localPath)).toString(), format = StreamFormat.MP4)
        } else {
            stream
        }
        activeStream = effectiveStream
        val preferredFormat = workingFormats[effectiveStream.url] ?: effectiveStream.format
        formatCandidates = if (isExternalMedia) {
            listOf(StreamFormat.MP4)
        } else {
            buildList {
                add(preferredFormat)
                listOf(StreamFormat.HLS, StreamFormat.DASH, StreamFormat.MP4).forEach { if (it != preferredFormat) add(it) }
            }
        }
        candidateIndex = 0
        attemptStartMs = startPositionMs.coerceAtLeast(0L)

        // New source: back to Auto quality, same speed.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setForceHighestSupportedBitrate(false)
            .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
            .setMaxVideoBitrate(Int.MAX_VALUE)
            .build()

        val next = nextEpisode(playable)?.let { episode ->
            UpNextInfo(
                episodeId = episode.id,
                code = episode.code,
                title = episode.title,
                thumbnailUrl = episode.thumbnailUrl,
            )
        }
        val intro = introRange(playable)

        _ui.update {
            it.copy(
                loading = false,
                error = null,
                isBuffering = true,
                ended = false,
                title = playable.title,
                subtitle = playable.subtitle,
                sources = playable.streams,
                selectedSourceIndex = sourceIndex,
                selectedQualityHeight = null,
                videoQualities = emptyList(),
                audioTracks = emptyList(),
                selectedAudioId = null,
                textTracks = emptyList(),
                selectedTextId = null,
                positionMs = startPositionMs.coerceAtLeast(0L),
                durationMs = 0L,
                bufferedMs = 0L,
                upNext = next,
                upNextWindow = false,
                showSkipIntro = false,
                introEndMs = intro?.second,
            )
        }

        player.setMediaSource(buildMediaSource(appContext, effectiveStream, preferredFormat), attemptStartMs)
        player.prepare()
        player.playWhenReady = true
    }

    private fun buildMediaSource(context: Context, stream: ResolvedStream, format: StreamFormat): MediaSource {
        val mediaItem = MediaItem.fromUri(Uri.parse(stream.url))
        val dataSourceFactory = dataSourceFactory(context)
        // External streams are always progressive files; an optional second audio stream is merged in.
        if (isExternalMedia) {
            val videoSource = ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem)
            val audioUrl = request.externalAudioUrl
            if (!audioUrl.isNullOrBlank()) {
                val audioSource = ProgressiveMediaSource.Factory(dataSourceFactory)
                    .createMediaSource(MediaItem.fromUri(Uri.parse(audioUrl)))
                return MergingMediaSource(videoSource, audioSource)
            }
            return videoSource
        }
        return when (format) {
            StreamFormat.HLS -> HlsMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem)
            StreamFormat.DASH -> DashMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem)
            StreamFormat.MP4, StreamFormat.AUTO -> ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem)
        }
    }

    private fun dataSourceFactory(context: Context): DefaultDataSource.Factory {
        val userAgent = request.externalUserAgent
        return if (isExternalMedia && !userAgent.isNullOrBlank()) {
            DefaultDataSource.Factory(context, DefaultHttpDataSource.Factory().setUserAgent(userAgent))
        } else {
            DefaultDataSource.Factory(context)
        }
    }

    // ---- Netflix-style helpers ----

    private fun nextEpisode(playable: PlayableMedia): Episode? {
        val episodes = playable.item.episodesSorted
        val index = episodes.indexOfFirst { it.id == playable.episode?.id }
        if (index < 0) return null
        return episodes.drop(index + 1).firstOrNull { it.sources.isNotEmpty() }
    }

    /** Intro range (start, end) from the episode, or from the title when the episode has none. */
    private fun introRange(playable: PlayableMedia): Pair<Long, Long>? {
        val episode = playable.episode
        val episodeRange = episode?.let { ep ->
            val start = ep.introStartMs
            val end = ep.introEndMs
            if (start != null && end != null) start to end else null
        }
        val range = episodeRange ?: run {
            val start = playable.item.introStartMs
            val end = playable.item.introEndMs
            if (start != null && end != null) start to end else null
        } ?: return null
        val (start, end) = range
        return if (start >= 0L && end > start + 2_000L) start to end else null
    }

    private fun shouldShowSkipIntro(position: Long): Boolean {
        val playable = media ?: return false
        val (start, end) = introRange(playable) ?: return false
        return position in start..(end - 1_500L)
    }

    private fun shouldShowUpNext(position: Long, duration: Long, ended: Boolean): Boolean {
        val current = media ?: return false
        if (current.episode == null || _ui.value.upNext == null) return false
        if (ended) return true
        if (duration <= 0L) return false
        // Show the next-episode card during the last minute of the episode.
        return position >= (duration * 0.65).toLong() && duration - position <= 60_000L
    }

    /** Jump to the end of the intro. */
    fun skipIntro() {
        val end = _ui.value.introEndMs ?: return
        player.seekTo(end)
        _ui.update { it.copy(positionMs = end, showSkipIntro = false) }
    }

    /** Start the next episode of an episodic title. */
    fun playNext() {
        val current = media ?: return
        if (current.episode == null) return
        val loadedCatalog = catalog ?: return
        val next = nextEpisode(current) ?: return
        // Guard against a double tap and the countdown firing at the same moment.
        val now = System.currentTimeMillis()
        if (now - lastPlayNextAt < 800L) return
        lastPlayNextAt = now
        persistProgress(finished = true)
        val resolved = catalogRepository.resolvePlayable(loadedCatalog, current.item.id, next.id) ?: return
        media = resolved
        startPlayback(resolved, 0, 0L)
    }

    // ---- Controls ----

    fun togglePlayPause() {
        val state = _ui.value
        if (state.error != null) return
        when {
            state.ended -> {
                player.seekTo(0L)
                player.play()
                _ui.update { it.copy(ended = false, upNextWindow = false) }
            }
            player.isPlaying -> player.pause()
            else -> player.play()
        }
    }

    fun seekBy(deltaMs: Long) {
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: _ui.value.durationMs
        val upper = if (duration > 0L) duration else Long.MAX_VALUE
        val target = (player.currentPosition + deltaMs).coerceIn(0L, upper)
        player.seekTo(target)
        _ui.update { it.copy(positionMs = target, ended = false) }
    }

    fun seekTo(positionMs: Long) {
        val duration = _ui.value.durationMs
        val target = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        player.seekTo(target)
        _ui.update { it.copy(positionMs = target, ended = false) }
    }

    fun setSpeed(speed: Float) {
        player.setPlaybackSpeed(speed)
        _ui.update { it.copy(speed = speed) }
    }

    /** [height] = null means Auto. */
    fun selectQuality(height: Int?) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setForceHighestSupportedBitrate(height != null)
            .setMaxVideoSize(Int.MAX_VALUE, height ?: Int.MAX_VALUE)
            .setMaxVideoBitrate(Int.MAX_VALUE)
            .build()
        _ui.update { it.copy(selectedQualityHeight = height) }
    }

    fun selectAudio(option: AudioTrackOption) {
        val group = player.currentTracks.groups.getOrNull(option.groupIndex) ?: return
        if (group.type != C.TRACK_TYPE_AUDIO) return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .addOverride(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
            .build()
        _ui.update { it.copy(selectedAudioId = option.id) }
    }

    /** [option] = null turns subtitles off. */
    fun selectSubtitles(option: TextTrackOption?) {
        val builder = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
        if (option == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            val group = player.currentTracks.groups.getOrNull(option.groupIndex) ?: return
            if (group.type != C.TRACK_TYPE_TEXT) return
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .addOverride(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
        }
        player.trackSelectionParameters = builder.build()
        _ui.update { it.copy(selectedTextId = option?.id) }
    }

    /** Switch between configured sources of the same episode/title, keeping the position. */
    fun selectSource(index: Int) {
        val playable = media ?: return
        if (index == currentSourceIndex || index !in playable.streams.indices) return
        persistProgress()
        startPlayback(playable, index, player.currentPosition.coerceAtLeast(0L))
    }

    fun retry() {
        val playable = media
        if (playable == null) {
            viewModelScope.launch { load() }
            return
        }
        startPlayback(playable, currentSourceIndex, _ui.value.positionMs)
    }

    /** Called when the app goes to the background. */
    fun onBackground() {
        if (player.isPlaying) player.pause()
        persistProgress()
    }

    private fun persistProgress(finished: Boolean = false) {
        // External media (device files, YouTube) does not belong to the catalog history.
        if (isExternalMedia) return
        // Do not save when the player still holds the previous source (for example
        // right after switching episode); that would write a wrong resume point.
        if (!sourceReady && !finished) return
        val playable = media ?: return
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: return
        val position = if (finished) duration else player.currentPosition.coerceIn(0L, duration)
        if (!finished && position < 1500L) return
        viewModelScope.launch(Dispatchers.IO) {
            libraryRepository.saveProgress(playable, position, duration)
        }
    }

    private fun refreshTracks() {
        val tracks = player.currentTracks
        val qualities = sortedSetOf<Int>(compareByDescending { it })
        val audio = mutableListOf<AudioTrackOption>()
        val text = mutableListOf<TextTrackOption>()
        var selectedAudioId: String? = null
        var selectedTextId: String? = null

        tracks.groups.forEachIndexed { groupIndex, group ->
            for (trackIndex in 0 until group.length) {
                if (!group.isTrackSupported(trackIndex)) continue
                val format = group.getTrackFormat(trackIndex)
                when (group.type) {
                    C.TRACK_TYPE_VIDEO -> if (format.height > 0) qualities.add(format.height)
                    C.TRACK_TYPE_AUDIO -> {
                        val id = trackId(groupIndex, group.mediaTrackGroup.id, trackIndex)
                        audio.add(AudioTrackOption(groupIndex, trackIndex, id, trackLabel(format, "Audio ${audio.size + 1}")))
                        if (group.isSelected && group.isTrackSelected(trackIndex)) selectedAudioId = id
                    }
                    C.TRACK_TYPE_TEXT -> {
                        val id = trackId(groupIndex, group.mediaTrackGroup.id, trackIndex)
                        text.add(TextTrackOption(groupIndex, trackIndex, id, trackLabel(format, "Subtitle ${text.size + 1}")))
                        if (group.isSelected && group.isTrackSelected(trackIndex)) selectedTextId = id
                    }
                }
            }
        }

        _ui.update { current ->
            current.copy(
                videoQualities = qualities.map { height -> VideoQuality(height) },
                selectedQualityHeight = current.selectedQualityHeight?.takeIf { height -> qualities.contains(height) },
                audioTracks = audio,
                selectedAudioId = selectedAudioId ?: current.selectedAudioId?.takeIf { id -> audio.any { it.id == id } },
                textTracks = text,
                selectedTextId = selectedTextId ?: current.selectedTextId?.takeIf { id -> text.any { it.id == id } },
            )
        }
    }

    private fun trackId(groupIndex: Int, groupKey: String, trackIndex: Int): String = "$groupIndex:$groupKey:$trackIndex"

    private fun trackLabel(format: Format, fallback: String): String {
        val language = format.language
        val languageName = if (language.isNullOrBlank() || language.equals("und", true)) {
            null
        } else {
            Locale.forLanguageTag(language).displayLanguage?.takeIf { it.isNotBlank() && !it.equals("und", true) } ?: language
        }
        val label = format.label?.takeIf { it.isNotBlank() }
        return listOfNotNull(languageName, label).distinct().joinToString(" · ").ifBlank { fallback }
    }

    private fun describeError(error: PlaybackException): String = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        -> "No connection to the stream. Check your network and try again."
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "The stream server refused the request. The source may have moved or expired."
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        -> "This device cannot decode the video stream."
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
        -> "The stream is not a playable video file, or the source format does not match the link. Check the source link and try again."
        else -> "This stream could not be played (${error.errorCodeName})."
    }

    override fun onCleared() {
        val playable = media
        val duration = if (sourceReady) player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L else 0L
        val position = player.currentPosition.coerceAtLeast(0L)
        if (!isExternalMedia && playable != null && duration > 0L && position >= 1500L) {
            // viewModelScope is cancelled now, so save the final position synchronously.
            runBlocking(Dispatchers.IO) {
                libraryRepository.saveProgress(playable, position.coerceAtMost(duration), duration)
            }
        }
        player.removeListener(listener)
        player.release()
        super.onCleared()
    }

    private companion object {
        const val TAG = "PlayerViewModel"
    }
}
