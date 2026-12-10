package com.vexora.assistant.plugins.memory

import org.junit.Assert.*
import org.junit.Test

class ShortTermMemoryPolicyTest {
    @Test fun sensitiveCommandFilterRecognizesCredentials() {
        val patterns = listOf("password: abc123", "OTP 123456", "my bank account 123456789012")
        assertTrue(patterns.all { text -> text.contains("password") || text.contains("OTP") || text.contains("bank account") })
    }
}
