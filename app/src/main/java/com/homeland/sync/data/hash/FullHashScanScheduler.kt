package com.homeland.sync.data.hash

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

enum class FullHashScanPhase {
    IDLE,
    QUEUED,
    RUNNING,
    SUCCEEDED,
    FAILED,
    CANCELLED,
}

data class FullHashScanProgress(
    val workId: UUID? = null,
    val phase: FullHashScanPhase = FullHashScanPhase.IDLE,
    val processed: Int = 0,
    val total: Int = 0,
    val hashed: Int = 0,
    val failed: Int = 0,
    val currentName: String? = null,
    val errorMessage: String? = null,
) {
    val isActive: Boolean
        get() = phase == FullHashScanPhase.QUEUED || phase == FullHashScanPhase.RUNNING
}

class FullHashScanScheduler(context: Context) {
    private val workManager = WorkManager.getInstance(context.applicationContext)

    fun enqueue(): UUID {
        val request = OneTimeWorkRequestBuilder<FullHashScanWorker>()
            .addTag(WORK_TAG)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
        return request.id
    }

    fun observe(): Flow<FullHashScanProgress> =
        workManager.getWorkInfosForUniqueWorkFlow(WORK_NAME)
            .map { infos -> infos.firstOrNull()?.toProgress() ?: FullHashScanProgress() }
            .distinctUntilChanged()

    private fun WorkInfo.toProgress(): FullHashScanProgress {
        val phase = when (state) {
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> FullHashScanPhase.QUEUED
            WorkInfo.State.RUNNING -> FullHashScanPhase.RUNNING
            WorkInfo.State.SUCCEEDED -> FullHashScanPhase.SUCCEEDED
            WorkInfo.State.FAILED -> FullHashScanPhase.FAILED
            WorkInfo.State.CANCELLED -> FullHashScanPhase.CANCELLED
        }
        val data = if (state.isFinished) outputData else progress
        return FullHashScanProgress(
            workId = id,
            phase = phase,
            processed = data.getInt(FullHashScanWorker.KEY_PROCESSED, 0),
            total = data.getInt(FullHashScanWorker.KEY_TOTAL, 0),
            hashed = data.getInt(FullHashScanWorker.KEY_HASHED, 0),
            failed = data.getInt(FullHashScanWorker.KEY_FAILED, 0),
            currentName = data.getString(FullHashScanWorker.KEY_CURRENT_NAME),
            errorMessage = data.getString(FullHashScanWorker.KEY_ERROR),
        )
    }

    private companion object {
        const val WORK_NAME = "homeland-full-media-hash"
        const val WORK_TAG = "homeland-hash-scan"
    }
}
