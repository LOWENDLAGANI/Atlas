package com.atlas.stream.data.remote

import com.atlas.stream.data.local.HistoryEntity
import com.atlas.stream.data.local.WatchlistEntity
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

/** Rows of `public.watchlist`. Field names match the table columns. */
@Serializable
data class WatchlistRow(
    @SerialName("user_id") val userId: String,
    @SerialName("item_id") val itemId: String,
    val title: String = "",
    val category: String = "",
    val genres: String = "",
    @SerialName("poster_url") val posterUrl: String? = null,
    @SerialName("backdrop_url") val backdropUrl: String? = null,
    @SerialName("added_at") val addedAt: Long = 0L,
) {
    fun toEntity(): WatchlistEntity = WatchlistEntity(
        itemId = itemId,
        title = title,
        category = category,
        genres = genres,
        posterUrl = posterUrl,
        backdropUrl = backdropUrl,
        addedAt = addedAt,
    )
}

/** Rows of `public.history`. Field names match the table columns. */
@Serializable
data class HistoryRow(
    @SerialName("user_id") val userId: String,
    @SerialName("item_id") val itemId: String,
    @SerialName("episode_id") val episodeId: String = "",
    val title: String = "",
    val subtitle: String? = null,
    @SerialName("poster_url") val posterUrl: String? = null,
    @SerialName("backdrop_url") val backdropUrl: String? = null,
    val category: String = "",
    @SerialName("position_ms") val positionMs: Long = 0L,
    @SerialName("duration_ms") val durationMs: Long = 0L,
    @SerialName("updated_at") val updatedAt: Long = 0L,
) {
    fun toEntity(): HistoryEntity = HistoryEntity(
        key = "$itemId|$episodeId",
        itemId = itemId,
        episodeId = episodeId.takeIf { it.isNotEmpty() },
        title = title,
        subtitle = subtitle,
        posterUrl = posterUrl,
        backdropUrl = backdropUrl,
        category = category,
        positionMs = positionMs,
        durationMs = durationMs,
        updatedAt = updatedAt,
    )
}

/**
 * Supabase PostgREST endpoints for the user library. The caller passes the user's
 * access token; the `apikey` header is added by an interceptor. RLS keeps every
 * user to their own rows.
 */
interface LibraryApi {
    @GET("rest/v1/watchlist?select=*&order=added_at.desc")
    suspend fun watchlist(@Header("Authorization") bearer: String): List<WatchlistRow>

    @GET("rest/v1/history?select=*&order=updated_at.desc&limit=100")
    suspend fun history(@Header("Authorization") bearer: String): List<HistoryRow>

    @POST("rest/v1/watchlist")
    @Headers("Prefer: resolution=merge-duplicates,return=minimal")
    suspend fun upsertWatchlist(@Header("Authorization") bearer: String, @Body row: WatchlistRow)

    @DELETE("rest/v1/watchlist")
    suspend fun deleteWatchlist(
        @Header("Authorization") bearer: String,
        @Query("item_id") itemIdFilter: String,
    )

    @POST("rest/v1/history?on_conflict=user_id,item_id,episode_id")
    @Headers("Prefer: resolution=merge-duplicates,return=minimal")
    suspend fun upsertHistory(@Header("Authorization") bearer: String, @Body row: HistoryRow)

    @DELETE("rest/v1/history")
    suspend fun deleteHistory(
        @Header("Authorization") bearer: String,
        @Query("item_id") itemIdFilter: String,
        @Query("episode_id") episodeIdFilter: String,
    )

    @DELETE("rest/v1/history")
    suspend fun clearHistory(
        @Header("Authorization") bearer: String,
        @Query("updated_at") updatedAtFilter: String,
    )

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
            encodeDefaults = true
        }

        fun create(supabaseUrl: String, anonKey: String): LibraryApi {
            val client = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .addInterceptor { chain ->
                    val request = chain.request().newBuilder()
                        .header("apikey", anonKey)
                        .build()
                    chain.proceed(request)
                }
                .build()
            return Retrofit.Builder()
                .baseUrl(if (supabaseUrl.isBlank()) "https://atlas.invalid/" else "$supabaseUrl/")
                .client(client)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(LibraryApi::class.java)
        }
    }
}
