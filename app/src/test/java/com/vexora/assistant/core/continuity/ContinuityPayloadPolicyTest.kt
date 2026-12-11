package com.vexora.assistant.core.continuity

import org.junit.Assert.*
import org.junit.Test

class ContinuityPayloadPolicyTest {
    @Test fun acceptsNotesAndCommands() {
        assertEquals("hello", ContinuityPayloadPolicy.payload("note", " hello ").getString("text"))
        assertEquals("open settings", ContinuityPayloadPolicy.payload("command", "open settings").getString("text"))
    }

    @Test fun mediaRequiresHttps() {
        assertEquals("https://example.com/image.png", ContinuityPayloadPolicy.payload("image", "https://example.com/image.png").getString("url"))
        assertThrows(IllegalArgumentException::class.java) { ContinuityPayloadPolicy.payload("image", "data:image/png;base64,AA") }
        assertThrows(IllegalArgumentException::class.java) { ContinuityPayloadPolicy.payload("link", "javascript:alert(1)") }
    }

    @Test fun rejectsCredentialsAndUnsupportedKinds() {
        assertThrows(IllegalArgumentException::class.java) { ContinuityPayloadPolicy.payload("note", "password: supersecret") }
        assertThrows(IllegalArgumentException::class.java) { ContinuityPayloadPolicy.payload("shell", "rm -rf") }
    }
}
