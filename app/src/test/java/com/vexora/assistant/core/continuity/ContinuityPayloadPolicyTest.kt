package com.vexora.assistant.core.continuity

import org.junit.Assert.*
import org.junit.Test

class ContinuityPayloadPolicyTest {
    @Test fun acceptsNotesAndCommands() {
        assertEquals("hello", ContinuityPayloadPolicy.payload("note", " hello ")["text"])
        assertEquals("open settings", ContinuityPayloadPolicy.payload("command", "open settings")["text"])
    }

    @Test fun mediaRequiresHttps() {
        assertEquals("https://example.com/image.png", ContinuityPayloadPolicy.payload("image", "https://example.com/image.png")["url"])
        assertThrows(IllegalArgumentException::class.java) { ContinuityPayloadPolicy.payload("image", "data:image/png;base64,AA") }
        assertThrows(IllegalArgumentException::class.java) { ContinuityPayloadPolicy.payload("link", "javascript:alert(1)") }
    }

    @Test fun privateMediaPathsAreBoundToUserAndSafeSegments() {
        assertEquals(listOf("user-123", "device-123", "image.png"),
            PrivateMediaPathPolicy.validate("user-123", "user-123/device-123/image.png"))
        assertThrows(IllegalArgumentException::class.java) {
            PrivateMediaPathPolicy.validate("user-123", "other-user/device-123/image.png")
        }
        assertThrows(IllegalArgumentException::class.java) {
            PrivateMediaPathPolicy.validate("user-123", "user-123/../image.png")
        }
        assertThrows(IllegalArgumentException::class.java) {
            PrivateMediaPathPolicy.validate("user-123", "user-123/device-123/../../secret")
        }
    }

    @Test fun rejectsCredentialsAndUnsupportedKinds() {
        assertThrows(IllegalArgumentException::class.java) { ContinuityPayloadPolicy.payload("note", "password: supersecret") }
        assertThrows(IllegalArgumentException::class.java) { ContinuityPayloadPolicy.payload("shell", "rm -rf") }
    }
}
