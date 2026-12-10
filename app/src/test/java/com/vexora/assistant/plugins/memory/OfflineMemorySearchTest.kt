package com.vexora.assistant.plugins.memory

import org.junit.Assert.*
import org.junit.Test

class OfflineMemorySearchTest {
    @Test fun ranksExactAndTokenMatchesAheadOfUnrelatedNotes() {
        val entries = listOf(
            RecentCommand("Visual observation: red car near gate", 100L, "visual"),
            RecentCommand("User prefers calm voice", 200L, "preference"),
            RecentCommand("Turn torch on", 300L, "command")
        )
        val results = OfflineMemorySearch.search(entries, "calm voice")
        assertEquals("User prefers calm voice", results.first().text)
    }

    @Test fun emptyQueryReturnsNoUnrelatedMemory() {
        assertTrue(OfflineMemorySearch.search(listOf(RecentCommand("random note", 1L)), " ").isEmpty())
    }

    @Test fun sensitiveNotesAreExcluded() {
        val entries = listOf(RecentCommand("password: secret", 100L), RecentCommand("favorite color blue", 90L))
        assertEquals(listOf("favorite color blue"), OfflineMemorySearch.search(entries, "favorite").map { it.text })
    }
}
