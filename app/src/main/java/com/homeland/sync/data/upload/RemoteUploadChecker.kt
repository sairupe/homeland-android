package com.homeland.sync.data.upload

import android.util.Log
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
import kotlinx.coroutines.withTimeoutOrNull
import retrofit2.HttpException

sealed interface RemoteUploadState {
    data object Checking : RemoteUploadState
    data class Uploaded(val mediaId: String?) : RemoteUploadState
    data object NotUploaded : RemoteUploadState
    data class Failed(
        val message: String,
        val remoteUnavailable: Boolean = false,
    ) : RemoteUploadState
}

private data class CachedRemoteStatus(
    val exists: Boolean,
    val mediaId: String?,
)

class RemoteUploadChecker(
    private val mediaHashRepository: MediaHashRepository,
    private val settingsRepository: SettingsRepository,
) {
    private val semaphore = Semaphore(MAX_CONCURRENT_CHECKS)
    private val apiCacheLock = Mutex()
    private val unavailableLock = Mutex()
    private val remoteStatusLock = Mutex()
    private val remoteStatusCache = mutableMapOf<String, CachedRemoteStatus>()
    private var cachedEndpoint: String? = null
    private var cachedApi: HomeLandApi? = null
    private var unavailableEndpoint: String? = null
    private var unavailableUntilMillis: Long = 0L
    private var unavailableMessage: String? = null

    suspend fun check(
        media: LocalMedia,
        forceRefresh: Boolean = false,
    ): RemoteUploadState = withContext(Dispatchers.IO) {
        semaphore.withPermit {
            val endpoint = try {
                currentEndpoint()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                return@withPermit RemoteUploadState.Failed(
                    message = error.message ?: "服务端地址无效",
                    remoteUnavailable = true,
                )
            }

            if (!forceRefresh) {
                val cooldownMessage = unavailableLock.withLock {
                    if (
                        endpoint == unavailableEndpoint &&
                        System.currentTimeMillis() < unavailableUntilMillis
                    ) {
                        unavailableMessage
                    } else {
                        null
                    }
                }
                if (cooldownMessage != null) {
                    return@withPermit RemoteUploadState.Failed(
                        message = cooldownMessage,
                        remoteUnavailable = true,
                    )
                }
            }

            val sha256 = try {
                mediaHashRepository.sha256For(media)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                return@withPermit RemoteUploadState.Failed(error.message ?: "SHA-256 计算失败")
            }

            if (!forceRefresh) {
                val cached = findCachedRemoteStatus(endpoint, sha256)
                if (cached != null) {
                    return@withPermit if (cached.exists) {
                        RemoteUploadState.Uploaded(cached.mediaId)
                    } else {
                        RemoteUploadState.NotUploaded
                    }
                }
            }

            val api = try {
                apiForEndpoint(endpoint)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                return@withPermit RemoteUploadState.Failed(
                    message = error.message ?: "服务端地址无效",
                    remoteUnavailable = true,
                )
            }

            try {
                val response = withTimeoutOrNull(CHECK_TIMEOUT_MILLIS) {
                    api.checkSha256(sha256)
                }
                if (response == null) {
                    markUnavailable(endpoint, "请求超时")
                    return@withPermit RemoteUploadState.Failed(
                        message = "请求超时",
                        remoteUnavailable = true,
                    )
                }
                saveCachedRemoteStatus(
                    endpoint = endpoint,
                    sha256 = sha256,
                    exists = response.exists,
                    mediaId = response.mediaId,
                )
                clearUnavailable(endpoint)
                if (response.exists) {
                    RemoteUploadState.Uploaded(response.mediaId)
                } else {
                    RemoteUploadState.NotUploaded
                }
            } catch (error: HttpException) {
                if (error.code() == 404) {
                    saveCachedRemoteStatus(
                        endpoint = endpoint,
                        sha256 = sha256,
                        exists = false,
                        mediaId = null,
                    )
                    clearUnavailable(endpoint)
                    RemoteUploadState.NotUploaded
                } else {
                    Log.w(TAG, "SHA-256 查询失败：HTTP ${error.code()}", error)
                    markUnavailable(endpoint, "查询失败：HTTP ${error.code()}")
                    RemoteUploadState.Failed(
                        message = "查询失败：HTTP ${error.code()}",
                        remoteUnavailable = true,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: IOException) {
                Log.w(TAG, "SHA-256 查询网络异常", error)
                markUnavailable(endpoint, "无法连接服务端")
                RemoteUploadState.Failed(
                    message = "无法连接服务端",
                    remoteUnavailable = true,
                )
            }
        }
    }

    private suspend fun findCachedRemoteStatus(
        endpoint: String,
        sha256: String,
    ): CachedRemoteStatus? = remoteStatusLock.withLock {
        remoteStatusCache[remoteStatusKey(endpoint, sha256)]
    }

    private suspend fun saveCachedRemoteStatus(
        endpoint: String,
        sha256: String,
        exists: Boolean,
        mediaId: String?,
    ) {
        remoteStatusLock.withLock {
            remoteStatusCache[remoteStatusKey(endpoint, sha256)] = CachedRemoteStatus(
                exists = exists,
                mediaId = mediaId,
            )
        }
    }

    private fun remoteStatusKey(endpoint: String, sha256: String): String = "$endpoint|$sha256"

    private suspend fun markUnavailable(endpoint: String, message: String) {
        unavailableLock.withLock {
            unavailableEndpoint = endpoint
            unavailableUntilMillis = System.currentTimeMillis() + FAILURE_COOLDOWN_MILLIS
            unavailableMessage = message
        }
    }

    private suspend fun clearUnavailable(endpoint: String) {
        unavailableLock.withLock {
            if (endpoint == unavailableEndpoint) {
                unavailableEndpoint = null
                unavailableUntilMillis = 0L
                unavailableMessage = null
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
        const val MAX_CONCURRENT_CHECKS = 8
        const val CHECK_TIMEOUT_MILLIS = 10_000L
        const val FAILURE_COOLDOWN_MILLIS = 30_000L
    }
}
