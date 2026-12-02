package com.homeland.sync.core

import android.content.ContentResolver
import android.net.Uri
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class FileHasher(private val contentResolver: ContentResolver) {
    suspend fun sha256(uri: Uri): String = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256")
        val stream = contentResolver.openInputStream(uri)
            ?: error("无法打开媒体文件：$uri")
        stream.use { input ->
            val buffer = ByteArray(BUFFER_SIZE_BYTES)
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString(separator = "") { byte ->
            "%02x".format(byte.toInt() and 0xff)
        }
    }

    private companion object {
        const val BUFFER_SIZE_BYTES = 1024 * 1024
    }
}
