package com.atlas.stream.data.remote

import com.atlas.stream.data.model.Catalog
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Url
import java.util.concurrent.TimeUnit

/** Single catalog endpoint. The full URL is passed per call, so any feed URL works. */
interface CatalogApi {
    @GET
    suspend fun getCatalog(@Url url: String): Catalog

    companion object {
        val json: Json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

        fun create(): CatalogApi {
            val client = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .addInterceptor(
                    HttpLoggingInterceptor().apply {
                        level = HttpLoggingInterceptor.Level.BASIC
                    },
                )
                .build()

            return Retrofit.Builder()
                // Only a placeholder: every request passes its own absolute URL through @Url.
                .baseUrl("https://atlas.invalid/")
                .client(client)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(CatalogApi::class.java)
        }
    }
}
