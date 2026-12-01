package com.homeland.sync.core

import org.junit.Assert.assertEquals
import org.junit.Test

class FormattingTest {
    @Test
    fun `total chunks uses ceiling division`() {
        assertEquals(3, totalChunksFor(sizeBytes = 17, chunkSizeBytes = 8))
        assertEquals(2, totalChunksFor(sizeBytes = 16, chunkSizeBytes = 8))
        assertEquals(1, totalChunksFor(sizeBytes = 1, chunkSizeBytes = 8))
    }

    @Test
    fun `empty file has no chunks`() {
        assertEquals(0, totalChunksFor(sizeBytes = 0, chunkSizeBytes = 8))
    }

    @Test
    fun `partial final chunk counts as uploaded`() {
        assertEquals(1, completedChunksFor(uploadedBytes = 1, chunkSizeBytes = 8, totalChunks = 3))
        assertEquals(1, completedChunksFor(uploadedBytes = 8, chunkSizeBytes = 8, totalChunks = 3))
        assertEquals(2, completedChunksFor(uploadedBytes = 9, chunkSizeBytes = 8, totalChunks = 3))
        assertEquals(3, completedChunksFor(uploadedBytes = 17, chunkSizeBytes = 8, totalChunks = 3))
        assertEquals(3, completedChunksFor(uploadedBytes = 24, chunkSizeBytes = 8, totalChunks = 3))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `chunk size must be positive`() {
        totalChunksFor(sizeBytes = 10, chunkSizeBytes = 0)
    }

    @Test
    fun `duration formatting switches to hours`() {
        assertEquals("0:59", formatDuration(59_000))
        assertEquals("2:03", formatDuration(123_000))
        assertEquals("1:02:03", formatDuration(3_723_000))
    }
}
