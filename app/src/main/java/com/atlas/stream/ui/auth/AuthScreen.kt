package com.atlas.stream.ui.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlas.stream.R
import com.atlas.stream.data.auth.SignUpOutcome
import com.atlas.stream.ui.components.GlassPanel
import com.atlas.stream.ui.components.ObsidianBackground
import com.atlas.stream.ui.components.PrimaryPillButton
import com.atlas.stream.ui.rememberContainer
import com.atlas.stream.ui.theme.Champagne
import com.atlas.stream.ui.theme.EditorialSerif
import com.atlas.stream.ui.theme.Ivory
import com.atlas.stream.ui.theme.ObsidianRaised
import com.atlas.stream.ui.theme.TextSecondary
import kotlinx.coroutines.launch

/** Email sign-in / sign-up gate. Shown until the user has a session. */
@Composable
fun AuthScreen() {
    val container = rememberContainer()
    val scope = rememberCoroutineScope()
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var creating by rememberSaveable { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    fun submit() {
        if (loading) return
        val cleanEmail = email.trim()
        when {
            !cleanEmail.contains("@") || cleanEmail.length < 5 -> error = "Enter a valid email address."
            password.length < 6 -> error = "Password must be at least 6 characters."
            else -> {
                loading = true
                error = null
                notice = null
                scope.launch {
                    if (creating) {
                        container.authRepository.signUp(cleanEmail, password)
                            .onSuccess { outcome ->
                                if (outcome is SignUpOutcome.ConfirmationRequired) {
                                    notice = "Check your email ($cleanEmail) and confirm your account, then sign in."
                                    creating = false
                                    password = ""
                                }
                            }
                            .onFailure { error = it.message ?: "Could not create the account." }
                    } else {
                        container.authRepository.signIn(cleanEmail, password)
                            .onFailure { error = it.message ?: "Could not sign in." }
                    }
                    loading = false
                }
            }
        }
    }

    ObsidianBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(48.dp))

            Box(
                modifier = Modifier
                    .size(112.dp)
                    .clip(CircleShape)
                    .background(ObsidianRaised),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = "Atlas logo",
                    modifier = Modifier.size(100.dp),
                )
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = "ATLAS",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontFamily = EditorialSerif,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 7.sp,
                ),
                color = Ivory,
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = if (creating) "Create your account" else "Welcome back",
                style = MaterialTheme.typography.titleMedium,
                color = Champagne,
            )

            Spacer(Modifier.height(6.dp))

            Text(
                text = "Use your email so your list and watch progress stay with you on every device.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(22.dp))

            GlassPanel(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                fillTopAlpha = 0.66f,
                fillBottomAlpha = 0.5f,
                borderAlpha = 0.16f,
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    OutlinedTextField(
                        value = email,
                        onValueChange = {
                            email = it
                            error = null
                        },
                        label = { Text("Email") },
                        singleLine = true,
                        enabled = !loading,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next,
                        ),
                        colors = authFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Spacer(Modifier.height(10.dp))

                    OutlinedTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            error = null
                        },
                        label = { Text("Password") },
                        singleLine = true,
                        enabled = !loading,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        colors = authFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    error?.let { message ->
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    notice?.let { message ->
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = Champagne,
                        )
                    }

                    Spacer(Modifier.height(18.dp))

                    PrimaryPillButton(
                        text = when {
                            loading -> "Please wait..."
                            creating -> "Create account"
                            else -> "Sign in"
                        },
                        icon = Icons.Rounded.Lock,
                        onClick = { submit() },
                        enabled = !loading,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 14.dp),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = if (creating) {
                    "Already have an account? Sign in"
                } else {
                    "New to Atlas? Create an account"
                },
                style = MaterialTheme.typography.labelLarge,
                color = Champagne,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(enabled = !loading) {
                        creating = !creating
                        error = null
                        notice = null
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )

            Spacer(Modifier.height(36.dp))
        }
    }
}

@Composable
private fun authFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Ivory,
    unfocusedTextColor = Ivory,
    disabledTextColor = TextSecondary,
    focusedBorderColor = Champagne,
    unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
    focusedLabelColor = Champagne,
    unfocusedLabelColor = TextSecondary,
    cursorColor = Champagne,
)
