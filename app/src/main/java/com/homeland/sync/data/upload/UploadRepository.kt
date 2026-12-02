package com.homeland.sync.data.upload

import com.homeland.sync.core.totalChunksFor
import com.homeland.sync.data.hash.MediaHashRepository
import com.homeland.sync.data.local.UploadStatus
import com.homeland.sync.data.local.UploadTaskDao
import com.homeland.sync.data.local.UploadTaskEntity
import com.homeland.sync.data.media.LocalMedia
import com.homeland.sync.data.settings.SettingsRepository
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

sealed interface EnqueueResult {
    data class Queued(val taskId: String, val totalChunks: Int) : EnqueueResult
    data class Duplicate(val existingStatus: UploadStatus) : EnqueueResult
    data class Failed(val message: String) : EnqueueResult
}

class UploadRepository(
    private val dao: UploadTaskDao,
    private val mediaHashRepository: MediaHashRepository,
    private val scheduler: UploadScheduler,
    private val settingsRepository: SettingsRepository,
) {
    val tasks: Flow<List<UploadTaskEntity>> = dao.observeAll()

    suspend fun enqueue(media: LocalMedia): EnqueueResult {
        val uploader = settingsRepository.settings.first().uploader.trim()
        if (uploader.isBlank()) {
            return EnqueueResult.Failed("请先在设置页填写上传人")
        }

        val sha256 = runCatching { mediaHashRepository.sha256For(media) }
            .getOrElse { error ->
                return EnqueueResult.Failed(error.message ?: "SHA-256 计算失败")
            }

        val existing = dao.findReusableByHash(sha256)
        if (existing != null) {
            return EnqueueResult.Duplicate(existing.status)
        }

        val now = System.currentTimeMillis()
        val taskId = UUID.randomUUID().toString()
        val totalChunks = totalChunksFor(media.sizeBytes, CHUNK_SIZE_BYTES)
        val task = UploadTaskEntity(
            id = taskId,
            localMediaId = media.id,
            displayName = media.displayName,
            contentUri = media.uri.toString(),
            mimeType = media.mimeType,
            sizeBytes = media.sizeBytes,
            sha256 = sha256,
            uploader = uploader,
            status = UploadStatus.PENDING,
            uploadedBytes = 0,
            chunkSizeBytes = CHUNK_SIZE_BYTES,
            totalChunks = totalChunks,
            createdAt = now,
            updatedAt = now,
        )
        dao.insert(task)
        scheduler.enqueue(taskId)
        return EnqueueResult.Queued(taskId, totalChunks)
    }

    suspend fun retry(taskId: String) {
        val task = dao.getById(taskId) ?: return
        if (task.status != UploadStatus.FAILED && task.status != UploadStatus.PAUSED) return
        dao.resetForRetry(taskId, System.currentTimeMillis())
        scheduler.enqueue(taskId, replace = true)
    }

    suspend fun clearFinished() {
        dao.deleteFinished()
    }

    suspend fun resumeInterrupted() {
        dao.resetInterrupted(System.currentTimeMillis())
        dao.getPendingOrRunning().forEach { task ->
            scheduler.enqueue(task.id)
        }
    }

    companion object {
        const val CHUNK_SIZE_BYTES = 8L * 1024L * 1024L
    }
}
