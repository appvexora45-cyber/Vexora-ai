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
    @Test fun frameStoreCachesOnlyRecentFramesAndMasksWhenPaused() {
        VisionFrameStore.setPaused(false)
        VisionFrameStore.clear()
        assertTrue(VisionFrameStore.publish(byteArrayOf(1, 2, 3), "camera", 10_000L))
        assertEquals("camera", VisionFrameStore.latest(nowMillis = 10_000L)?.source)
        assertTrue(VisionFrameStore.publish(byteArrayOf(4), "screen", 10_500L))
        assertEquals("camera", VisionFrameStore.latest("camera", 10_500L)?.source)
        assertEquals("screen", VisionFrameStore.latest("screen", 10_500L)?.source)
        VisionFrameStore.setPaused(true)
        assertNull(VisionFrameStore.latest(nowMillis = 10_500L))
        assertFalse(VisionFrameStore.publish(byteArrayOf(5), "screen", 12_000L))
        VisionFrameStore.setPaused(false)
        assertTrue(VisionFrameStore.publish(byteArrayOf(6), "screen", 13_000L))
        VisionFrameStore.clear()
    }

    @Test fun clearingScreenSourceKeepsCameraFrame() {
        VisionFrameStore.setPaused(false)
        VisionFrameStore.clear()
        assertTrue(VisionFrameStore.publish(byteArrayOf(1), "camera", 40_000L))
        assertTrue(VisionFrameStore.publish(byteArrayOf(2), "screen", 40_100L))
        VisionFrameStore.clearSource("screen")
        assertEquals("camera", VisionFrameStore.latest(nowMillis = 40_200L)?.source)
        VisionFrameStore.clear()
    }

    @Test fun staleFramesExpireAfterFifteenSeconds() {
        VisionFrameStore.setPaused(false)
        VisionFrameStore.clear()
        assertTrue(VisionFrameStore.publish(byteArrayOf(9), "camera", 20_000L))
        assertNull(VisionFrameStore.latest(nowMillis = 35_001L))
        VisionFrameStore.clear()
    }

    @Test fun frameProcessingGatePreventsOverlappingConversions() {
        val gate = FrameProcessingGate()
        assertFalse(gate.isProcessing())
        assertTrue(gate.tryAcquire())
        assertTrue(gate.isProcessing())
        assertFalse(gate.tryAcquire())
        gate.release()
        assertFalse(gate.isProcessing())
        assertTrue(gate.tryAcquire())
        gate.release()
    }

    @Test fun frameProcessingGatePreventsOverlappingConversions() {
        val gate = FrameProcessingGate()
        assertFalse(gate.isProcessing())
        assertTrue(gate.tryAcquire())
        assertTrue(gate.isProcessing())
        assertFalse(gate.tryAcquire())
        gate.release()
        assertFalse(gate.isProcessing())
        assertTrue(gate.tryAcquire())
        gate.release()
    }

    @Test fun throttleAllowsFramesAfterInterval() {
        val throttle = VisionFrameThrottle(750L)
        assertTrue(throttle.shouldAccept(1_000L))
        assertTrue(throttle.shouldAccept(1_750L))
    }
}
