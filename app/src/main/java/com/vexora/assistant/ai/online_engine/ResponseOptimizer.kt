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
    /** SMALL is the safe default; explicitly requested MEDIUM/FULL are respected. */
    fun selectTier(requested: AiSizeTier?, isMetered: Boolean, downstreamKbps: Int?, recentLatencyMs: Long?, dataSaverEnabled: Boolean): AiSizeTier {
        if (requested != null) return requested
        val slow = (downstreamKbps != null && downstreamKbps < 1_500) || (recentLatencyMs != null && recentLatencyMs > 1_200)
        return if (isMetered || dataSaverEnabled || slow) AiSizeTier.SMALL else AiSizeTier.SMALL
    }
    fun optimizePrompt(prompt: String, tier: AiSizeTier): String =
        prompt.trim().replace(Regex("\\s+"), " ").take(settings(tier).maxInputCharacters)
    fun buildPayload(prompt: String, tier: AiSizeTier, model: String, tools: List<AiToolDefinition> = emptyList()): JSONObject {
        val limits = settings(tier)
        return JSONObject().apply {
            put("model", model); put("input", optimizePrompt(prompt, tier))
            put("tier", tier.name.lowercase(Locale.ROOT)); put("max_output_tokens", limits.maxOutputTokens)
            put("response_style", limits.responseStyle); put("stream", false)
            if (tools.isNotEmpty()) put("tools", JSONArray().apply {
                tools.forEach { tool -> put(JSONObject().apply {
                    put("name", tool.name); put("description", tool.description); put("parameters", JSONObject(tool.parametersJson))
                }) }
            })
        }
    }
    fun parseReply(json: JSONObject): String {
        val direct = json.optString("reply").ifBlank { json.optString("output").ifBlank { json.optString("text") } }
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
        return json.optString("message", "The server returned no readable answer.").trim()
    }
    fun cacheKey(prompt: String, tier: AiSizeTier, model: String): String {
        val canonical = "$model|$tier|"+prompt.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        return MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }
}
data class AiToolDefinition(val name: String, val description: String, val parametersJson: String)
data class AiToolCall(val id: String, val name: String, val argumentsJson: String)
/** Expose only approved plugin tools; host code validates and dispatches returned calls. */
interface AiToolRegistry {
    fun definitionsFor(prompt: String, tier: AiSizeTier): List<AiToolDefinition>
    suspend fun dispatch(call: AiToolCall): ToolDispatchResult
}
sealed interface ToolDispatchResult {
    data class Success(val output: String) : ToolDispatchResult
    data class Rejected(val reason: String) : ToolDispatchResult
}
