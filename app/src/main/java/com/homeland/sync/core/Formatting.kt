package com.homeland.sync.core

import java.util.Locale
import kotlin.math.ceil

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unitIndex = -1
    while (value >= 1024 && unitIndex < units.lastIndex) {
        value /= 1024
        unitIndex++
    }
    return String.format(Locale.getDefault(), "%.1f %s", value, units[unitIndex])
}

fun totalChunksFor(sizeBytes: Long, chunkSizeBytes: Long): Int {
    require(chunkSizeBytes > 0) { "Chunk size must be positive" }
    if (sizeBytes <= 0) return 0
    return ceil(sizeBytes.toDouble() / chunkSizeBytes.toDouble()).toInt()
}

fun completedChunksFor(
    uploadedBytes: Long,
    chunkSizeBytes: Long,
    totalChunks: Int,
): Int {
    require(chunkSizeBytes > 0) { "Chunk size must be positive" }
    if (uploadedBytes <= 0 || totalChunks <= 0) return 0
    val completed = ((uploadedBytes - 1) / chunkSizeBytes + 1).coerceAtMost(Int.MAX_VALUE.toLong())
    return completed.toInt().coerceAtMost(totalChunks)
}

fun formatDuration(durationMillis: Long): String {
    if (durationMillis <= 0) return ""
    val totalSeconds = durationMillis / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
        String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.getDefault(), "%d:%02d", minutes, seconds)
    }
}
