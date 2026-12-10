package com.vexora.assistant.plugins.presence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PresenceStateMachineTest {
    @Test fun wakeAndCommandFlowTransitions() {
        assertEquals(PresenceMode.LISTENING, PresenceStateMachine.afterWakeWord())
        assertEquals(PresenceMode.THINKING, PresenceStateMachine.afterCommandCaptured())
        assertEquals(PresenceMode.SPEAKING, PresenceStateMachine.afterResponseStarted())
        assertEquals(PresenceMode.LISTENING, PresenceStateMachine.afterResponseFinished(true))
        assertEquals(PresenceMode.IDLE, PresenceStateMachine.afterResponseFinished(false))
    }

    @Test fun pauseAndStopTransitions() {
        assertEquals(PresenceMode.PAUSED, PresenceStateMachine.afterPause())
        assertEquals(PresenceMode.IDLE, PresenceStateMachine.afterStop())
    }

    @Test fun wakeMatcherExtractsTrailingCommand() {
        assertEquals("turn on flashlight", WakeWordCommandMatcher.extractCommand("Hey VEXORA, turn on flashlight"))
        assertEquals("open settings", WakeWordCommandMatcher.extractCommand("Vexora open settings"))
        assertEquals("", WakeWordCommandMatcher.extractCommand("Hey Vexora"))
    }

    @Test fun wakeMatcherRejectsUnrelatedSpeech() {
        assertNull(WakeWordCommandMatcher.extractCommand("turn on the flashlight"))
    }
}
