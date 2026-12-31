package com.atlas.stream.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.atlas.stream.AppContainer
import com.atlas.stream.AtlasApp
import com.atlas.stream.data.model.PlaybackRequest
import com.atlas.stream.ui.admin.AdminSession
import com.atlas.stream.ui.admin.AdminViewModel
import com.atlas.stream.ui.details.DetailsViewModel
import com.atlas.stream.ui.home.HomeViewModel
import com.atlas.stream.ui.library.LibraryViewModel
import com.atlas.stream.ui.player.PlayerViewModel
import com.atlas.stream.ui.search.SearchViewModel
import com.atlas.stream.ui.storage.LocalStorageViewModel
import com.atlas.stream.ui.youtube.YouTubeViewModel

@Composable
fun rememberContainer(): AppContainer {
    val context = LocalContext.current
    return remember(context) { (context.applicationContext as AtlasApp).container }
}

/** Factories for every screen ViewModel. */
object AtlasViewModels {
    fun home(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
        initializer { HomeViewModel(container.catalogRepository, container.libraryRepository) }
    }

    fun search(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
        initializer { SearchViewModel(container.catalogRepository, container.appContext) }
    }

    fun library(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
        initializer {
            LibraryViewModel(
                container.libraryRepository,
                container.downloadRepository,
                container.profileRepository,
            )
        }
    }

    fun details(container: AppContainer, itemId: String): ViewModelProvider.Factory = viewModelFactory {
        initializer {
            DetailsViewModel(
                catalogRepository = container.catalogRepository,
                libraryRepository = container.libraryRepository,
                downloadRepository = container.downloadRepository,
                itemId = itemId,
            )
        }
    }

    fun admin(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
        initializer { AdminViewModel(container.adminClient, AdminSession.password.orEmpty()) }
    }

    fun localStorage(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
        initializer { LocalStorageViewModel(container.localMediaRepository) }
    }

    fun youtube(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
        initializer { YouTubeViewModel(container.youTubeRepository, container.youTubeAuthRepository) }
    }

    fun player(container: AppContainer, request: PlaybackRequest): ViewModelProvider.Factory = viewModelFactory {
        initializer {
            PlayerViewModel(
                appContext = container.appContext,
                catalogRepository = container.catalogRepository,
                libraryRepository = container.libraryRepository,
                downloadRepository = container.downloadRepository,
                request = request,
            )
        }
    }
}
