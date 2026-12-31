package com.atlas.stream.ui.youtube

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.atlas.stream.data.youtube.YouTubeVideo
import com.atlas.stream.ui.AtlasViewModels
import com.atlas.stream.ui.components.Artwork
import com.atlas.stream.ui.components.AtlasChoiceChip
import com.atlas.stream.ui.components.AtlasEmptyState
import com.atlas.stream.ui.components.CaptionText
import com.atlas.stream.ui.components.EyebrowText
import com.atlas.stream.ui.components.GlassIconButton
import com.atlas.stream.ui.components.GlassPanel
import com.atlas.stream.ui.components.GlassPillButton
import com.atlas.stream.ui.components.ObsidianBackground
import com.atlas.stream.ui.rememberContainer
import com.atlas.stream.ui.theme.Champagne
import com.atlas.stream.ui.theme.Ivory
import com.atlas.stream.ui.theme.TextSecondary
import com.atlas.stream.ui.theme.TextTertiary

/** "YouTube" session: search or paste a link, then play in the embedded player. */
@Composable
fun YouTubeScreen(onSwitchMode: () -> Unit) {
    val container = rememberContainer()
    val viewModel: YouTubeViewModel = viewModel(factory = AtlasViewModels.youtube(container))
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    var query by remember { mutableStateOf("") }
    var playing by remember { mutableStateOf<YouTubeVideo?>(null) }

    val current = playing
    if (current != null) {
        YouTubePlaybackScreen(
            video = current,
            onBack = { playing = null },
        )
        return
    }

    // The system back button returns to the session choice screen instead of closing the app.
    BackHandler { onSwitchMode() }

    ObsidianBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton(
                        icon = Icons.Rounded.ArrowBack,
                        contentDescription = "Switch session",
                        onClick = onSwitchMode,
                        size = 42.dp,
                        iconSize = 20.dp,
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        EyebrowText("Search and play")
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "YouTube",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Ivory,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.07f))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = "Search YouTube or paste a link",
                                style = MaterialTheme.typography.bodyLarge,
                                color = TextTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ivory),
                            cursorBrush = SolidColor(Champagne),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    focusManager.clearFocus()
                                    viewModel.search(query)
                                },
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (query.isNotEmpty()) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear search",
                                tint = TextSecondary,
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        query = ""
                                        viewModel.clearSearch()
                                    },
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    GlassIconButton(
                        icon = Icons.Rounded.Search,
                        contentDescription = "Search YouTube",
                        onClick = {
                            focusManager.clearFocus()
                            viewModel.search(query)
                        },
                        size = 46.dp,
                        iconSize = 20.dp,
                    )
                }
                Spacer(Modifier.height(12.dp))
                AccountRow(state = state, onSignIn = viewModel::signIn, onSignOut = viewModel::signOut)
                if (state.searched && state.results.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "${state.results.size} ${if (state.results.size == 1) "result" else "results"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                    )
                }
                Spacer(Modifier.height(8.dp))
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when {
                    state.searching -> {
                        CircularProgressIndicator(
                            color = Champagne,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(40.dp),
                        )
                    }

                    state.error != null -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(horizontal = 20.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            AtlasEmptyState(
                                icon = Icons.Rounded.Search,
                                title = "Search failed",
                                message = state.error.orEmpty(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(12.dp))
                            GlassPillButton(
                                text = "Try again",
                                icon = Icons.Rounded.Refresh,
                                onClick = { viewModel.search(query) },
                            )
                        }
                    }

                    !state.searched && state.account is YouTubeAccount.SignedIn -> {
                        FeedSection(
                            state = state,
                            onSelectTab = viewModel::selectFeedTab,
                            onRetry = viewModel::retryFeed,
                            onPlay = { playing = it },
                        )
                    }

                    !state.searched -> {
                        AtlasEmptyState(
                            icon = Icons.Rounded.Search,
                            title = "Find a video",
                            message = "Type a search, or paste a YouTube link or video ID. Videos play inside Atlas without ads. Sign in with Google to sync your subscriptions and liked videos.",
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                    }

                    state.results.isEmpty() -> {
                        AtlasEmptyState(
                            icon = Icons.Rounded.Search,
                            title = "No results",
                            message = "Try other words, or paste a YouTube link.",
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 40.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(state.results, key = { it.id }) { video ->
                                YouTubeResultRow(
                                    video = video,
                                    onClick = { playing = video },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountRow(
    state: YouTubeState,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
) {
    when (val account = state.account) {
        YouTubeAccount.SignedOut -> {
            Column {
                GlassPillButton(
                    text = "Sign in with Google",
                    icon = Icons.Rounded.AccountCircle,
                    onClick = onSignIn,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                )
                state.accountError?.takeIf { it.isNotBlank() }?.let { message ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
        }

        YouTubeAccount.SigningIn -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    color = Champagne,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(10.dp))
                CaptionText("Finish sign-in in your browser, then come back")
            }
        }

        is YouTubeAccount.SignedIn -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CaptionText(
                    text = "Signed in as ${account.name}",
                    modifier = Modifier.weight(1f),
                )
                GlassPillButton(
                    text = "Sign out",
                    icon = Icons.Rounded.Logout,
                    onClick = onSignOut,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun FeedSection(
    state: YouTubeState,
    onSelectTab: (YouTubeFeedTab) -> Unit,
    onRetry: () -> Unit,
    onPlay: (YouTubeVideo) -> Unit,
) {
    val videos = when (state.feedTab) {
        YouTubeFeedTab.FEED -> state.feed
        YouTubeFeedTab.LIKED -> state.liked
    }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            YouTubeFeedTab.entries.forEach { tab ->
                AtlasChoiceChip(
                    text = tab.label,
                    selected = state.feedTab == tab,
                    onClick = { onSelectTab(tab) },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                state.feedLoading -> {
                    CircularProgressIndicator(
                        color = Champagne,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(40.dp),
                    )
                }

                state.feedError != null -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AtlasEmptyState(
                            icon = Icons.Rounded.AccountCircle,
                            title = "Could not load your feed",
                            message = state.feedError,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(12.dp))
                        GlassPillButton(
                            text = "Try again",
                            icon = Icons.Rounded.Refresh,
                            onClick = onRetry,
                        )
                    }
                }

                videos.isEmpty() -> {
                    AtlasEmptyState(
                        icon = Icons.Rounded.AccountCircle,
                        title = if (state.feedTab == YouTubeFeedTab.FEED) "No uploads from your subscriptions" else "No liked videos",
                        message = if (state.feedTab == YouTubeFeedTab.FEED) {
                            "Subscribe to channels on YouTube and their newest uploads will appear here."
                        } else {
                            "Videos you like on YouTube will appear here."
                        },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 40.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(videos, key = { it.id }) { video ->
                            YouTubeResultRow(
                                video = video,
                                onClick = { onPlay(video) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YouTubeResultRow(video: YouTubeVideo, onClick: () -> Unit) {
    GlassPanel(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        fillTopAlpha = 0.56f,
        fillBottomAlpha = 0.44f,
        onClick = onClick,
        onClickLabel = "Play ${video.title}",
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 116.dp, height = 66.dp)
                    .clip(RoundedCornerShape(14.dp)),
            ) {
                Artwork(
                    model = video.thumbnailUrl,
                    contentDescription = video.title,
                    fallbackTitle = video.title,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = Ivory,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (video.channel.isNotBlank() || video.durationText.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = listOf(video.channel, video.durationText)
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
