package com.vexora.assistant.core.voice

import org.junit.Assert.*
import org.junit.Test

class VoiceSelectionPolicyTest {
    @Test fun prefersInstalledFemaleVoiceForRequestedLanguage() {
        val selection = VoiceSelectionPolicy.select(
            listOf(
                VoiceCandidate("ur-pk-male-local", "ur-PK", 500, false),
                VoiceCandidate("ur-pk-female-local", "ur-PK", 300, false, setOf("gender=female"))
            ),
            "ur-PK",
            true
        )
        assertEquals("ur-pk-female-local", selection?.voiceName)
        assertTrue(selection?.femaleMatched == true)
    }

    @Test fun fallsBackToBestLocalVoiceWhenFemaleVoiceIsUnavailable() {
        val selection = VoiceSelectionPolicy.select(
            listOf(
                VoiceCandidate("en-us-network", "en-US", 500, true),
                VoiceCandidate("en-us-local", "en-US", 300, false)
            ),
            "en-US",
            true
        )
        assertEquals("en-us-local", selection?.voiceName)
        assertFalse(selection?.femaleMatched == true)
    }

    @Test fun prefersOfflineVoiceWhenFemalePreferenceIsDisabled() {
        val selection = VoiceSelectionPolicy.select(
            listOf(
                VoiceCandidate("en-us-network", "en-US", 500, true, setOf("gender=female")),
                VoiceCandidate("en-us-local", "en-US", 300, false)
            ),
            "en-US",
            false
        )
        assertEquals("en-us-local", selection?.voiceName)
    }
}
