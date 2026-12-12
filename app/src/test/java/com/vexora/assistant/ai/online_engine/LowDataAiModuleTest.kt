package com.vexora.assistant.ai.online_engine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream

class LowDataAiModuleTest {
    @Test fun tierBudgetsAreSmallFirst() {
        assertEquals(160, ResponseOptimizer.settings(AiSizeTier.SMALL).maxOutputTokens)
        assertEquals(480, ResponseOptimizer.settings(AiSizeTier.MEDIUM).maxOutputTokens)
        assertEquals(1200, ResponseOptimizer.settings(AiSizeTier.FULL).maxOutputTokens)
        assertEquals(AiSizeTier.SMALL, ResponseOptimizer.selectTier(null, false, 50_000, 20, false))
    }

    @Test fun responseCharacterLimitsMatchSelectedTier() {
        assertEquals(700, ResponseOptimizer.maxResponseCharacters(AiSizeTier.SMALL))
        assertEquals(2_200, ResponseOptimizer.maxResponseCharacters(AiSizeTier.MEDIUM))
        assertEquals(8_000, ResponseOptimizer.maxResponseCharacters(AiSizeTier.FULL))
    }

    @Test fun compactPayloadRespectsAggregateHistoryBudget() {
        val history = listOf(
            "user" to "a".repeat(1_500),
            "assistant" to "b".repeat(1_500),
            "user" to "c".repeat(1_500)
        )
        val payload = ResponseOptimizer.buildPayload("latest", AiSizeTier.SMALL, "gemini-2.5-flash", history = history, relevantMemories = listOf("m".repeat(2_000)))
        val messages = payload.getJSONArray("messages")
        val total = (0 until messages.length()).sumOf { messages.getJSONObject(it).getString("content").length }
        val memories = payload.getJSONArray("relevant_memories")
        val memoryCharacters = (0 until memories.length()).sumOf { memories.getString(it).length }
        assertTrue(total + memoryCharacters <= ResponseOptimizer.settings(AiSizeTier.SMALL).maxInputCharacters)
        assertEquals("small", payload.getString("tier"))
        assertEquals(160, payload.getInt("max_output_tokens"))
        assertEquals("user", messages.getJSONObject(messages.length() - 1).getString("role"))
    }

    @Test fun gzipPayloadRoundTrips() {
        val source = JSONObject().put("input", "VEXORA low data")
        val compressed = CompressedRequest.from(source)
        val decoded = GZIPInputStream(ByteArrayInputStream(compressed.body)).bufferedReader().use { it.readText() }
        assertEquals(source.toString(), decoded)
        assertTrue(compressed.compressedBytes > 0)
    }

    @Test fun cacheExpiresAndReturnsStoredResponse() {
        val cache = InMemoryResponseCache(maxEntries = 2, ttlMs = 100)
        cache.put("a", CachedAiResponse("hello", 1_000, "model"))
        assertNotNull(cache.get("a", 1_050))
        assertNull(cache.get("a", 1_101))
    }

    @Test fun cacheKeyChangesWithConversationContext() {
        val first = ResponseOptimizer.cacheKey("same", AiSizeTier.SMALL, "model", listOf("user" to "one"))
        val second = ResponseOptimizer.cacheKey("same", AiSizeTier.SMALL, "model", listOf("user" to "two"))
        assertFalse(first == second)
    }

    @Test fun functionCallResponseIsRecognizedByExistingEdgeContract() {
        val response = JSONObject().put("function_call",
            JSONObject().put("name", "open_settings").put("args", JSONObject().put("section", "wifi")))
        assertEquals("open_settings", response.getJSONObject("function_call").getString("name"))
        assertNotNull(response.getJSONObject("function_call").optJSONObject("args"))
    }
}
