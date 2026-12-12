package com.vexora.assistant.core.network

import org.junit.Assert.*
import org.junit.Test

class LowDataRequestPolicyTest {
    @Test fun compactsWhitespaceAndCreatesStableContextAwareCacheKey() {
        val first = LowDataRequestPolicy.prepare("  hello   world\nplease ", "model-a", "ur-PK", "v1")
        val second = LowDataRequestPolicy.prepare("hello world please", "model-a", "ur-PK", "v1")
        assertNotNull(first)
        assertEquals("hello world please", first?.compactPrompt)
        assertEquals(first?.cacheKey, second?.cacheKey)
        assertEquals(384, first?.maxOutputTokens)
        assertNotEquals(first?.cacheKey, LowDataRequestPolicy.prepare("hello world please", "model-b", "ur-PK", "v1")?.cacheKey)
    }

    @Test fun refusesOversizedOrInvalidPromptsInsteadOfSilentlyTruncating() {
        assertNull(LowDataRequestPolicy.prepare("123456", "m", "en", "v1", maxInputChars = 5))
        assertNull(LowDataRequestPolicy.prepare(" ", "m", "en", "v1"))
    }

    @Test fun cacheRequiresExplicitOptInAndExpiresEntries() {
        var now = 100L
        val cache = LowDataResponseCache(maxEntries = 2, ttlMillis = 50L) { now }
        cache.put("private", "secret response", allowCache = false)
        assertNull(cache.get("private"))
        cache.put("public", "safe response", allowCache = true)
        assertEquals("safe response", cache.get("public"))
        now = 151L
        assertNull(cache.get("public"))
    }

    @Test fun cacheEvictsLeastRecentlyUsedEntryAtCapacity() {
        val cache = LowDataResponseCache(maxEntries = 2)
        cache.put("a", "A", true)
        cache.put("b", "B", true)
        cache.get("a")
        cache.put("c", "C", true)
        assertEquals("A", cache.get("a"))
        assertNull(cache.get("b"))
        assertEquals("C", cache.get("c"))
    }
}
