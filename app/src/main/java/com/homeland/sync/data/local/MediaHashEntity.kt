package com.homeland.sync.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter

enum class MediaHashState {
    HASHING,
    DONE,
    FAILED,
}

class MediaHashStateConverter {
    @TypeConverter
    fun fromMediaHashState(state: MediaHashState): String = state.name

    @TypeConverter
    fun toMediaHashState(value: String): MediaHashState = MediaHashState.valueOf(value)
}

@Entity(
    tableName = "media_hash_cache",
    indices = [
        Index(value = ["sha256"]),
        Index(value = ["hashState"]),
    ],
)
data class MediaHashEntity(
    @PrimaryKey val mediaKey: String,
    val volumeName: String,
    val mediaStoreId: Long,
    val mediaType: String,
    val displayName: String,
    val sizeBytes: Long,
    val dateModifiedMillis: Long,
    val sha256: String? = null,
    val hashState: MediaHashState = MediaHashState.HASHING,
    val hashedAt: Long? = null,
    val errorMessage: String? = null,
)

@Entity(
    tableName = "sha256_status",
    primaryKeys = ["endpoint", "sha256"],
)
data class Sha256StatusEntity(
    val endpoint: String,
    val sha256: String,
    val remoteExists: Boolean,
    val mediaId: String? = null,
    val checkedAt: Long,
)
