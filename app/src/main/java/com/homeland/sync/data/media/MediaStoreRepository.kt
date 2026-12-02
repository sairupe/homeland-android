package com.homeland.sync.data.media

import android.content.ContentResolver
import android.content.ContentUris
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MediaStoreRepository(
    private val contentResolver: ContentResolver,
) {
    suspend fun loadMedia(limit: Int = 2_000): List<LocalMedia> = scanAll(limit).media

    suspend fun scanAll(limit: Int = Int.MAX_VALUE): MediaScanResult =
        withContext(Dispatchers.IO) {
            val images = runCatching { queryImages(limit) }
                .onFailure { Log.w(TAG, "读取照片失败", it) }
            val videos = runCatching { queryVideos(limit) }
                .onFailure { Log.w(TAG, "读取视频失败", it) }

            val media = (images.getOrDefault(emptyList()) + videos.getOrDefault(emptyList()))
            .sortedByDescending(LocalMedia::dateTakenMillis)
            .take(limit)
            MediaScanResult(
                media = media,
                imagesSucceeded = images.isSuccess,
                videosSucceeded = videos.isSuccess,
            )
        }

    private fun queryImages(limit: Int): List<LocalMedia> {
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DATE_MODIFIED,
        )

        return contentResolver.query(
            collection,
            projection,
            null,
            null,
            "${MediaStore.MediaColumns.DATE_ADDED} DESC",
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val mimeColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val takenColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val addedColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val modifiedColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
            val result = ArrayList<LocalMedia>(minOf(cursor.count, limit))

            while (cursor.moveToNext() && result.size < limit) {
                val id = cursor.getLong(idColumn)
                val size = cursor.getLong(sizeColumn)
                if (size <= 0) continue
                val taken = cursor.getLong(takenColumn)
                val added = cursor.getLong(addedColumn) * 1_000L
                val modified = cursor.getLong(modifiedColumn) * 1_000L
                result += LocalMedia(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    displayName = cursor.getString(nameColumn) ?: "照片_$id",
                    mimeType = cursor.getString(mimeColumn) ?: "image/*",
                    sizeBytes = size,
                    dateTakenMillis = if (taken > 0) taken else added,
                    dateModifiedMillis = if (modified > 0) modified else added,
                    isVideo = false,
                    durationMillis = 0,
                )
            }
            result
        }.orEmpty()
    }

    private fun queryVideos(limit: Int): List<LocalMedia> {
        val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.Video.Media.DURATION,
        )

        return contentResolver.query(
            collection,
            projection,
            null,
            null,
            "${MediaStore.MediaColumns.DATE_ADDED} DESC",
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val mimeColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val takenColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val addedColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val modifiedColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
            val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val result = ArrayList<LocalMedia>(minOf(cursor.count, limit))

            while (cursor.moveToNext() && result.size < limit) {
                val id = cursor.getLong(idColumn)
                val size = cursor.getLong(sizeColumn)
                if (size <= 0) continue
                val taken = cursor.getLong(takenColumn)
                val added = cursor.getLong(addedColumn) * 1_000L
                val modified = cursor.getLong(modifiedColumn) * 1_000L
                result += LocalMedia(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    displayName = cursor.getString(nameColumn) ?: "视频_$id",
                    mimeType = cursor.getString(mimeColumn) ?: "video/*",
                    sizeBytes = size,
                    dateTakenMillis = if (taken > 0) taken else added,
                    dateModifiedMillis = if (modified > 0) modified else added,
                    isVideo = true,
                    durationMillis = cursor.getLong(durationColumn),
                )
            }
            result
        }.orEmpty()
    }

    private companion object {
        const val TAG = "MediaStoreRepository"
    }
}

data class MediaScanResult(
    val media: List<LocalMedia>,
    val imagesSucceeded: Boolean,
    val videosSucceeded: Boolean,
)
