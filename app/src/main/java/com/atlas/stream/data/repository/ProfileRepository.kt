package com.atlas.stream.data.repository

import android.content.Context
import android.util.Log
import com.atlas.stream.data.auth.AuthRepository
import com.atlas.stream.data.remote.LibraryApi
import com.atlas.stream.data.remote.ProfileRow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.util.UUID

/** One viewer profile under the signed-in account. */
data class ViewerProfile(
    val id: String,
    val name: String,
    val color: String,
)

/**
 * Viewer profiles, like the "Who's watching?" step on Netflix.
 * Profiles live in Supabase (`public.profiles`) per account, and the selected profile
 * is remembered on the device. My List, history and progress are scoped per profile.
 */
class ProfileRepository(
    context: Context,
    private val api: LibraryApi,
    private val authRepository: AuthRepository,
) {
    private val prefs = context.applicationContext
        .getSharedPreferences("atlas_profiles", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _profiles = MutableStateFlow<List<ViewerProfile>>(emptyList())
    val profiles: StateFlow<List<ViewerProfile>> = _profiles.asStateFlow()

    private val _current = MutableStateFlow<ViewerProfile?>(null)
    val current: StateFlow<ViewerProfile?> = _current.asStateFlow()

    /** True when the signed-in user must pick a profile before using the app. */
    private val _showPicker = MutableStateFlow(false)
    val showPicker: StateFlow<Boolean> = _showPicker.asStateFlow()

    init {
        scope.launch {
            authRepository.session.collect { session ->
                if (session == null) {
                    _profiles.value = emptyList()
                    _current.value = null
                    _showPicker.value = false
                } else {
                    refresh()
                }
            }
        }
    }

    suspend fun refresh() {
        val session = authRepository.session.value ?: return
        runCatching {
            val rows = authed { token -> api.profiles(token) }
            if (rows.isEmpty()) {
                val created = createProfileRow(session.userId, "Main", COLORS.first())
                authed { token -> api.upsertProfile(token, created) }
                _profiles.value = listOf(created.toProfile())
            } else {
                _profiles.value = rows.map { it.toProfile() }
            }
        }.onFailure { Log.w(TAG, "Profile refresh failed", it) }

        val storedId = prefs.getString(KEY_SELECTED, null)
        val match = _profiles.value.firstOrNull { it.id == storedId }
        if (match != null && _current.value?.id != match.id) {
            _current.value = match
        } else if (_current.value != null && _profiles.value.none { it.id == _current.value?.id }) {
            _current.value = null
        }
        _showPicker.value = _current.value == null
    }

    fun select(profile: ViewerProfile) {
        _current.value = profile
        prefs.edit().putString(KEY_SELECTED, profile.id).apply()
        _showPicker.value = false
    }

    /** Ask for the "Who's watching?" screen again (switch profile). */
    fun requestPicker() {
        _showPicker.value = true
    }

    /** Close the picker without changing the profile. Only works when a profile is active. */
    fun dismissPicker() {
        if (_current.value != null) _showPicker.value = false
    }

    fun addProfile(name: String) {
        val clean = name.trim().take(24)
        if (clean.isEmpty()) return
        val session = authRepository.session.value ?: return
        scope.launch {
            runCatching {
                val color = COLORS[(_profiles.value.size) % COLORS.size]
                val row = createProfileRow(session.userId, clean, color)
                authed { token -> api.upsertProfile(token, row) }
                _profiles.value = _profiles.value + row.toProfile()
                select(row.toProfile())
            }.onFailure { Log.w(TAG, "Profile create failed", it) }
        }
    }

    fun removeProfile(profile: ViewerProfile) {
        if (_profiles.value.size <= 1) return
        scope.launch {
            runCatching {
                authed { token -> api.deleteProfile(token, "eq.${profile.id}") }
                _profiles.value = _profiles.value.filterNot { it.id == profile.id }
                if (_current.value?.id == profile.id) {
                    val next = _profiles.value.firstOrNull()
                    _current.value = next
                    prefs.edit().putString(KEY_SELECTED, next?.id).apply()
                    _showPicker.value = true
                }
            }.onFailure { Log.w(TAG, "Profile delete failed", it) }
        }
    }

    private fun createProfileRow(userId: String, name: String, color: String) = ProfileRow(
        id = UUID.randomUUID().toString(),
        userId = userId,
        name = name,
        color = color,
        createdAt = System.currentTimeMillis(),
    )

    private fun ProfileRow.toProfile() = ViewerProfile(id = id, name = name, color = color)

    private suspend fun <T> authed(block: suspend (token: String) -> T): T {
        val first = authRepository.validAccessToken() ?: throw IllegalStateException("Not signed in")
        return try {
            block("Bearer $first")
        } catch (e: HttpException) {
            if (e.code() == 401) {
                val fresh = authRepository.forceRefresh() ?: throw IllegalStateException("Session expired")
                block("Bearer $fresh")
            } else {
                throw e
            }
        }
    }

    companion object {
        private const val TAG = "ProfileRepository"
        private const val KEY_SELECTED = "selected_profile_id"
        val COLORS = listOf("champagne", "mist", "sage", "coral", "lilac")
    }
}
