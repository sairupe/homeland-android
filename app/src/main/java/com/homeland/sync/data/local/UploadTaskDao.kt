package com.homeland.sync.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface UploadTaskDao {
    @Query("SELECT * FROM upload_tasks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<UploadTaskEntity>>

    @Query("SELECT * FROM upload_tasks WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): UploadTaskEntity?

    @Query(
        "SELECT * FROM upload_tasks WHERE sha256 = :sha256 " +
            "AND status IN ('PENDING', 'RUNNING', 'PAUSED', 'SUCCEEDED', 'DUPLICATE') " +
            "ORDER BY createdAt DESC LIMIT 1",
    )
    suspend fun findReusableByHash(sha256: String): UploadTaskEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(task: UploadTaskEntity)

    @Query(
        "UPDATE upload_tasks SET status = 'RUNNING', errorMessage = NULL, updatedAt = :now " +
            "WHERE id = :id",
    )
    suspend fun markRunning(id: String, now: Long)

    @Query(
        "UPDATE upload_tasks SET status = 'RUNNING', uploadedBytes = :uploadedBytes, " +
            "updatedAt = :now WHERE id = :id",
    )
    suspend fun updateProgress(id: String, uploadedBytes: Long, now: Long)

    @Query(
        "UPDATE upload_tasks SET status = 'SUCCEEDED', uploadedBytes = sizeBytes, " +
            "remoteUploadId = :remoteUploadId, errorMessage = NULL, updatedAt = :now " +
            "WHERE id = :id",
    )
    suspend fun markSucceeded(id: String, remoteUploadId: String, now: Long)

    @Query(
        "UPDATE upload_tasks SET status = 'FAILED', errorMessage = :message, updatedAt = :now " +
            "WHERE id = :id",
    )
    suspend fun markFailed(id: String, message: String, now: Long)

    @Query(
        "UPDATE upload_tasks SET status = 'PAUSED', errorMessage = :message, updatedAt = :now " +
            "WHERE id = :id",
    )
    suspend fun markPaused(id: String, message: String, now: Long)

    @Query(
        "UPDATE upload_tasks SET status = 'PENDING', errorMessage = NULL, updatedAt = :now " +
            "WHERE id = :id",
    )
    suspend fun resetForRetry(id: String, now: Long)

    @Query(
        "UPDATE upload_tasks SET status = 'PENDING', updatedAt = :now " +
            "WHERE status = 'RUNNING'",
    )
    suspend fun resetInterrupted(now: Long)

    @Query("SELECT * FROM upload_tasks WHERE status IN ('PENDING', 'RUNNING', 'PAUSED')")
    suspend fun getPendingOrRunning(): List<UploadTaskEntity>

    @Query("DELETE FROM upload_tasks WHERE status IN ('SUCCEEDED', 'DUPLICATE')")
    suspend fun deleteFinished()
}
