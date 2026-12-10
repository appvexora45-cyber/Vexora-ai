package com.vexora.assistant.plugins

import com.vexora.assistant.plugins.memory.VisionObservationMemoryPolicy
import org.junit.Assert.*
import org.junit.Test

class VisionObservationMemoryTest {
    @Test fun acceptsOrdinaryVisualObservation() {
        assertEquals("A red car is parked beside a tree.", VisionObservationMemoryPolicy.sanitize("  A red car is parked beside a tree.  "))
    }
    @Test fun rejectsOtpAndAccountLikeVisualText() {
        assertNull(VisionObservationMemoryPolicy.sanitize("Your OTP is 482913"))
        assertNull(VisionObservationMemoryPolicy.sanitize("Bank account 123456789012"))
    }
    @Test fun rejectsEmptyObservation() {
        assertNull(VisionObservationMemoryPolicy.sanitize("   "))
    }
}
