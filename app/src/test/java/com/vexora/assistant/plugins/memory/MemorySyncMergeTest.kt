package com.vexora.assistant.plugins.memory

import org.junit.Assert.*
import org.junit.Test

class MemorySyncMergeTest {
    private fun entry(
        content: String,
        updatedAt: Long,
        deletedAt: Long? = null,
        synced: Boolean = false
    ) = MemoryEntity(
        id = "memory-1",
        userId = "user-1",
        content = content,
        category = "explicit",
        createdAt = 100L,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
        synced = synced
    )

    @Test fun newerLocalEditIsNeverOverwrittenByStaleCloudCopy() {
        val local = entry("new local value", updatedAt = 300L, synced = false)
        val remote = entry("old cloud value", updatedAt = 200L, synced = true)

        val result = MemorySyncMerge.resolve(local, remote)

        assertEquals("new local value", result.content)
        assertFalse(result.synced)
    }

    @Test fun newerCloudEditReplacesOlderLocalCopy() {
        val local = entry("old local value", updatedAt = 200L)
        val remote = entry("new cloud value", updatedAt = 300L, synced = true)

        val result = MemorySyncMerge.resolve(local, remote)

        assertEquals("new cloud value", result.content)
        assertTrue(result.synced)
    }

    @Test fun matchingCloudVersionAcknowledgesLocalSync() {
        val local = entry("same value", updatedAt = 300L, synced = false)
        val remote = entry("same value", updatedAt = 300L, synced = true)

        val result = MemorySyncMerge.resolve(local, remote)

        assertTrue(result.synced)
    }

    @Test fun localTombstoneWinsEqualTimestampAgainstActiveCloudRow() {
        val local = entry("deleted locally", updatedAt = 300L, deletedAt = 300L)
        val remote = entry("still active in cloud", updatedAt = 300L, synced = true)

        val result = MemorySyncMerge.resolve(local, remote)

        assertEquals(300L, result.deletedAt)
        assertFalse(result.synced)
    }

    @Test fun cloudTombstoneWinsEqualTimestampAgainstActiveLocalRow() {
        val local = entry("still active locally", updatedAt = 300L)
        val remote = entry("deleted in cloud", updatedAt = 300L, deletedAt = 300L, synced = true)

        val result = MemorySyncMerge.resolve(local, remote)

        assertEquals(300L, result.deletedAt)
        assertTrue(result.synced)
    }
}
