package com.atlas.stream.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import kotlinx.serialization.json.JsonNull
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Url
import java.util.concurrent.TimeUnit

/** Admin panel models. Field names match the `admin` edge function JSON. */
@Serializable
data class AdminSourceRow(
    val id: Long = 0L,
    val itemId: String? = null,
    val episodeId: String? = null,
    val url: String = "",
    val format: String = "AUTO",
    val hostedOnServer: Boolean = false,
    val label: String? = null,
    val sortOrder: Int = 0,
)

@Serializable
data class AdminEpisodeRow(
    val id: String = "",
    val itemId: String = "",
    val title: String = "",
    val season: Int = 1,
    val number: Int = 1,
    val synopsis: String = "",
    val durationMinutes: Int? = null,
    val introStartMs: Long? = null,
    val introEndMs: Long? = null,
    val thumbnailUrl: String? = null,
    val sources: List<AdminSourceRow> = emptyList(),
)

@Serializable
data class AdminItemRow(
    val id: String = "",
    val title: String = "",
    val category: String = "MOVIE",
    val genres: List<String> = emptyList(),
    val synopsis: String = "",
    val tagline: String? = null,
    val year: Int? = null,
    val rating: Double? = null,
    val durationMinutes: Int? = null,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val featured: Boolean = false,
    val trailerUrl: String? = null,
    val introStartMs: Long? = null,
    val introEndMs: Long? = null,
    val sortOrder: Int = 0,
    val sources: List<AdminSourceRow> = emptyList(),
    val episodes: List<AdminEpisodeRow> = emptyList(),
) {
    val isEpisodic: Boolean get() = category == "ANIME" || category == "SERIES"
}

@Serializable
private data class AdminItemList(val items: List<AdminItemRow> = emptyList())

@Serializable
data class AdminUpdateConfig(
    val latestVersionCode: Int = 1,
    val latestVersionName: String = "1.0.0",
    val updateUrl: String = "",
    val notes: String = "",
    val required: Boolean = false,
)

@Serializable
data class AdminRequest(
    val action: String,
    val payload: JsonObject = JsonObject(emptyMap()),
)

@Serializable
data class AdminResponse(
    val ok: Boolean = false,
    val error: String? = null,
    val data: JsonElement? = null,
)

interface AdminApi {
    @POST
    suspend fun call(
        @Url url: String,
        @Header("x-admin-password") password: String,
        @Body body: AdminRequest,
    ): AdminResponse

    companion object {
        fun create(): AdminApi {
            val client = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
            return Retrofit.Builder()
                .baseUrl("https://atlas.invalid/")
                .client(client)
                .addConverterFactory(CatalogApi.json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(AdminApi::class.java)
        }
    }
}

/** Thin client over the `admin` edge function. Every call carries the admin password. */
class AdminClient(
    private val api: AdminApi,
    private val endpoint: String,
) {
    private val json = CatalogApi.json

    private suspend fun raw(
        password: String,
        action: String,
        payload: JsonObject = JsonObject(emptyMap()),
    ): AdminResponse {
        check(endpoint.isNotBlank()) { "Admin endpoint is not configured" }
        return withContext(Dispatchers.IO) { api.call(endpoint, password, AdminRequest(action, payload)) }
    }

    private fun errorMessage(response: AdminResponse): String =
        response.error?.takeIf { it.isNotBlank() } ?: "The server rejected the request"

    private suspend fun requireOk(
        password: String,
        action: String,
        payload: JsonObject = JsonObject(emptyMap()),
    ): AdminResponse {
        val response = raw(password, action, payload)
        if (!response.ok) throw IllegalStateException(errorMessage(response))
        return response
    }

    suspend fun verifyPassword(password: String): Result<Unit> = runCatching {
        requireOk(password, "verify_password")
    }

    suspend fun changePassword(currentPassword: String, newPassword: String): Result<Unit> = runCatching {
        val payload = buildJsonObject { put("newPassword", JsonPrimitive(newPassword)) }
        requireOk(currentPassword, "change_password", payload)
    }

    suspend fun listItems(password: String): Result<List<AdminItemRow>> = runCatching {
        val response = requireOk(password, "list_items")
        val data = response.data?.takeIf { it !is JsonNull }?.jsonObject
            ?: throw IllegalStateException("The server returned no data")
        json.decodeFromJsonElement<AdminItemList>(data).items
    }

    suspend fun saveItem(password: String, item: AdminItemRow): Result<Unit> = runCatching {
        val payload = json.encodeToJsonElement(item.copy(sources = emptyList(), episodes = emptyList())).jsonObject
        requireOk(password, "save_item", payload)
    }

    suspend fun deleteItem(password: String, id: String): Result<Unit> = runCatching {
        requireOk(password, "delete_item", buildJsonObject { put("id", JsonPrimitive(id)) })
    }

    suspend fun saveEpisode(password: String, episode: AdminEpisodeRow): Result<Unit> = runCatching {
        val payload = json.encodeToJsonElement(episode.copy(sources = emptyList())).jsonObject
        requireOk(password, "save_episode", payload)
    }

    suspend fun deleteEpisode(password: String, id: String): Result<Unit> = runCatching {
        requireOk(password, "delete_episode", buildJsonObject { put("id", JsonPrimitive(id)) })
    }

    suspend fun saveSource(password: String, source: AdminSourceRow): Result<Unit> = runCatching {
        val payload = json.encodeToJsonElement(source).jsonObject
        requireOk(password, "save_source", payload)
    }

    suspend fun deleteSource(password: String, id: Long): Result<Unit> = runCatching {
        requireOk(password, "delete_source", buildJsonObject { put("id", JsonPrimitive(id)) })
    }

    suspend fun getUpdateConfig(password: String): Result<AdminUpdateConfig> = runCatching {
        val response = requireOk(password, "get_update_config")
        val data = response.data?.takeIf { it !is JsonNull }?.jsonObject
            ?: throw IllegalStateException("The server returned no data")
        json.decodeFromJsonElement<AdminUpdateConfig>(data)
    }

    suspend fun saveUpdateConfig(password: String, config: AdminUpdateConfig): Result<Unit> = runCatching {
        val payload = json.encodeToJsonElement(config).jsonObject
        requireOk(password, "save_update_config", payload)
    }
}
