package com.vexora.assistant.plugins.persona
import org.junit.Assert.*
import org.junit.Test
class MoodPersonaEngineTest {
    @Test fun explicitMoodIsValidated() { val e=MoodPersonaEngine(); assertEquals(VexoraMood.PLAYFUL,e.setMood("playful")); assertNull(e.setMood("unknown")) }
    @Test fun toneCanSelectEmpatheticMood() { assertEquals(VexoraMood.EMPATHETIC,MoodPersonaEngine().respondToTone("I feel sad today")) }
    @Test fun jokesAndSongsAreNonEmpty() { val e=MoodPersonaEngine(); assertTrue(e.joke().isNotBlank()); assertTrue(e.songSuggestion().isNotBlank()) }
}
