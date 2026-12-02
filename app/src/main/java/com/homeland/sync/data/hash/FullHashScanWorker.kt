package com.homeland.sync.data.hash

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.homeland.sync.HomeLandApplication
import kotlinx.coroutines.CancellationException

class FullHashScanWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val application = applicationContext as? HomeLandApplication ?: return Result.failure()
        val container = application.container
        val scan = container.mediaRepository.scanAll(limit = Int.MAX_VALUE)
        if (!scan.imagesSucceeded && !scan.videosSucceeded) {
            return Result.failure(
                workDataOf(KEY_ERROR to "无法读取相册，请检查媒体权限"),
            )
        }

        val media = scan.media
        val mediaDao = container.database.mediaHashDao()
        if (hasFullMediaAccess()) {
            removeDeletedMedia(
                existing = mediaDao.getAll(),
                currentMediaKeys = media.mapTo(HashSet()) { it.uri.toString() },
                imagesSucceeded = scan.imagesSucceeded,
                videosSucceeded = scan.videosSucceeded,
                deleteBatch = mediaDao::deleteByMediaKeys,
            )
        }

        val total = media.size
        var processed = 0
        var hashed = 0
        var failed = 0
        var lastProgressAt = 0L
        setProgress(progressData(processed, total, hashed, failed, null))

        for (item in media) {
            if (isStopped) return Result.retry()
            if (container.mediaHashRepository.cachedSha256(item) == null) {
                try {
                    container.mediaHashRepository.sha256For(item)
                    hashed++
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    failed++
                }
            }

            processed++
            val now = SystemClock.elapsedRealtime()
            if (processed == total || processed % PROGRESS_STEP == 0 || now - lastProgressAt >= 500) {
                setProgress(progressData(processed, total, hashed, failed, item.displayName))
                lastProgressAt = now
            }
        }

        return Result.success(summaryData(processed, total, hashed, failed))
    }

    private suspend fun removeDeletedMedia(
        existing: List<com.homeland.sync.data.local.MediaHashEntity>,
        currentMediaKeys: Set<String>,
        imagesSucceeded: Boolean,
        videosSucceeded: Boolean,
        deleteBatch: suspend (List<String>) -> Unit,
    ) {
        val staleKeys = existing.asSequence()
            .filter { it.mediaKey !in currentMediaKeys }
            .filter {
                (it.mediaType == "image" && imagesSucceeded) ||
                    (it.mediaType == "video" && videosSucceeded)
            }
            .map { it.mediaKey }
            .toList()
        staleKeys.chunked(DELETE_BATCH_SIZE).forEach { deleteBatch(it) }
    }

    private fun hasFullMediaAccess(): Boolean = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
            hasPermission(Manifest.permission.READ_MEDIA_IMAGES) ||
                hasPermission(Manifest.permission.READ_MEDIA_VIDEO)
        }
        else -> hasPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(applicationContext, permission) ==
            PackageManager.PERMISSION_GRANTED

    private fun progressData(
        processed: Int,
        total: Int,
        hashed: Int,
        failed: Int,
        currentName: String?,
    ) = workDataOf(
        KEY_PROCESSED to processed,
        KEY_TOTAL to total,
        KEY_HASHED to hashed,
        KEY_FAILED to failed,
        KEY_CURRENT_NAME to currentName?.take(MAX_CURRENT_NAME_LENGTH),
    )

    private fun summaryData(
        processed: Int,
        total: Int,
        hashed: Int,
        failed: Int,
    ) = workDataOf(
        KEY_PROCESSED to processed,
        KEY_TOTAL to total,
        KEY_HASHED to hashed,
        KEY_FAILED to failed,
    )

    companion object {
        const val KEY_PROCESSED = "processed"
        const val KEY_TOTAL = "total"
        const val KEY_HASHED = "hashed"
        const val KEY_FAILED = "failed"
        const val KEY_CURRENT_NAME = "current_name"
        const val KEY_ERROR = "error"

        private const val PROGRESS_STEP = 10
        private const val DELETE_BATCH_SIZE = 400
        private const val MAX_CURRENT_NAME_LENGTH = 120
    }
}
