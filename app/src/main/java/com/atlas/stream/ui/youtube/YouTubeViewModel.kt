package com.atlas.stream.ui.youtube

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.atlas.stream.data.youtube.YouTubeAuthRepository
import com.atlas.stream.data.youtube.YouTubeLinks
import com.atlas.stream.data.youtube.YouTubeRepository
import com.atlas.stream.data.youtube.YouTubeVideo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface YouTubeAccount {
    data object SignedOut : YouTubeAccount
    data object SigningIn : YouTubeAccount
    data class SignedIn(val name: String) : YouTubeAccount
}

enum class YouTubeFeedTab(val label: String) { FEED("Feed"), LIKED("Liked") }

data class YouTubeState(
    val searching: Boolean = false,
    val searched: Boolean = false,
    val results: List<YouTubeVideo> = emptyList(),
    val error: String? = null,
    val account: YouTubeAccount = YouTubeAccount.SignedOut,
    val accountError: String? = null,
    val feedTab: YouTubeFeedTab = YouTubeFeedTab.FEED,
    val feedLoading: Boolean = false,
    val feed: List<YouTubeVideo> = emptyList(),
    val liked: List<YouTubeVideo> = emptyList(),
    val feedError: String? = null,
)

class YouTubeViewModel(
    private val repository: YouTubeRepository,
    private val auth: YouTubeAuthRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(YouTubeState())
    val state: StateFlow<YouTubeState> = _state.asStateFlow()

    private var job: Job? = null

    init {
        viewModelScope.launch {
            if (!auth.hasStoredSession()) return@launch
            val token = auth.accessToken()
            if (token == null) {
                auth.signOut()
                return@launch
            }
            val name = auth.accountName()
                ?: runCatching { repository.channelTitle(token) }.getOrNull()?.also(auth::saveAccountName)
                ?: "YouTube"
            _state.update { it.copy(account = YouTubeAccount.SignedIn(name)) }
            loadFeed(YouTubeFeedTab.FEED)
        }
    }

    // ---- Search ----

    /** Runs a search, or resolves a pasted YouTube link / video ID into one result. */
    fun search(rawQuery: String) {
        val query = rawQuery.trim()
        if (query.isEmpty()) return
        job?.cancel()
        job = viewModelScope.launch {
            _state.update { it.copy(searching = true, error = null) }
            try {
                val linkId = YouTubeLinks.videoId(query)
                val videos = if (linkId != null) {
                    val meta = repository.metadata(linkId)
                    listOf(
                        YouTubeVideo(
                            id = linkId,
                            title = meta?.first?.takeIf { it.isNotBlank() } ?: "YouTube video",
                            channel = meta?.second.orEmpty(),
                            durationText = "",
                            thumbnailUrl = "https://i.ytimg.com/vi/$linkId/hqdefault.jpg",
                        ),
                    )
                } else {
                    repository.search(query)
                }
                _state.update {
                    it.copy(searching = false, searched = true, results = videos, error = null)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        searching = false,
                        searched = true,
                        results = emptyList(),
                        error = "YouTube could not be reached. Check your connection and try again.",
                    )
                }
            }
        }
    }

    /** Back to the signed-in feed (or the first screen). */
    fun clearSearch() {
        job?.cancel()
        _state.update { it.copy(searching = false, searched = false, results = emptyList(), error = null) }
    }

    // ---- Google account ----

    fun signIn() {
        if (_state.value.account is YouTubeAccount.SigningIn) return
        _state.update { it.copy(account = YouTubeAccount.SigningIn, accountError = null) }
        viewModelScope.launch {
            try {
                auth.signIn()
                val token = auth.accessToken() ?: error("Google sign-in did not return a token.")
                val name = runCatching { repository.channelTitle(token) }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?.also(auth::saveAccountName)
                    ?: "YouTube"
                _state.update {
                    it.copy(
                        account = YouTubeAccount.SignedIn(name),
                        searched = false,
                        searching = false,
                        results = emptyList(),
                        error = null,
                    )
                }
                loadFeed(YouTubeFeedTab.FEED)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        account = YouTubeAccount.SignedOut,
                        accountError = error.message ?: "Google sign-in failed.",
                    )
                }
            }
        }
    }

    fun signOut() {
        auth.signOut()
        _state.update {
            it.copy(
                account = YouTubeAccount.SignedOut,
                accountError = null,
                feed = emptyList(),
                liked = emptyList(),
                feedError = null,
                feedTab = YouTubeFeedTab.FEED,
                searched = false,
                results = emptyList(),
            )
        }
    }

    fun selectFeedTab(tab: YouTubeFeedTab) {
        _state.update { it.copy(feedTab = tab) }
        val state = _state.value
        if (state.account !is YouTubeAccount.SignedIn || state.feedLoading) return
        when (tab) {
            YouTubeFeedTab.FEED -> if (state.feed.isEmpty()) loadFeed(tab)
            YouTubeFeedTab.LIKED -> if (state.liked.isEmpty()) loadFeed(tab)
        }
    }

    fun retryFeed() {
        val tab = _state.value.feedTab
        _state.update { it.copy(feedLoading = false) }
        loadFeed(tab, force = true)
    }

    private fun loadFeed(tab: YouTubeFeedTab, force: Boolean = false) {
        if (_state.value.feedLoading) return
        _state.update { it.copy(feedLoading = true, feedError = null) }
        viewModelScope.launch {
            try {
                val token = auth.accessToken() ?: error("Your Google session expired. Sign in again.")
                val videos = when (tab) {
                    YouTubeFeedTab.FEED -> repository.feedVideos(token)
                    YouTubeFeedTab.LIKED -> repository.likedVideos(token)
                }
                _state.update { state ->
                    when (tab) {
                        YouTubeFeedTab.FEED -> state.copy(feed = videos, feedLoading = false, feedError = null)
                        YouTubeFeedTab.LIKED -> state.copy(liked = videos, feedLoading = false, feedError = null)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.update {
                    it.copy(feedLoading = false, feedError = error.message ?: "The YouTube feed could not be loaded.")
                }
            }
        }
    }
}
