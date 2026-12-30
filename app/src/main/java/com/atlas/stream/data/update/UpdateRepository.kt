package com.atlas.stream.data.update

import com.atlas.stream.data.remote.CatalogApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

/** A newer app version is available. `required` blocks the app until the user updates. */
data class AvailableUpdate(
    val versionCode: Int,
    val versionName: String,
    val url: String,
    val notes: String,
    val required: Boolean,
)

@Serializable
data class AppUpdateRow(
    @SerialName("latest_version_code") val latestVersionCode: Int = 0,
    @SerialName("latest_version_name") val latestVersionName: String = "",
    @SerialName("update_url") val updateUrl: String = "",
    val notes: String = "",
    val required: Boolean = false,
)

interface UpdateApi {
    @GET("rest/v1/app_config")
    suspend fun getConfig(
        @Header("apikey") apikey: String,
        @Query("select") select: String,
        @Query("id") id: String,
        @Query("limit") limit: Int = 1,
    ): List<AppUpdateRow>

    companion object {
        fun create(supabaseUrl: String): UpdateApi {
            val client = OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build()
            return Retrofit.Builder()
                .baseUrl(if (supabaseUrl.isBlank()) "https://atlas.invalid/" else "$supabaseUrl/")
                .client(client)
                .addConverterFactory(CatalogApi.json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(UpdateApi::class.java)
        }
    }
}

/** Reads the update config from Supabase. Errors are ignored: no prompt when offline. */
class UpdateRepository(
    private val api: UpdateApi,
    private val supabaseUrl: String,
    private val anonKey: String,
) {
    suspend fun check(currentVersionCode: Int): AvailableUpdate? {
        if (supabaseUrl.isBlank() || anonKey.isBlank()) return null
        return runCatching {
            withContext(Dispatchers.IO) {
                api.getConfig(
                    apikey = anonKey,
                    select = "latest_version_code,latest_version_name,update_url,notes,required",
                    id = "eq.1",
                ).firstOrNull()
            }
        }.getOrNull()?.let { row ->
            if (row.latestVersionCode > currentVersionCode && row.updateUrl.isNotBlank()) {
                AvailableUpdate(
                    versionCode = row.latestVersionCode,
                    versionName = row.latestVersionName.ifBlank { row.latestVersionCode.toString() },
                    url = row.updateUrl,
                    notes = row.notes,
                    required = row.required,
                )
            } else {
                null
            }
        }
    }
}
