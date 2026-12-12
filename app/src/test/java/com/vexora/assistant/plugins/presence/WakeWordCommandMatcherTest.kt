package com.vexora.assistant.plugins.presence

import org.junit.Assert.*
import org.junit.Test

class WakeWordCommandMatcherTest {
    @Test fun extractsCommandAfterWakePhrase() {
        assertEquals("open settings", WakeWordCommandMatcher.extractCommand("Hey Vexora, open settings"))
    }

    @Test fun wakeOnlyReturnsEmptyCommand() {
        assertEquals("", WakeWordCommandMatcher.extractCommand("Vexora"))
    }

    @Test fun supportsRequestedWakeNameVariants() {
        assertEquals("WhatsApp kholo", WakeWordCommandMatcher.extractCommand("Hello Exora, WhatsApp kholo"))
        assertEquals("meri baat suno", WakeWordCommandMatcher.extractCommand("Vaxora meri baat suno"))
        assertEquals("open settings", WakeWordCommandMatcher.extractCommand("Hello Vaxora, open settings"))
    }

    @Test fun supportsHeyAndSpokenSplitName() {
        assertEquals("open settings", WakeWordCommandMatcher.extractCommand("Hey Vex Ora, open settings"))
        assertEquals("open settings", WakeWordCommandMatcher.extractCommand("Hey Exora, open settings"))
    }

    @Test fun unrelatedSpeechIsIgnored() {
        assertNull(WakeWordCommandMatcher.extractCommand("please open settings"))
        assertNull(WakeWordCommandMatcher.extractCommand("I said Vexora earlier, open settings"))
    }
}
