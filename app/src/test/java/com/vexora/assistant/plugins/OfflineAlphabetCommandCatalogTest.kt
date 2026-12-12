package com.vexora.assistant.plugins

import org.junit.Assert.*
import org.junit.Test

class OfflineAlphabetCommandCatalogTest {
    @Test fun exposesEveryLetterWithAtLeastTwoPracticalCommands() {
        assertTrue(OfflineAlphabetCommandCatalog.isCompleteAlphabet())
        assertEquals(26, OfflineAlphabetCommandCatalog.groups.size)
        assertTrue(OfflineAlphabetCommandCatalog.groups.all { it.commands.size >= 2 })
    }

    @Test fun exactLookupIsCaseAndWhitespaceInsensitive() {
        val result = OfflineAlphabetCommandCatalog.findExact("  OPEN   TIKTOK ")
        assertEquals('Y', result?.first)
        assertEquals("open_app", result?.second?.actionId)
    }

    @Test fun unsupportedAdaptersAreExplicitRatherThanPretendingToExecute() {
        val bluetooth = OfflineAlphabetCommandCatalog.findExact("connect Bluetooth device")
        assertEquals(OfflineCommandAvailability.NEEDS_ADAPTER, bluetooth?.second?.availability)
        assertNull(bluetooth?.second?.actionId)
    }

    @Test fun onlyRegisteredLocalActionsBecomeExecutableRequests() {
        val open = OfflineAlphabetCommandCatalog.actionRequestForExact(
            "open TikTok",
            mapOf("app" to "TikTok")
        )
        assertEquals("open_app", open?.actionId)
        assertEquals("TikTok", open?.parameters?.get("app"))
        assertNull(OfflineAlphabetCommandCatalog.actionRequestForExact("open TikTok"))
        assertNull(OfflineAlphabetCommandCatalog.actionRequestForExact("connect Bluetooth device"))
    }

    @Test fun commandAvailabilityCountsCoverAllEntries() {
        val counts = OfflineAlphabetCommandCatalog.availabilitySummary()
        assertEquals(52, counts.values.sum())
        assertTrue(counts.containsKey(OfflineCommandAvailability.LOCAL_ACTION))
        assertTrue(counts.containsKey(OfflineCommandAvailability.SCREEN_AUTOMATION))
        assertTrue(counts.containsKey(OfflineCommandAvailability.SETTINGS_SHORTCUT))
        assertTrue(counts.containsKey(OfflineCommandAvailability.NEEDS_ADAPTER))
    }
}
