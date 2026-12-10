package com.vexora.assistant.plugins.presence
import org.junit.Assert.*
import org.junit.Test
class WakeWordCommandMatcherTest {
 @Test fun extractsCommandAfterWakePhrase() { assertEquals("open settings", WakeWordCommandMatcher.extractCommand("Hey Vexora, open settings")) }
 @Test fun wakeOnlyReturnsEmptyCommand() { assertEquals("", WakeWordCommandMatcher.extractCommand("Vexora")) }
 @Test fun unrelatedSpeechIsIgnored() { assertNull(WakeWordCommandMatcher.extractCommand("please open settings")) }
}
