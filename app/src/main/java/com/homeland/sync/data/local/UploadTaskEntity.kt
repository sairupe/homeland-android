package com.homeland.sync.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "upload_tasks",
    indices = [
        Index(value = ["sha256"]),
        Index(value = ["status"]),
    ],
)
data class UploadTaskEntity(
    @PrimaryKey val id: String,
    val localMediaId: Long,
    val displayName: String,
    val contentUri: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    val uploader: String,
    val status: UploadStatus,
    val uploadedBytes: Long,
    val chunkSizeBytes: Long,
    val totalChunks: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val errorMessage: String? = null,
    val remoteUploadId: String? = null,
)
