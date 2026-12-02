package com.homeland.sync.data.media

import android.net.Uri

data class LocalMedia(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val dateTakenMillis: Long,
    val dateModifiedMillis: Long,
    val isVideo: Boolean,
    val durationMillis: Long,
)
