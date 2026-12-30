package com.atlas.stream.data.auth

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import kotlinx.serialization.json.JsonElement
import java.util.concurrent.TimeUnit

@Serializable
data class EmailPasswordRequest(val email: String, val password: String)

@Serializable
data class RefreshTokenRequest(@SerialName("refresh_token") val refreshToken: String)

/** GoTrue REST API (Supabase Auth). All calls carry the public anon key. */
interface AuthApi {
    @POST("auth/v1/signup")
    suspend fun signUp(
        @Header("apikey") apikey: String,
        @Body body: EmailPasswordRequest,
    ): JsonElement

    @POST("auth/v1/token?grant_type=password")
    suspend fun signIn(
        @Header("apikey") apikey: String,
        @Body body: EmailPasswordRequest,
    ): JsonElement

    @POST("auth/v1/token?grant_type=refresh_token")
    suspend fun refresh(
        @Header("apikey") apikey: String,
        @Body body: RefreshTokenRequest,
    ): JsonElement

    @POST("auth/v1/logout")
    suspend fun signOut(
        @Header("apikey") apikey: String,
        @Header("Authorization") bearer: String,
    )

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

        fun create(supabaseUrl: String): AuthApi {
            val client = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
            return Retrofit.Builder()
                .baseUrl(if (supabaseUrl.isBlank()) "https://atlas.invalid/" else "$supabaseUrl/")
                .client(client)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(AuthApi::class.java)
        }
    }
}
