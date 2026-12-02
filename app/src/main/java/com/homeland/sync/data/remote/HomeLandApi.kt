package com.homeland.sync.data.remote

import com.homeland.sync.BuildConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

@Serializable
data class InitUploadRequest(
    val fileName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val sha256: String,
    val totalChunks: Int,
    val uploader: String,
)

@Serializable
data class InitUploadResponse(
    val uploadId: String,
    val uploadedChunks: List<Int> = emptyList(),
    val alreadyExists: Boolean = false,
)

@Serializable
data class ChunkUploadResponse(
    val received: Boolean,
    val uploadedChunks: List<Int> = emptyList(),
)

@Serializable
data class CompleteUploadRequest(val sha256: String, val totalChunks: Int)

@Serializable
data class CompleteUploadResponse(val mediaId: String, val success: Boolean)

@Serializable
data class RemoteUploadStatusResponse(
    val uploadId: String,
    val completed: Boolean,
    val uploadedChunks: List<Int> = emptyList(),
)

@Serializable
data class Sha256CheckResponse(
    val exists: Boolean = false,
    val mediaId: String? = null,
)

interface HomeLandApi {
    @GET("api/v1/uploads/check")
    suspend fun checkSha256(@Query("sha256") sha256: String): Sha256CheckResponse

    @POST("api/v1/uploads")
    suspend fun initialize(@Body request: InitUploadRequest): InitUploadResponse

    @PUT("api/v1/uploads/{uploadId}/chunks/{chunkIndex}")
    suspend fun uploadChunk(
        @Path("uploadId") uploadId: String,
        @Path("chunkIndex") chunkIndex: Int,
        @Header("X-Chunk-SHA256") chunkSha256: String,
        @Body chunk: RequestBody,
    ): ChunkUploadResponse

    @POST("api/v1/uploads/{uploadId}/complete")
    suspend fun complete(
        @Path("uploadId") uploadId: String,
        @Body request: CompleteUploadRequest,
    ): CompleteUploadResponse

    @GET("api/v1/uploads/{uploadId}")
    suspend fun status(@Path("uploadId") uploadId: String): RemoteUploadStatusResponse
}

object HomeLandApiFactory {
    fun create(baseUrl: String): HomeLandApi {
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .addInterceptor(logging)
            .build()
        val json = Json { ignoreUnknownKeys = true }
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(HomeLandApi::class.java)
    }
}
