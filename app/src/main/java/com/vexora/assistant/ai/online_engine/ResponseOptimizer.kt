package com.vexora.assistant.ai.online_engine

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale

enum class AiSizeTier { SMALL, MEDIUM, FULL }
data class TierSettings(val maxOutputTokens: Int, val maxInputCharacters: Int, val responseStyle: String)

object ResponseOptimizer {
    fun settings(tier: AiSizeTier): TierSettings = when (tier) {
        AiSizeTier.SMALL -> TierSettings(160, 2_000, "concise")
        AiSizeTier.MEDIUM -> TierSettings(480, 8_000, "balanced")
        AiSizeTier.FULL -> TierSettings(1_200, 24_000, "detailed")
    }

    fun maxResponseCharacters(tier: AiSizeTier): Int = when (tier) {
        AiSizeTier.SMALL -> 700
        AiSizeTier.MEDIUM -> 2_200
        AiSizeTier.FULL -> 8_000
    }

    /** The shared SmallFirstSelector supplies requestedTier; absent an explicit tier, SMALL wins. */
    fun selectTier(
        requested: AiSizeTier?,
        isMetered: Boolean,
        downstreamKbps: Int?,
        recentLatencyMs: Long?,
        dataSaverEnabled: Boolean
    ): AiSizeTier {
        if (requested != null) return requested
        val constrained = isMetered || dataSaverEnabled ||
            (downstreamKbps != null && downstreamKbps < 1_500) ||
            (recentLatencyMs != null && recentLatencyMs > 1_200)
        return if (constrained) AiSizeTier.SMALL else AiSizeTier.SMALL
    }

    fun optimizePrompt(prompt: String, tier: AiSizeTier): String =
        prompt.trim().replace(Regex("\\s+"), " ").take(settings(tier).maxInputCharacters)

    fun buildPayload(
        prompt: String,
        tier: AiSizeTier,
        model: String,
        tools: List<AiToolDefinition> = emptyList(),
        history: List<Pair<String, String>> = emptyList(),
        relevantMemories: List<String> = emptyList(),
        timezone: String = "device local timezone"
    ): JSONObject {
        val limits = settings(tier)
        val boundedHistory = (history.ifEmpty { listOf("user" to prompt) }).takeLast(30)
        var remainingCharacters = limits.maxInputCharacters
        val compactHistory = boundedHistory.asReversed().mapNotNull { (role, content) ->
            if (remainingCharacters <= 0) return@mapNotNull null
            val safeContent = content.trim().replace(Regex("\\s+"), " ").take(remainingCharacters)
            if (safeContent.isBlank()) return@mapNotNull null
            remainingCharacters -= safeContent.length
            val safeRole = if (role.equals("assistant", true) || role.equals("model", true)) "assistant" else "user"
            safeRole to safeContent
        }.asReversed()
        val messages = JSONArray()
        compactHistory.forEach { (role, content) ->
            messages.put(JSONObject().put("role", role).put("content", content))
        }
        if (messages.length() == 0) {
            messages.put(JSONObject().put("role", "user").put("content", optimizePrompt(prompt, tier)))
        }
        val compactMemories = JSONArray()
        relevantMemories.take(6).forEach { memory ->
            if (remainingCharacters > 0) {
                val bounded = memory.trim().take(minOf(1_400, remainingCharacters))
                if (bounded.isNotBlank()) {
                    compactMemories.put(bounded)
                    remainingCharacters -= bounded.length
                }
            }
        }
        val payload = JSONObject().apply {
            put("messages", messages)
            put("tier", tier.name.lowercase(Locale.ROOT))
            put("max_output_tokens", limits.maxOutputTokens)
            put("response_style", limits.responseStyle)
            put("timezone", timezone.take(80))
            put("relevant_memories", compactMemories)
        }
        // Tool definitions remain server-owned and user-authorized; never trust client-supplied tools.
        return payload
    }

    fun parseReply(json: JSONObject): String {
        val direct = json.optString("reply").ifBlank {
            json.optString("output").ifBlank { json.optString("text") }
        }
        if (direct.isNotBlank()) return direct.trim()
        val output = json.optJSONArray("output")
        if (output != null) {
            val pieces = buildList {
                for (i in 0 until output.length()) {
                    val item = output.optJSONObject(i) ?: continue
                    item.optString("text").takeIf(String::isNotBlank)?.let(::add)
                    val content = item.optJSONArray("content")
                    if (content != null) for (j in 0 until content.length()) {
                        content.optJSONObject(j)?.optString("text")?.takeIf(String::isNotBlank)?.let(::add)
                    }
                }
            }
            if (pieces.isNotEmpty()) return pieces.joinToString("\n").trim()
        }
        return json.optString("message", "").trim()
    }

    fun cacheKey(
        prompt: String,
        tier: AiSizeTier,
        model: String,
        history: List<Pair<String, String>> = emptyList(),
        relevantMemories: List<String> = emptyList()
    ): String {
        val context = history.joinToString("|") { (role, content) -> "$role:$content" }
        val memory = relevantMemories.joinToString("|")
        val canonical = "$model|$tier|" + prompt.trim().lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ") + "|$context|$memory"
        return MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}

data class AiToolDefinition(val name: String, val description: String, val parametersJson: String)
data class AiToolCall(val id: String, val name: String, val argumentsJson: String)
interface AiToolRegistry {
    fun definitionsFor(prompt: String, tier: AiSizeTier): List<AiToolDefinition>
    suspend fun dispatch(call: AiToolCall): ToolDispatchResult
}
sealed interface ToolDispatchResult {
    data class Success(val output: String) : ToolDispatchResult
    data class Rejected(val reason: String) : ToolDispatchResult
}
