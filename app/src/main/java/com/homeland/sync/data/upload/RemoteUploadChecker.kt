package com.homeland.sync.data.upload

import android.util.Log
import com.homeland.sync.data.hash.MediaHashPolicy
import com.homeland.sync.data.hash.MediaHashRepository
import com.homeland.sync.data.media.LocalMedia
import com.homeland.sync.data.remote.HomeLandApi
import com.homeland.sync.data.remote.HomeLandApiFactory
import com.homeland.sync.data.settings.SettingsRepository
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import retrofit2.HttpException

sealed interface RemoteUploadState {
    data object Checking : RemoteUploadState
    data class Uploaded(val mediaId: String?) : RemoteUploadState
    data object NotUploaded : RemoteUploadState
    data class Failed(val message: String) : RemoteUploadState
}

class RemoteUploadChecker(
    private val mediaHashRepository: MediaHashRepository,
    private val settingsRepository: SettingsRepository,
) {
    private val semaphore = Semaphore(MAX_CONCURRENT_CHECKS)
    private val apiCacheLock = Mutex()
    private var cachedEndpoint: String? = null
    private var cachedApi: HomeLandApi? = null

    suspend fun check(media: LocalMedia): RemoteUploadState = withContext(Dispatchers.IO) {
        semaphore.withPermit {
            val sha256 = try {
                mediaHashRepository.sha256For(media)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                return@withPermit RemoteUploadState.Failed(error.message ?: "SHA-256 计算失败")
            }

            val endpoint = try {
                currentEndpoint()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                return@withPermit RemoteUploadState.Failed(error.message ?: "服务端地址无效")
            }

            val cached = mediaHashRepository.findRemoteStatus(endpoint, sha256)
            if (
                cached != null &&
                MediaHashPolicy.isRemoteStatusFresh(cached.checkedAt, System.currentTimeMillis())
            ) {
                return@withPermit if (cached.remoteExists) {
                    RemoteUploadState.Uploaded(cached.mediaId)
                } else {
                    RemoteUploadState.NotUploaded
                }
            }

            val api = try {
                apiForEndpoint(endpoint)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                return@withPermit RemoteUploadState.Failed(error.message ?: "服务端地址无效")
            }

            try {
                val response = api.checkSha256(sha256)
                mediaHashRepository.saveRemoteStatus(
                    endpoint = endpoint,
                    sha256 = sha256,
                    exists = response.exists,
                    mediaId = response.mediaId,
                )
                if (response.exists) {
                    RemoteUploadState.Uploaded(response.mediaId)
                } else {
                    RemoteUploadState.NotUploaded
                }
            } catch (error: HttpException) {
                if (error.code() == 404) {
                    mediaHashRepository.saveRemoteStatus(
                        endpoint = endpoint,
                        sha256 = sha256,
                        exists = false,
                        mediaId = null,
                    )
                    RemoteUploadState.NotUploaded
                } else {
                    Log.w(TAG, "SHA-256 查询失败：HTTP ${error.code()}", error)
                    RemoteUploadState.Failed("查询失败：HTTP ${error.code()}")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: IOException) {
                Log.w(TAG, "SHA-256 查询网络异常", error)
                RemoteUploadState.Failed("无法连接服务端")
            }
        }
    }

    private suspend fun currentEndpoint(): String =
        settingsRepository.settings.first().remoteEndpoint
            .trim()
            .let { if (it.endsWith('/')) it else "$it/" }

    private suspend fun apiForEndpoint(endpoint: String): HomeLandApi {
        return apiCacheLock.withLock {
            if (endpoint == cachedEndpoint) {
                cachedApi?.let { return@withLock it }
            }
            HomeLandApiFactory.create(endpoint).also { api ->
                cachedEndpoint = endpoint
                cachedApi = api
            }
        }
    }

    private companion object {
        const val TAG = "RemoteUploadChecker"
        const val MAX_CONCURRENT_CHECKS = 3
    }
}
