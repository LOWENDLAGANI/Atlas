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
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.atlas.stream.data.model.PlayableMedia
import com.atlas.stream.data.model.PlaybackRequest
import com.atlas.stream.data.model.ResolvedStream
import com.atlas.stream.data.model.StreamFormat
import com.atlas.stream.data.repository.CatalogRepository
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
)

/**
 * Owns one ExoPlayer for one playback target.
 * Watches the player, exposes UI state, and saves progress to Room every ~2 seconds,
 * on pause, on end, on background and when the screen is closed.
 */
@OptIn(UnstableApi::class)
class PlayerViewModel(
    private val appContext: Context,
    private val catalogRepository: CatalogRepository,
    private val libraryRepository: LibraryRepository,
    private val request: PlaybackRequest,
) : ViewModel() {

    private val _ui = MutableStateFlow(PlayerUiState())
    val ui: StateFlow<PlayerUiState> = _ui.asStateFlow()

    val player: ExoPlayer = ExoPlayer.Builder(appContext)
        .setTrackSelector(DefaultTrackSelector(appContext))
        .build()

    private var media: PlayableMedia? = null
    private var currentSourceIndex: Int = request.sourceIndex
    private var pollTicks: Int = 0

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _ui.update { it.copy(isPlaying = isPlaying) }
            if (!isPlaying) persistProgress()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> _ui.update { it.copy(isBuffering = true) }
                Player.STATE_READY -> {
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
                    _ui.update { it.copy(isBuffering = false, isPlaying = false, ended = true) }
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
            _ui.update { it.copy(isBuffering = false, isPlaying = false, error = describeError(error)) }
        }
    }

    init {
        player.addListener(listener)
        viewModelScope.launch { load() }
        viewModelScope.launch {
            while (isActive) {
                val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                _ui.update {
                    it.copy(
                        positionMs = player.currentPosition.coerceAtLeast(0L),
                        durationMs = if (duration > 0L) duration else it.durationMs,
                        bufferedMs = player.bufferedPosition.coerceAtLeast(0L),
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
        val catalog = catalogRepository.catalog().getOrElse { throwable ->
            Log.w(TAG, "Catalog load failed", throwable)
            _ui.update { it.copy(loading = false, error = "The catalog could not be loaded. Check your connection and try again.") }
            return
        }
        val playable = catalogRepository.resolvePlayable(catalog, request.itemId, request.episodeId)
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

    private fun startPlayback(playable: PlayableMedia, sourceIndex: Int, startPositionMs: Long) {
        val stream = playable.streams.getOrNull(sourceIndex)
        if (stream == null) {
            _ui.update { it.copy(loading = false, isBuffering = false, error = "No playable stream is configured for this title.") }
            return
        }
        currentSourceIndex = sourceIndex
        pollTicks = 0

        // New source: back to Auto quality, same speed.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setForceHighestSupportedBitrate(false)
            .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
            .setMaxVideoBitrate(Int.MAX_VALUE)
            .build()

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
            )
        }

        player.setMediaSource(buildMediaSource(appContext, stream), startPositionMs.coerceAtLeast(0L))
        player.prepare()
        player.playWhenReady = true
    }

    private fun buildMediaSource(context: Context, stream: ResolvedStream): MediaSource {
        val mediaItem = MediaItem.fromUri(Uri.parse(stream.url))
        val dataSourceFactory = DefaultDataSource.Factory(context)
        return when (stream.format) {
            StreamFormat.HLS -> HlsMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem)
            StreamFormat.DASH -> DashMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem)
            StreamFormat.MP4, StreamFormat.AUTO -> ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem)
        }
    }

    // ---- Controls ----

    fun togglePlayPause() {
        val state = _ui.value
        if (state.error != null) return
        when {
            state.ended -> {
                player.seekTo(0L)
                player.play()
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
        else -> "This stream could not be played (${error.errorCodeName})."
    }

    override fun onCleared() {
        val playable = media
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        val position = player.currentPosition.coerceAtLeast(0L)
        if (playable != null && duration > 0L && position >= 1500L) {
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
