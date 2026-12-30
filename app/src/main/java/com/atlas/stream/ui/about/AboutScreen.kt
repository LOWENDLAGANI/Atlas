package com.atlas.stream.ui.about

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atlas.stream.BuildConfig
import com.atlas.stream.R
import com.atlas.stream.ui.components.EyebrowText
import com.atlas.stream.ui.components.GlassIconButton
import com.atlas.stream.ui.components.GlassPanel
import com.atlas.stream.ui.components.GlassPillButton
import com.atlas.stream.ui.components.ObsidianBackground
import com.atlas.stream.ui.components.PrimaryPillButton
import com.atlas.stream.ui.rememberContainer
import com.atlas.stream.ui.theme.Champagne
import com.atlas.stream.ui.theme.EditorialSerif
import com.atlas.stream.ui.theme.Ink
import com.atlas.stream.ui.theme.Ivory
import com.atlas.stream.ui.theme.ObsidianRaised
import com.atlas.stream.ui.theme.TextSecondary
import com.atlas.stream.ui.theme.TextTertiary
import kotlinx.coroutines.launch

/**
 * Basic about page. The logo opens the admin password prompt after 10 taps.
 * Nothing on the page changes before the 10th tap.
 */
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    onUnlocked: (String) -> Unit,
) {
    val container = rememberContainer()
    val scope = rememberCoroutineScope()
    val session by container.authRepository.session.collectAsStateWithLifecycle()
    var taps by rememberSaveable { mutableIntStateOf(0) }
    var showPasswordPrompt by rememberSaveable { mutableStateOf(false) }

    ObsidianBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(
                    icon = Icons.Rounded.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                    size = 42.dp,
                    iconSize = 20.dp,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(14.dp))

                Box(
                    modifier = Modifier
                        .size(148.dp)
                        .clip(CircleShape)
                        .background(ObsidianRaised)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = "Atlas logo",
                        ) {
                            taps += 1
                            if (taps >= 10) {
                                taps = 0
                                showPasswordPrompt = true
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_launcher_foreground),
                        contentDescription = "Atlas logo",
                        modifier = Modifier.size(132.dp),
                    )
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    text = "ATLAS",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = EditorialSerif,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 7.sp,
                    ),
                    color = Ivory,
                )

                Spacer(Modifier.height(6.dp))

                EyebrowText("Version ${BuildConfig.VERSION_NAME}")

                Spacer(Modifier.height(18.dp))

                Text(
                    text = stringResource(R.string.about_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(22.dp))

                GlassPanel(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    fillTopAlpha = 0.62f,
                    fillBottomAlpha = 0.46f,
                    borderAlpha = 0.16f,
                ) {
                    Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
                        AboutRow(label = "Developer", value = stringResource(R.string.about_developer))
                        AboutRow(label = "Version", value = BuildConfig.VERSION_NAME)
                        AboutRow(label = "Account", value = session?.email ?: "Signed in")
                        AboutRow(label = "Copyright", value = "© 2026 Atlas")
                    }
                }

                Spacer(Modifier.height(16.dp))

                GlassPillButton(
                    text = "Sign out",
                    icon = Icons.Rounded.Logout,
                    onClick = { scope.launch { container.authRepository.signOut() } },
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 13.dp),
                )

                Spacer(Modifier.height(32.dp))
            }
        }
    }

    if (showPasswordPrompt) {
        AdminPasswordDialog(
            onDismiss = { showPasswordPrompt = false },
            onUnlocked = { password ->
                showPasswordPrompt = false
                onUnlocked(password)
            },
        )
    }
}

@Composable
private fun AboutRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = TextTertiary,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = Ivory,
            )
        }
    }
}

@Composable
private fun AdminPasswordDialog(
    onDismiss: () -> Unit,
    onUnlocked: (String) -> Unit,
) {
    val container = rememberContainer()
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }

    fun submit() {
        if (checking) return
        if (password.isBlank()) {
            error = "Enter the password"
            return
        }
        checking = true
        error = null
        scope.launch {
            container.adminClient.verifyPassword(password)
                .onSuccess { onUnlocked(password) }
                .onFailure { error = it.message ?: "Could not check the password" }
            checking = false
        }
    }

    Dialog(onDismissRequest = { if (!checking) onDismiss() }) {
        GlassPanel(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            fillTopAlpha = 0.97f,
            fillBottomAlpha = 0.93f,
            borderAlpha = 0.2f,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Enter password",
                    style = MaterialTheme.typography.titleLarge,
                    color = Ivory,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "This area is for the app owner.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        error = null
                    },
                    label = { Text("Password") },
                    singleLine = true,
                    enabled = !checking,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    isError = error != null,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Ivory,
                        unfocusedTextColor = Ivory,
                        focusedBorderColor = Champagne,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                        focusedLabelColor = Champagne,
                        unfocusedLabelColor = TextSecondary,
                        cursorColor = Champagne,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = error ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PrimaryPillButton(
                        text = if (checking) "Checking..." else "Unlock",
                        icon = Icons.Rounded.Lock,
                        onClick = { submit() },
                        enabled = !checking,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
