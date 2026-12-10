package com.vexora.assistant.plugins.memory

import org.junit.Assert.*
import org.junit.Test

class ShortTermMemoryPolicyTest {
    @Test fun blocksCredentialAndFinancialSecrets() {
        assertTrue(MemorySafetyFilter.isSensitive("password: abc123"))
        assertTrue(MemorySafetyFilter.isSensitive("OTP 123456"))
        assertTrue(MemorySafetyFilter.isSensitive("1234567890123456"))
    }
    @Test fun allowsOrdinaryCommands() {
        assertFalse(MemorySafetyFilter.isSensitive("Open WhatsApp"))
        assertFalse(MemorySafetyFilter.isSensitive("Turn torch on"))
    }
}
