package com.vexora.assistant.plugins.memory

import org.junit.Assert.*
import org.junit.Test

class MemoryAccountScopeTest {
    @Test fun eachAccountGetsAnIndependentShortTermMemoryNamespace() {
        val first = MemoryAccountScope.storageKey("user-a")
        val second = MemoryAccountScope.storageKey("user-b")
        assertNotEquals(first, second)
        assertEquals("recent_commands_user-a", first)
        assertEquals("recent_commands_user-b", second)
    }

    @Test fun signedOutMemoryUsesAnIsolatedGuestNamespace() {
        assertEquals("recent_commands_guest", MemoryAccountScope.storageKey(null))
        assertEquals("recent_commands_guest", MemoryAccountScope.storageKey(""))
        assertNotEquals(MemoryAccountScope.storageKey(null), MemoryAccountScope.storageKey("user-a"))
    }
}
