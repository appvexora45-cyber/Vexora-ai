package com.vexora.assistant.media

import org.junit.Assert.*
import org.junit.Test

class VisionFrameStoreTest {
    @Test fun throttleAcceptsFirstFrameAndRejectsRapidFrames() {
        val throttle = VisionFrameThrottle(1000L)
        assertTrue(throttle.shouldAccept(10_000L))
        assertFalse(throttle.shouldAccept(10_500L))
        assertTrue(throttle.shouldAccept(11_000L))
    }
    @Test fun throttleAllowsFramesAfterInterval() {
        val throttle = VisionFrameThrottle(750L)
        assertTrue(throttle.shouldAccept(1_000L))
        assertTrue(throttle.shouldAccept(1_750L))
    }
}
