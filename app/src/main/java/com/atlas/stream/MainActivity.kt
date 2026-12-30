package com.atlas.stream

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atlas.stream.data.update.AvailableUpdate
import com.atlas.stream.ui.auth.AuthScreen
import com.atlas.stream.ui.navigation.AtlasNavHost
import com.atlas.stream.ui.rememberContainer
import com.atlas.stream.ui.theme.AtlasTheme
import com.atlas.stream.ui.update.UpdateDialog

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

                var update by remember { mutableStateOf<AvailableUpdate?>(null) }
                var dismissed by remember { mutableStateOf(false) }

                LaunchedEffect(Unit) {
                    update = container.updateRepository.check(BuildConfig.VERSION_CODE)
                }

                if (session == null) {
                    AuthScreen()
                } else {
                    AtlasNavHost()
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
