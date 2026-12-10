package com.vexora.assistant.plugins.persona
import org.junit.Assert.*
import org.junit.Test
class LiveSessionReducerTest {
    @Test fun voiceLifecycleAndBargeIn() {
        var s=LiveSessionState()
        s=LiveSessionReducer.reduce(s,LiveSessionReducer.Event.Start)
        s=LiveSessionReducer.reduce(s,LiveSessionReducer.Event.Connected)
        assertEquals(LiveSessionMode.LISTENING,s.mode)
        s=LiveSessionReducer.reduce(s,LiveSessionReducer.Event.Speaking)
        s=LiveSessionReducer.reduce(s,LiveSessionReducer.Event.BargeIn)
        assertEquals(LiveSessionMode.LISTENING,s.mode)
    }
    @Test fun mediaFlagsAreCleanedOnEnd() {
        var s=LiveSessionState()
        s=LiveSessionReducer.reduce(s,LiveSessionReducer.Event.CameraStarted)
        s=LiveSessionReducer.reduce(s,LiveSessionReducer.Event.ScreenShareStarted)
        s=LiveSessionReducer.reduce(s,LiveSessionReducer.Event.End)
        assertFalse(s.cameraEnabled); assertFalse(s.screenSharing); assertEquals(LiveSessionMode.ENDED,s.mode)
    }
    @Test fun muteToggles() { assertTrue(LiveSessionReducer.reduce(LiveSessionState(),LiveSessionReducer.Event.ToggleMute).microphoneMuted) }
}
