package com.homeland.sync.data.hash

import android.os.Build
import android.provider.MediaStore
import com.homeland.sync.core.FileHasher
import com.homeland.sync.data.local.MediaHashDao
import com.homeland.sync.data.local.MediaHashEntity
import com.homeland.sync.data.local.MediaHashState
import com.homeland.sync.data.local.Sha256StatusDao
import com.homeland.sync.data.local.Sha256StatusEntity
import com.homeland.sync.data.media.LocalMedia
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object MediaHashPolicy {
    const val REMOTE_STATUS_TTL_MILLIS = 24L * 60L * 60L * 1_000L

    fun isLocalHashReusable(
        state: MediaHashState,
        sha256: String?,
        cachedSizeBytes: Long,
        cachedDateModifiedMillis: Long,
        sizeBytes: Long,
        dateModifiedMillis: Long,
    ): Boolean = state == MediaHashState.DONE &&
        sha256 != null &&
        cachedSizeBytes == sizeBytes &&
        cachedDateModifiedMillis == dateModifiedMillis

    fun isRemoteStatusFresh(
        checkedAt: Long,
        now: Long,
        ttlMillis: Long = REMOTE_STATUS_TTL_MILLIS,
    ): Boolean = now >= checkedAt && now - checkedAt < ttlMillis
}

class MediaHashRepository(
    private val mediaHashDao: MediaHashDao,
    private val sha256StatusDao: Sha256StatusDao,
    private val hasher: FileHasher,
) {
    private val hashLocks = Array(HASH_LOCK_STRIPES) { Mutex() }

    suspend fun cachedSha256(media: LocalMedia): String? {
        val cached = mediaHashDao.getByMediaKey(media.uri.toString()) ?: return null
        val reusable = MediaHashPolicy.isLocalHashReusable(
            state = cached.hashState,
            sha256 = cached.sha256,
            cachedSizeBytes = cached.sizeBytes,
            cachedDateModifiedMillis = cached.dateModifiedMillis,
            sizeBytes = media.sizeBytes,
            dateModifiedMillis = media.dateModifiedMillis,
        )
        return if (reusable) cached.sha256 else null
    }

    fun observeHashCache(): Flow<List<MediaHashEntity>> = mediaHashDao.observeAll()

    suspend fun sha256For(media: LocalMedia): String {
        cachedSha256(media)?.let { return it }

        val mediaKey = media.uri.toString()
        val lock = hashLocks[stripeFor(mediaKey)]
        return lock.withLock {
            cachedSha256(media)?.let { return@withLock it }

            mediaHashDao.upsert(media.toEntity(MediaHashState.HASHING))
            val sha256 = try {
                hasher.sha256(media.uri)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mediaHashDao.markFailed(mediaKey, error.message ?: "SHA-256 计算失败")
                throw error
            }
            mediaHashDao.markHashed(mediaKey, sha256, System.currentTimeMillis())
            sha256
        }
    }

    suspend fun findRemoteStatus(endpoint: String, sha256: String): Sha256StatusEntity? =
        sha256StatusDao.getByEndpointAndSha256(endpoint, sha256)

    suspend fun saveRemoteStatus(
        endpoint: String,
        sha256: String,
        exists: Boolean,
        mediaId: String?,
        checkedAt: Long = System.currentTimeMillis(),
    ) {
        sha256StatusDao.upsert(
            Sha256StatusEntity(
                endpoint = endpoint,
                sha256 = sha256,
                remoteExists = exists,
                mediaId = mediaId,
                checkedAt = checkedAt,
            ),
        )
    }

    private fun LocalMedia.toEntity(state: MediaHashState): MediaHashEntity = MediaHashEntity(
        mediaKey = uri.toString(),
        volumeName = volumeNameFor(uri),
        mediaStoreId = id,
        mediaType = if (isVideo) "video" else "image",
        displayName = displayName,
        sizeBytes = sizeBytes,
        dateModifiedMillis = dateModifiedMillis,
        hashState = state,
    )

    private fun volumeNameFor(uri: android.net.Uri): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { MediaStore.getVolumeName(uri) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let { return it }
        }
        return "external"
    }

    private fun stripeFor(mediaKey: String): Int =
        (mediaKey.hashCode() and Int.MAX_VALUE) % hashLocks.size

    private companion object {
        const val HASH_LOCK_STRIPES = 32
    }
}
