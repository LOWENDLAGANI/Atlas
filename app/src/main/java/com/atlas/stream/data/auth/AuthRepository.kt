package com.atlas.stream.data.auth

import android.content.Context
import com.atlas.stream.data.remote.CatalogApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import retrofit2.HttpException

@Serializable
data class AuthSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
    val userId: String,
    val email: String? = null,
)

sealed class SignUpOutcome {
    data object SignedIn : SignUpOutcome()
    data object ConfirmationRequired : SignUpOutcome()
}

class SessionStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("atlas_session", Context.MODE_PRIVATE)

    fun load(): AuthSession? {
        val access = prefs.getString("access_token", null) ?: return null
        val refresh = prefs.getString("refresh_token", null) ?: return null
        val userId = prefs.getString("user_id", null) ?: return null
        return AuthSession(
            accessToken = access,
            refreshToken = refresh,
            expiresAt = prefs.getLong("expires_at", 0L),
            userId = userId,
            email = prefs.getString("email", null),
        )
    }

    fun save(session: AuthSession) {
        prefs.edit()
            .putString("access_token", session.accessToken)
            .putString("refresh_token", session.refreshToken)
            .putLong("expires_at", session.expiresAt)
            .putString("user_id", session.userId)
            .putString("email", session.email)
            .apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }
}

/** Email + password accounts through Supabase Auth. Keeps the session between app starts. */
class AuthRepository(
    private val api: AuthApi,
    private val store: SessionStore,
    private val supabaseUrl: String,
    private val anonKey: String,
) {
    private val _session = MutableStateFlow(store.load())
    val session: StateFlow<AuthSession?> = _session.asStateFlow()
    private val mutex = Mutex()

    private fun checkConfigured() {
        check(supabaseUrl.isNotBlank() && anonKey.isNotBlank()) {
            "The account server is not configured (atlas.supabaseAnonKey)."
        }
    }

    suspend fun signIn(email: String, password: String): Result<Unit> = runCatching {
        checkConfigured()
        val raw = call { api.signIn(anonKey, EmailPasswordRequest(email.trim(), password)) }
        val session = parseSession(raw)
            ?: throw IllegalStateException("Could not sign in. Try again.")
        store.save(session)
        _session.value = session
    }

    suspend fun signUp(email: String, password: String): Result<SignUpOutcome> = runCatching {
        checkConfigured()
        val raw = call { api.signUp(anonKey, EmailPasswordRequest(email.trim(), password)) }
        val session = parseSession(raw)
        if (session != null) {
            store.save(session)
            _session.value = session
            SignUpOutcome.SignedIn
        } else {
            SignUpOutcome.ConfirmationRequired
        }
    }

    suspend fun signOut() {
        val current = _session.value
        if (current != null) {
            runCatching { api.signOut(anonKey, "Bearer ${current.accessToken}") }
        }
        store.clear()
        _session.value = null
    }

    /** Returns a token that is valid for at least the next minute, refreshing it if needed. */
    suspend fun validAccessToken(): String? = mutex.withLock {
        val session = _session.value ?: return null
        if (session.expiresAt > System.currentTimeMillis() + 60_000L) return session.accessToken
        refreshLocked(session)?.accessToken
    }

    suspend fun forceRefresh(): String? = mutex.withLock {
        val session = _session.value ?: return null
        refreshLocked(session)?.accessToken
    }

    private suspend fun refreshLocked(session: AuthSession): AuthSession? {
        return try {
            val raw = api.refresh(anonKey, RefreshTokenRequest(session.refreshToken))
            val refreshed = parseSession(raw, fallbackEmail = session.email)
            if (refreshed != null) {
                store.save(refreshed)
                _session.value = refreshed
                refreshed
            } else {
                null
            }
        } catch (e: HttpException) {
            if (e.code() == 400 || e.code() == 401) {
                // Refresh token is no longer valid: sign the user out.
                store.clear()
                _session.value = null
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun <T> call(block: suspend () -> T): T {
        try {
            return block()
        } catch (e: HttpException) {
            throw IllegalStateException(friendlyError(e), e)
        }
    }

    private fun parseSession(raw: kotlinx.serialization.json.JsonElement, fallbackEmail: String? = null): AuthSession? {
        val obj = runCatching { raw.jsonObject }.getOrNull() ?: return null
        val access = obj.stringOrNull("access_token") ?: return null
        val refresh = obj.stringOrNull("refresh_token") ?: return null
        val user = obj["user"]?.let { runCatching { it.jsonObject }.getOrNull() }
        val userId = user?.stringOrNull("id") ?: obj.stringOrNull("id") ?: return null
        val email = user?.stringOrNull("email") ?: obj.stringOrNull("email") ?: fallbackEmail
        val expiresIn = obj["expires_in"]?.let { runCatching { it.jsonPrimitive.longOrNull }.getOrNull() } ?: 3600L
        return AuthSession(
            accessToken = access,
            refreshToken = refresh,
            expiresAt = System.currentTimeMillis() + expiresIn * 1000L - 30_000L,
            userId = userId,
            email = email,
        )
    }

    private fun friendlyError(e: HttpException): String {
        val raw = runCatching { e.response()?.errorBody()?.string() }.getOrNull().orEmpty()
        val message = runCatching {
            val obj: JsonObject = CatalogApi.json.parseToJsonElement(raw).jsonObject
            listOf("msg", "error_description", "error", "message")
                .firstNotNullOfOrNull { key -> obj[key]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() } }
        }.getOrNull().orEmpty()
        return when {
            message.contains("Invalid login credentials", ignoreCase = true) -> "Wrong email or password."
            message.contains("already registered", ignoreCase = true) ->
                "This email already has an account. Sign in instead."
            message.contains("Email not confirmed", ignoreCase = true) ->
                "Confirm your email first. Check your inbox."
            message.contains("Unable to validate email", ignoreCase = true) ||
                message.contains("invalid format", ignoreCase = true) -> "Enter a valid email address."
            message.contains("Password should be", ignoreCase = true) -> "Password must be at least 6 characters."
            message.contains("rate limit", ignoreCase = true) || message.contains("too many", ignoreCase = true) ->
                "Too many tries. Wait a minute and try again."
            message.isNotBlank() -> message
            else -> "Request failed (${e.code()}). Try again."
        }
    }

    private fun JsonObject.stringOrNull(key: String): String? {
        val element = this[key] ?: return null
        return runCatching { element.jsonPrimitive.contentOrNull?.takeIf { it.isNotBlank() } }.getOrNull()
    }
}
