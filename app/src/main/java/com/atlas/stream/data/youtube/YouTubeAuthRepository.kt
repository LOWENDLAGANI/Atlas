package com.atlas.stream.data.youtube

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.atlas.stream.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/**
 * Google OAuth 2.0 for the YouTube Data API.
 *
 * Uses the installed-app flow with PKCE: the system browser signs in and the result comes
 * back to a short-lived local server on 127.0.0.1. Tokens are kept in private SharedPreferences.
 * Client ID and secret come from the desktop ("installed") OAuth client in Google Cloud.
 */
class YouTubeAuthRepository(private val context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("atlas_youtube_auth", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    val isConfigured: Boolean
        get() = BuildConfig.GOOGLE_CLIENT_ID.isNotBlank() && BuildConfig.GOOGLE_CLIENT_SECRET.isNotBlank()

    fun hasStoredSession(): Boolean = !prefs.getString(KEY_REFRESH, null).isNullOrBlank()

    fun accountName(): String? = prefs.getString(KEY_NAME, null)?.takeIf { it.isNotBlank() }

    fun saveAccountName(name: String) {
        prefs.edit().putString(KEY_NAME, name).apply()
    }

    fun signOut() {
        prefs.edit().clear().apply()
    }

    /** Opens the browser for sign-in and waits for the redirect, then stores the tokens. */
    suspend fun signIn(): Unit = withContext(Dispatchers.IO) {
        check(isConfigured) {
            "Google Sign-In is not set up. Set atlas.googleClientId and atlas.googleClientSecret in gradle.properties."
        }
        val state = randomToken(24)
        val verifier = randomToken(64)
        val challenge = sha256Base64Url(verifier)

        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = SIGN_IN_TIMEOUT_MS
            val port = server.localPort
            val redirectUri = "http://127.0.0.1:$port/"
            val authUrl = Uri.Builder()
                .scheme("https")
                .authority("accounts.google.com")
                .appendPath("o")
                .appendPath("oauth2")
                .appendPath("v2")
                .appendPath("auth")
                .appendQueryParameter("client_id", BuildConfig.GOOGLE_CLIENT_ID)
                .appendQueryParameter("redirect_uri", redirectUri)
                .appendQueryParameter("response_type", "code")
                .appendQueryParameter("scope", SCOPE)
                .appendQueryParameter("code_challenge", challenge)
                .appendQueryParameter("code_challenge_method", "S256")
                .appendQueryParameter("access_type", "offline")
                .appendQueryParameter("prompt", "consent")
                .appendQueryParameter("state", state)
                .build()
                .toString()
            appContext.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )

            server.accept().use { socket ->
                socket.soTimeout = 10_000
                val requestLine = socket.getInputStream().bufferedReader().readLine().orEmpty()
                val path = requestLine.split(" ").getOrNull(1).orEmpty()
                val callback = Uri.parse("http://127.0.0.1$path")
                val page = "<html><body style=\"font-family:sans-serif;background:#141414;color:#e7c78e;\">" +
                    "<h3>Atlas: sign-in complete</h3><p style=\"color:#cccccc\">You can close this tab and return to Atlas.</p></body></html>"
                val bytes = page.toByteArray()
                socket.getOutputStream().apply {
                    write(
                        ("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                            "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray(),
                    )
                    write(bytes)
                    flush()
                }

                val error = callback.getQueryParameter("error")
                if (!error.isNullOrBlank()) {
                    error("Google sign-in was cancelled or refused ($error).")
                }
                val code = callback.getQueryParameter("code")
                if (code.isNullOrBlank() || callback.getQueryParameter("state") != state) {
                    error("Google sign-in returned an invalid response.")
                }
                exchangeCode(code, verifier, redirectUri)
            }
        }
    }

    /** Current access token, refreshed when it is missing or near expiry. Null = signed out. */
    suspend fun accessToken(): String? = withContext(Dispatchers.IO) {
        val access = prefs.getString(KEY_ACCESS, null)
        val expiresAt = prefs.getLong(KEY_EXPIRES, 0L)
        if (!access.isNullOrBlank() && expiresAt > System.currentTimeMillis() + 30_000L) return@withContext access
        refreshToken()
    }

    private fun exchangeCode(code: String, verifier: String, redirectUri: String) {
        val body = FormBody.Builder()
            .add("code", code)
            .add("client_id", BuildConfig.GOOGLE_CLIENT_ID)
            .add("client_secret", BuildConfig.GOOGLE_CLIENT_SECRET)
            .add("redirect_uri", redirectUri)
            .add("grant_type", "authorization_code")
            .add("code_verifier", verifier)
            .build()
        val request = Request.Builder()
            .url("https://oauth2.googleapis.com/token")
            .post(body)
            .build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = runCatching {
                    json.parseToJsonElement(text).jsonObject["error_description"]?.jsonPrimitive?.contentOrNull
                }.getOrNull()
                error(message ?: "Google sign-in failed (${response.code}).")
            }
            saveTokens(json.parseToJsonElement(text).jsonObject, keepOldRefresh = false)
        }
    }

    private fun refreshToken(): String? {
        val refresh = prefs.getString(KEY_REFRESH, null)?.takeIf { it.isNotBlank() } ?: return null
        val body = FormBody.Builder()
            .add("client_id", BuildConfig.GOOGLE_CLIENT_ID)
            .add("client_secret", BuildConfig.GOOGLE_CLIENT_SECRET)
            .add("refresh_token", refresh)
            .add("grant_type", "refresh_token")
            .build()
        val request = Request.Builder()
            .url("https://oauth2.googleapis.com/token")
            .post(body)
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    if (response.code == 400 || response.code == 401) signOut()
                    Log.w(TAG, "Token refresh failed (${response.code})")
                    return null
                }
                val obj = json.parseToJsonElement(text).jsonObject
                saveTokens(obj, keepOldRefresh = true)
                obj["access_token"]?.jsonPrimitive?.contentOrNull
            }
        } catch (error: Exception) {
            Log.w(TAG, "Token refresh error", error)
            null
        }
    }

    private fun saveTokens(obj: JsonObject, keepOldRefresh: Boolean) {
        val access = obj["access_token"]?.jsonPrimitive?.contentOrNull ?: return
        val expiresIn = obj["expires_in"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 3600L
        val refresh = obj["refresh_token"]?.jsonPrimitive?.contentOrNull
            ?: if (keepOldRefresh) prefs.getString(KEY_REFRESH, null) else null
        prefs.edit()
            .putString(KEY_ACCESS, access)
            .putString(KEY_REFRESH, refresh)
            .putLong(KEY_EXPIRES, System.currentTimeMillis() + expiresIn * 1000L)
            .apply()
    }

    private fun randomToken(bytes: Int): String {
        val buffer = ByteArray(bytes)
        SecureRandom().nextBytes(buffer)
        return Base64.encodeToString(buffer, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun sha256Base64Url(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private companion object {
        const val TAG = "YouTubeAuth"
        const val SCOPE = "https://www.googleapis.com/auth/youtube.readonly"
        const val SIGN_IN_TIMEOUT_MS = 300_000
        const val KEY_ACCESS = "access_token"
        const val KEY_REFRESH = "refresh_token"
        const val KEY_EXPIRES = "expires_at"
        const val KEY_NAME = "account_name"
    }
}
