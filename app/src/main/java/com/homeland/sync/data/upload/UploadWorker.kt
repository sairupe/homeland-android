package com.homeland.sync.data.upload

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.homeland.sync.HomeLandApplication
import com.homeland.sync.data.local.UploadStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class UploadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    private val transport = FakeUploadTransport()

    override suspend fun doWork(): Result {
        val taskId = inputData.getString(KEY_TASK_ID) ?: return Result.failure()
        val dao = (applicationContext as HomeLandApplication).container.database.uploadTaskDao()
        val task = dao.getById(taskId) ?: return Result.failure()

        if (task.status == UploadStatus.SUCCEEDED || task.status == UploadStatus.DUPLICATE) {
            return Result.success()
        }

        dao.markRunning(taskId, System.currentTimeMillis())
        setProgress(progressData(task.uploadedBytes, task.sizeBytes))

        return try {
            var uploadedBytes = task.uploadedBytes.coerceIn(0L, task.sizeBytes)
            while (uploadedBytes < task.sizeBytes) {
                val chunkIndex = (uploadedBytes / task.chunkSizeBytes).toInt()
                transport.uploadChunk(taskId, chunkIndex)
                uploadedBytes = ((chunkIndex + 1L) * task.chunkSizeBytes)
                    .coerceAtMost(task.sizeBytes)
                dao.updateProgress(taskId, uploadedBytes, System.currentTimeMillis())
                setProgress(progressData(uploadedBytes, task.sizeBytes))
            }

            val remoteUploadId = transport.complete(taskId)
            dao.markSucceeded(taskId, remoteUploadId, System.currentTimeMillis())
            Result.success()
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                dao.markPaused(taskId, "任务被系统中断，等待恢复", System.currentTimeMillis())
            }
            throw cancelled
        } catch (error: Exception) {
            val message = error.message ?: "模拟上传失败"
            dao.markFailed(taskId, message, System.currentTimeMillis())
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        }
    }

    private fun progressData(uploaded: Long, total: Long) = workDataOf(
        PROGRESS_UPLOADED_BYTES to uploaded,
        PROGRESS_TOTAL_BYTES to total,
    )

    companion object {
        const val KEY_TASK_ID = "task_id"
        const val PROGRESS_UPLOADED_BYTES = "uploaded_bytes"
        const val PROGRESS_TOTAL_BYTES = "total_bytes"
        private const val MAX_RETRIES = 2
    }
}
