package com.vexora.assistant.ai.offline_engine

import org.junit.Assert.*
import org.junit.Test

class OfflineCommandRegistryTest {
    @Test fun registryCoversEveryLetter() {
        assertEquals(('A'..'Z').toSet(), OfflineCommandRegistry.commands.map { it.letter }.toSet())
    }

    @Test fun romanUrduHindiAndEnglishPhrasesResolveLocally() {
        assertEquals("device.alarm.create", OfflineCommandRegistry.match("Subah alarm lagao")?.definition?.actionId)
        assertEquals("device.wifi.settings", OfflineCommandRegistry.match("Wi-Fi kholo")?.definition?.actionId)
        assertEquals("device.timer.create", OfflineCommandRegistry.match("Set timer")?.definition?.actionId)
        assertEquals("vault.search", OfflineCommandRegistry.match("meri notes mein dhoondo")?.definition?.actionId)
        assertEquals("device.settings", OfflineCommandRegistry.match("quick settings kholo")?.definition?.actionId)
    }

    @Test fun longerSpecificPhraseWinsOverShorterGenericPhrase() {
        assertEquals("app.camera.open", OfflineCommandRegistry.match("open camera")?.definition?.actionId)
    }

    @Test fun unknownQuestionDoesNotPretendToBeAnAction() {
        assertNull(OfflineCommandRegistry.match("who invented the telephone"))
    }
}
