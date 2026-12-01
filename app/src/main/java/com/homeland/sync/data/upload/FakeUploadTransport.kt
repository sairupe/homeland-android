package com.homeland.sync.data.upload

import java.util.UUID
import kotlinx.coroutines.delay

/**
 * Simulates the remote chunk protocol. No HTTP request is made in this phase.
 */
class FakeUploadTransport {
    suspend fun uploadChunk(taskId: String, chunkIndex: Int) {
        delay(70L)
    }

    suspend fun complete(taskId: String): String {
        delay(180L)
        return "fake-$taskId-${UUID.randomUUID()}"
    }
}
