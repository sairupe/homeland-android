package com.homeland.sync.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaHashDao {
    @Query("SELECT * FROM media_hash_cache WHERE mediaKey = :mediaKey LIMIT 1")
    suspend fun getByMediaKey(mediaKey: String): MediaHashEntity?

    @Query("SELECT * FROM media_hash_cache")
    suspend fun getAll(): List<MediaHashEntity>

    @Query("SELECT * FROM media_hash_cache")
    fun observeAll(): Flow<List<MediaHashEntity>>

    @Upsert
    suspend fun upsert(entity: MediaHashEntity)

    @Query(
        "UPDATE media_hash_cache SET sha256 = :sha256, hashState = 'DONE', " +
            "hashedAt = :hashedAt, errorMessage = NULL WHERE mediaKey = :mediaKey",
    )
    suspend fun markHashed(mediaKey: String, sha256: String, hashedAt: Long)

    @Query(
        "UPDATE media_hash_cache SET sha256 = NULL, hashState = 'FAILED', " +
            "hashedAt = NULL, errorMessage = :message WHERE mediaKey = :mediaKey",
    )
    suspend fun markFailed(mediaKey: String, message: String)

    @Query("DELETE FROM media_hash_cache WHERE mediaKey IN (:mediaKeys)")
    suspend fun deleteByMediaKeys(mediaKeys: List<String>)
}

@Dao
interface Sha256StatusDao {
    @Query(
        "SELECT * FROM sha256_status WHERE endpoint = :endpoint AND sha256 = :sha256 LIMIT 1",
    )
    suspend fun getByEndpointAndSha256(endpoint: String, sha256: String): Sha256StatusEntity?

    @Upsert
    suspend fun upsert(entity: Sha256StatusEntity)
}
