package com.atlas.stream.ui.admin

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.atlas.stream.data.remote.AdminClient
import com.atlas.stream.data.remote.AdminEpisodeRow
import com.atlas.stream.data.remote.AdminItemRow
import com.atlas.stream.data.remote.AdminSourceRow
import com.atlas.stream.data.remote.AdminUpdateConfig
import kotlinx.coroutines.launch

/** In-memory handoff of the admin password between the About unlock and the admin panel. */
object AdminSession {
    var password: String? = null
}

class AdminViewModel(
    private val client: AdminClient,
    initialPassword: String,
) : ViewModel() {
    var password by mutableStateOf(initialPassword)
        private set
    var items by mutableStateOf<List<AdminItemRow>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf<String?>(null)
        private set
    var updateConfig by mutableStateOf<AdminUpdateConfig?>(null)
        private set

    fun dismissMessages() {
        message = null
        notice = null
    }

    fun reload() {
        viewModelScope.launch { refresh() }
    }

    private suspend fun refresh() {
        loading = true
        client.listItems(password)
            .onSuccess { items = it }
            .onFailure { message = it.message ?: "Could not load the catalog" }
        loading = false
    }

    private fun persist(success: String, block: suspend () -> Result<Unit>) {
        viewModelScope.launch {
            busy = true
            dismissMessages()
            block()
                .onSuccess {
                    notice = success
                    client.listItems(password)
                        .onSuccess { items = it }
                        .onFailure { message = it.message ?: "Could not reload the catalog" }
                }
                .onFailure { message = it.message ?: "Something went wrong" }
            busy = false
        }
    }

    fun saveItem(item: AdminItemRow) {
        val existed = items.any { it.id == item.id }
        persist(if (existed) "Saved \"${item.title}\"" else "Added \"${item.title}\"") {
            client.saveItem(password, item)
        }
    }

    fun deleteItem(item: AdminItemRow) {
        persist("Deleted \"${item.title}\"") { client.deleteItem(password, item.id) }
    }

    fun saveEpisode(episode: AdminEpisodeRow) {
        persist("Saved episode") { client.saveEpisode(password, episode) }
    }

    fun deleteEpisode(episode: AdminEpisodeRow) {
        persist("Deleted episode") { client.deleteEpisode(password, episode.id) }
    }

    fun saveSource(source: AdminSourceRow) {
        persist("Saved source") { client.saveSource(password, source) }
    }

    fun deleteSource(source: AdminSourceRow) {
        persist("Deleted source") { client.deleteSource(password, source.id) }
    }

    fun loadUpdateConfig() {
        viewModelScope.launch {
            dismissMessages()
            busy = true
            client.getUpdateConfig(password)
                .onSuccess { updateConfig = it }
                .onFailure { message = it.message ?: "Could not load update settings" }
            busy = false
        }
    }

    fun saveUpdateConfig(config: AdminUpdateConfig, onDone: () -> Unit) {
        viewModelScope.launch {
            dismissMessages()
            busy = true
            client.saveUpdateConfig(password, config)
                .onSuccess {
                    updateConfig = config
                    notice = "Update settings saved"
                    onDone()
                }
                .onFailure { message = it.message ?: "Could not save update settings" }
            busy = false
        }
    }

    fun changePassword(newPassword: String, onDone: () -> Unit) {
        viewModelScope.launch {
            busy = true
            dismissMessages()
            client.changePassword(password, newPassword)
                .onSuccess {
                    password = newPassword
                    notice = "Password changed"
                    onDone()
                }
                .onFailure { message = it.message ?: "Could not change the password" }
            busy = false
        }
    }
}
