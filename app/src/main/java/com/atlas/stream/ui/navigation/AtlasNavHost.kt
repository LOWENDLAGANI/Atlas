package com.atlas.stream.ui.navigation

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.atlas.stream.data.model.PlaybackRequest
import com.atlas.stream.ui.about.AboutScreen
import com.atlas.stream.ui.admin.AdminScreen
import com.atlas.stream.ui.admin.AdminSession
import com.atlas.stream.ui.components.AtlasBottomBar
import com.atlas.stream.ui.components.AtlasTab
import com.atlas.stream.ui.details.DetailsScreen
import com.atlas.stream.ui.home.HomeScreen
import com.atlas.stream.ui.library.LibraryScreen
import com.atlas.stream.ui.player.PlayerScreen
import com.atlas.stream.ui.search.SearchScreen
import com.atlas.stream.ui.theme.Obsidian
import com.atlas.stream.ui.trailer.TrailerScreen

object Routes {
    const val HOME = "home"
    const val SEARCH = "search"
    const val LIBRARY = "library"
    const val ABOUT = "about"
    const val ADMIN = "admin"
    const val DETAILS = "details/{itemId}"
    const val PLAYER = "player?itemId={itemId}&episodeId={episodeId}&position={position}&source={source}"
    const val TRAILER = "trailer?url={url}"

    fun details(itemId: String): String = "details/${Uri.encode(itemId)}"

    fun trailer(url: String): String = "trailer?url=${Uri.encode(url)}"

    fun player(request: PlaybackRequest): String {
        val episode = request.episodeId?.let(Uri::encode) ?: ""
        return "player?itemId=${Uri.encode(request.itemId)}&episodeId=$episode" +
            "&position=${request.startPositionMs}&source=${request.sourceIndex}"
    }
}

@Composable
fun AtlasNavHost(onSwitchSession: () -> Unit) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute == Routes.HOME || currentRoute == Routes.SEARCH || currentRoute == Routes.LIBRARY

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Obsidian),
    ) {
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            enterTransition = {
                fadeIn(tween(260)) + slideInHorizontally(tween(300)) { it / 14 }
            },
            exitTransition = {
                fadeOut(tween(200))
            },
            popEnterTransition = {
                fadeIn(tween(240))
            },
            popExitTransition = {
                fadeOut(tween(200)) + slideOutHorizontally(tween(240)) { it / 14 }
            },
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onItemClick = { itemId -> navController.navigate(Routes.details(itemId)) },
                    onPlay = { request -> navController.navigate(Routes.player(request)) },
                    onOpenSearch = { navController.navigateToTab(AtlasTab.SEARCH) },
                    onTrailer = { url -> navController.navigate(Routes.trailer(url)) },
                )
            }

            composable(Routes.SEARCH) {
                SearchScreen(
                    onItemClick = { itemId -> navController.navigate(Routes.details(itemId)) },
                )
            }

            composable(Routes.LIBRARY) {
                LibraryScreen(
                    onItemClick = { itemId -> navController.navigate(Routes.details(itemId)) },
                    onPlay = { request -> navController.navigate(Routes.player(request)) },
                    onOpenAbout = { navController.navigate(Routes.ABOUT) },
                    onSwitchSession = onSwitchSession,
                )
            }

            composable(Routes.ABOUT) {
                AboutScreen(
                    onBack = { navController.popBackStack() },
                    onUnlocked = { password ->
                        AdminSession.password = password
                        navController.navigate(Routes.ADMIN)
                    },
                )
            }

            composable(Routes.ADMIN) {
                AdminScreen(
                    onExit = {
                        AdminSession.password = null
                        navController.popBackStack()
                    },
                )
            }

            composable(
                route = Routes.DETAILS,
                arguments = listOf(navArgument("itemId") { type = NavType.StringType }),
            ) { entry ->
                val itemId = entry.arguments?.getString("itemId").orEmpty()
                DetailsScreen(
                    itemId = itemId,
                    onBack = { navController.popBackStack() },
                    onPlay = { request -> navController.navigate(Routes.player(request)) },
                    onItemClick = { id -> navController.navigate(Routes.details(id)) },
                    onTrailer = { url -> navController.navigate(Routes.trailer(url)) },
                )
            }

            composable(
                route = Routes.TRAILER,
                arguments = listOf(navArgument("url") { type = NavType.StringType }),
            ) { entry ->
                val url = entry.arguments?.getString("url").orEmpty()
                TrailerScreen(
                    url = url,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(
                route = Routes.PLAYER,
                arguments = listOf(
                    navArgument("itemId") { type = NavType.StringType },
                    navArgument("episodeId") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("position") {
                        type = NavType.LongType
                        defaultValue = 0L
                    },
                    navArgument("source") {
                        type = NavType.IntType
                        defaultValue = 0
                    },
                ),
            ) { entry ->
                val args = entry.arguments
                val request = PlaybackRequest(
                    itemId = args?.getString("itemId").orEmpty(),
                    episodeId = args?.getString("episodeId").orEmpty().ifBlank { null },
                    startPositionMs = args?.getLong("position") ?: 0L,
                    sourceIndex = args?.getInt("source") ?: 0,
                )
                PlayerScreen(
                    request = request,
                    onBack = { navController.popBackStack() },
                )
            }
        }

        AnimatedVisibility(
            visible = showBottomBar,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            AtlasBottomBar(
                currentRoute = currentRoute,
                onSelect = { tab -> navController.navigateToTab(tab) },
            )
        }
    }
}

private fun NavHostController.navigateToTab(tab: AtlasTab) {
    navigate(tab.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
