package com.vexora.assistant.ai.online_engine

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream

class LowDataAiModuleTest {
    @Test fun defaultTierIsSmallAndExplicitTiersArePreserved() {
        assertEquals(AiSizeTier.SMALL, ResponseOptimizer.selectTier(null, false, 20_000, 50, false))
        assertEquals(AiSizeTier.SMALL, ResponseOptimizer.selectTier(null, true, 20_000, 50, false))
        assertEquals(AiSizeTier.MEDIUM, ResponseOptimizer.selectTier(AiSizeTier.MEDIUM, true, 100, 5_000, true))
        assertEquals(AiSizeTier.FULL, ResponseOptimizer.selectTier(AiSizeTier.FULL, false, 20_000, 50, false))
    }

    @Test fun payloadUsesTierTokenBudgetAndCompactPrompt() {
        val payload = ResponseOptimizer.buildPayload("  hello   world  ", AiSizeTier.SMALL, "test-model")
        assertEquals("hello world", payload.getString("input"))
        assertEquals(160, payload.getInt("max_output_tokens"))
        assertEquals("small", payload.getString("tier"))
    }

    @Test fun gzipRequestCanBeDecodedBackToCompactJson() {
        val request = CompressedRequest.from(JSONObject().put("input", "hello"))
        val decoded = GZIPInputStream(ByteArrayInputStream(request.body)).bufferedReader().readText()
        assertEquals("{\"input\":\"hello\"}", decoded)
    }

    @Test fun cacheReturnsHitExpiresAndEvictsLeastRecentlyUsed() {
        val cache = InMemoryResponseCache(maxEntries = 2, ttlMs = 100)
        cache.put("a", CachedAiResponse("A", 1_000, "m"))
        cache.put("b", CachedAiResponse("B", 1_000, "m"))
        assertEquals("A", cache.get("a", 1_050)?.reply)
        cache.put("c", CachedAiResponse("C", 1_050, "m"))
        assertNull(cache.get("b", 1_060))
        assertEquals("A", cache.get("a", 1_060)?.reply)
        assertNull(cache.get("a", 1_101))
    }

    @Test fun cacheKeyIsStableAndTierSpecific() {
        assertEquals(
            ResponseOptimizer.cacheKey("Hello   world", AiSizeTier.SMALL, "m"),
            ResponseOptimizer.cacheKey(" hello world ", AiSizeTier.SMALL, "m")
        )
        assertNotEquals(
            ResponseOptimizer.cacheKey("hello", AiSizeTier.SMALL, "m"),
            ResponseOptimizer.cacheKey("hello", AiSizeTier.FULL, "m")
        )
    }

    @Test fun responseOptimizerExtractsCommonReplyShape() {
        assertEquals("Hi there", ResponseOptimizer.parseReply(JSONObject().put("reply", " Hi there ")))
    }
}
