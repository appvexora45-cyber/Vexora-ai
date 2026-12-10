package com.vexora.assistant.plugins.persona
import org.junit.Assert.*
import org.junit.Test
class MoodPersonaEngineTest {
    @Test fun explicitMoodIsValidated() { val e=MoodPersonaEngine(); assertEquals(VexoraMood.PLAYFUL,e.setMood("playful")); assertNull(e.setMood("unknown")) }
    @Test fun toneCanSelectEmpatheticMood() { assertEquals(VexoraMood.EMPATHETIC,MoodPersonaEngine().respondToTone("I feel sad today")) }
    @Test fun jokesAndSongsAreNonEmpty() { val e=MoodPersonaEngine(); assertTrue(e.joke().isNotBlank()); assertTrue(e.songSuggestion().isNotBlank()) }
    @Test fun moodHistoryRetainsRecentLocalChanges() {
        val e=MoodPersonaEngine()
        e.setMood("calm")
        e.setMood("playful")
        assertEquals(listOf(VexoraMood.PLAYFUL, VexoraMood.CALM, VexoraMood.JARVIS), e.recentMoodHistory())
    }
    @Test fun localReplyTemplatesWorkWithoutCloud() {
        val e=MoodPersonaEngine()
        assertTrue(e.reply("I feel lonely").text.isNotBlank())
        assertEquals(VexoraMood.EMPATHETIC, e.mood)
    }
}
