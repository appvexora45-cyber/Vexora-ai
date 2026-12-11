package com.vexora.assistant.plugins.memory

import org.junit.Assert.*
import org.junit.Test

class ShortTermMemoryPolicyTest {
    @Test fun blocksCredentialAndFinancialSecrets() {
        assertTrue(MemorySafetyFilter.isSensitive("password: abc123"))
        assertTrue(MemorySafetyFilter.isSensitive("OTP 123456"))
        assertTrue(MemorySafetyFilter.isSensitive("1234567890123456"))
    }
    @Test fun blocksPersonalPinPhrasesAndUrduDigits() {
        assertTrue(MemorySafetyFilter.isSensitive("mera pin 1234"))
        assertTrue(MemorySafetyFilter.isSensitive("meri PIN hai ۴۵۶۷"))
        assertTrue(MemorySafetyFilter.isSensitive("bank account 123456789"))
        assertTrue(MemorySafetyFilter.isSensitive("pin 1234"))
    }
    @Test fun allowsOrdinaryCommands() {
        assertFalse(MemorySafetyFilter.isSensitive("Open WhatsApp"))
        assertFalse(MemorySafetyFilter.isSensitive("Turn torch on"))
    }
}
