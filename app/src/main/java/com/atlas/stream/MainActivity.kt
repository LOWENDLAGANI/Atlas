package com.atlas.stream

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atlas.stream.data.update.AvailableUpdate
import com.atlas.stream.ui.auth.AuthScreen
import com.atlas.stream.ui.mode.AppMode
import com.atlas.stream.ui.mode.ModeChoiceScreen
import com.atlas.stream.ui.navigation.AtlasNavHost
import com.atlas.stream.ui.profile.ProfilePickerScreen
import com.atlas.stream.ui.rememberContainer
import com.atlas.stream.ui.splash.SplashScreen
import com.atlas.stream.ui.storage.LocalStorageScreen
import com.atlas.stream.ui.theme.AtlasTheme
import com.atlas.stream.ui.update.UpdateDialog
import com.atlas.stream.ui.youtube.YouTubeScreen
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            AtlasTheme {
                val container = rememberContainer()
                val session by container.authRepository.session.collectAsStateWithLifecycle()
                val showPicker by container.profileRepository.showPicker.collectAsStateWithLifecycle()

                var update by remember { mutableStateOf<AvailableUpdate?>(null) }
                var dismissed by remember { mutableStateOf(false) }
                var splashVisible by remember { mutableStateOf(true) }
                var mode by remember { mutableStateOf<AppMode?>(null) }

                // Pick the session again after a sign-in change or a profile switch.
                LaunchedEffect(session, showPicker) {
                    if (session == null || showPicker) mode = null
                }

                LaunchedEffect(Unit) {
                    update = container.updateRepository.check(BuildConfig.VERSION_CODE)
                }
                LaunchedEffect(Unit) {
                    delay(2_100)
                    splashVisible = false
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    when {
                        session == null -> AuthScreen()
                        showPicker -> ProfilePickerScreen()
                        mode == null -> ModeChoiceScreen(onSelect = { mode = it })
                        mode == AppMode.STORAGE -> LocalStorageScreen(onSwitchMode = { mode = null })
                        mode == AppMode.YOUTUBE -> YouTubeScreen(onSwitchMode = { mode = null })
                        else -> AtlasNavHost(onSwitchSession = { mode = null })
                    }

                    AnimatedVisibility(
                        visible = splashVisible,
                        exit = fadeOut(tween(420)),
                    ) {
                        SplashScreen()
                    }
                }

                update?.takeIf { it.required || !dismissed }?.let { available ->
                    UpdateDialog(
                        update = available,
                        onDismiss = { dismissed = true },
                    )
                }
            }
        }
    }
}
