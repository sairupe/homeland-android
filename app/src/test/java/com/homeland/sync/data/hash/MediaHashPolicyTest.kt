package com.homeland.sync.data.hash

import com.homeland.sync.data.local.MediaHashState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaHashPolicyTest {
    @Test
    fun `local hash is reusable only for unchanged completed media`() {
        assertTrue(
            MediaHashPolicy.isLocalHashReusable(
                state = MediaHashState.DONE,
                sha256 = "abc",
                cachedSizeBytes = 100,
                cachedDateModifiedMillis = 1_000,
                sizeBytes = 100,
                dateModifiedMillis = 1_000,
            ),
        )
        assertFalse(
            MediaHashPolicy.isLocalHashReusable(
                state = MediaHashState.DONE,
                sha256 = "abc",
                cachedSizeBytes = 100,
                cachedDateModifiedMillis = 1_000,
                sizeBytes = 101,
                dateModifiedMillis = 1_000,
            ),
        )
        assertFalse(
            MediaHashPolicy.isLocalHashReusable(
                state = MediaHashState.DONE,
                sha256 = "abc",
                cachedSizeBytes = 100,
                cachedDateModifiedMillis = 1_000,
                sizeBytes = 100,
                dateModifiedMillis = 2_000,
            ),
        )
    }

    @Test
    fun `failed or incomplete hash is never reused`() {
        assertFalse(
            MediaHashPolicy.isLocalHashReusable(
                state = MediaHashState.FAILED,
                sha256 = "abc",
                cachedSizeBytes = 100,
                cachedDateModifiedMillis = 1_000,
                sizeBytes = 100,
                dateModifiedMillis = 1_000,
            ),
        )
        assertFalse(
            MediaHashPolicy.isLocalHashReusable(
                state = MediaHashState.DONE,
                sha256 = null,
                cachedSizeBytes = 100,
                cachedDateModifiedMillis = 1_000,
                sizeBytes = 100,
                dateModifiedMillis = 1_000,
            ),
        )
    }

    @Test
    fun `remote status expires after twenty four hours`() {
        val now = 10_000_000L
        assertTrue(
            MediaHashPolicy.isRemoteStatusFresh(
                checkedAt = now - MediaHashPolicy.REMOTE_STATUS_TTL_MILLIS + 1,
                now = now,
            ),
        )
        assertFalse(
            MediaHashPolicy.isRemoteStatusFresh(
                checkedAt = now - MediaHashPolicy.REMOTE_STATUS_TTL_MILLIS,
                now = now,
            ),
        )
        assertFalse(
            MediaHashPolicy.isRemoteStatusFresh(checkedAt = now + 1, now = now),
        )
    }
}
