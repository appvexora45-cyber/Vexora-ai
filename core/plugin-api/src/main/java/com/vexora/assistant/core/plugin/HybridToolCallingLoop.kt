package com.vexora.assistant.core.plugin

data class ModelToolCall(val pluginId: String, val arguments: Map<String, Any?>)
data class ModelTurn(val text: String? = null, val toolCalls: List<ModelToolCall> = emptyList())
interface ToolCallingModel {
    suspend fun respond(prompt: String, compactTools: Map<String, Any>, toolResults: List<PluginExecution>): ModelTurn
}

/** Size-tier-aware, bounded tool-use loop. */
class HybridToolCallingLoop(
    private val manager: PluginManager,
    private val model: ToolCallingModel,
    private val maxToolRounds: Int = 3,
    private val selector: SmallFirstSelector = SmallFirstSelector()
) {
    suspend fun run(prompt: String, context: PluginContext): String {
        val signals = RuntimeSignals(if (context.isOnline) NetworkQuality.NORMAL else NetworkQuality.OFFLINE)
        return run(prompt, context, signals, DetailNeed.BRIEF)
    }
    suspend fun run(prompt: String, context: PluginContext, signals: RuntimeSignals, need: DetailNeed = DetailNeed.BRIEF): String {
        val selection = selector.select(signals, need)
        if (!context.isOnline || selection.mode == RuntimeMode.OFFLINE) {
            val local = manager.routeOffline(prompt, context, lightweightOnly = selection.tier == SizeTier.SMALL)
            return (local?.let(::resultText) ?: "Offline mode: is command ke liye local plugin match nahi mila.").take(selection.maxResponseChars)
        }
        manager.flushPending(context)
        val history = mutableListOf<PluginExecution>()
        repeat(minOf(maxToolRounds, selection.maxToolRounds)) {
            val tools = manager.schemas(onlineOnly = true, lightweightOnly = selection.tier == SizeTier.SMALL)
            val turn = model.respond(prompt, tools, history)
            if (turn.toolCalls.isEmpty()) return turn.text.orEmpty().take(selection.maxResponseChars)
            for (call in turn.toolCalls) {
                val tool = call.arguments["tool"] as? String ?: return "Tool call mein 'tool' name missing hai."
                @Suppress("UNCHECKED_CAST")
                val params = call.arguments["arguments"] as? Map<String, Any?> ?: emptyMap()
                val result = if (selection.tier == SizeTier.SMALL && manager.find(call.pluginId)?.isLightweight != true) {
                    PluginResult.Failure("LIGHTWEIGHT_ONLY", "SMALL mode mein heavy plugin execute nahi kiya.")
                } else manager.execute(call.pluginId, mapOf("tool" to tool, "arguments" to params), context)
                history += PluginExecution(call.pluginId, tool, params, result)
            }
        }
        return ("Tool-call limit complete. Results: " + history.joinToString(" | ") { resultText(it.result) }).take(selection.maxResponseChars)
    }
    private fun resultText(result: PluginResult): String = when (result) {
        is PluginResult.Success -> result.message
        is PluginResult.Failure -> result.message
        is PluginResult.PermissionRequired -> result.message
    }
}
