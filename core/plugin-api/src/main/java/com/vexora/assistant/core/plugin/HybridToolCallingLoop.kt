package com.vexora.assistant.core.plugin

/** Model adapter: implement this with Gemini/OpenAI/etc. No provider SDK is required by the core. */
data class ModelToolCall(val pluginId: String, val arguments: Map<String, Any?>)
data class ModelTurn(val text: String? = null, val toolCalls: List<ModelToolCall> = emptyList())

interface ToolCallingModel {
    suspend fun respond(prompt: String, compactTools: Map<String, Any>, toolResults: List<PluginExecution>): ModelTurn
}

/** Offline-first orchestration with a bounded tool-use loop and an online fallback queue. */
class HybridToolCallingLoop(
    private val manager: PluginManager,
    private val model: ToolCallingModel,
    private val maxToolRounds: Int = 3
) {
    suspend fun run(prompt: String, context: PluginContext): String {
        if (!context.isOnline) {
            val local = manager.routeOffline(prompt, context)
            return local?.let(::resultText)
                ?: "Offline mode: is command ke liye local plugin match nahi mila. Online request ke liye internet reconnect karein."
        }
        manager.flushPending(context)
        val history = mutableListOf<PluginExecution>()
        repeat(maxToolRounds) {
            val turn = model.respond(prompt, manager.schemas(onlineOnly = true), history)
            if (turn.toolCalls.isEmpty()) return turn.text.orEmpty()
            for (call in turn.toolCalls) {
                val tool = call.arguments["tool"] as? String
                    ?: return "Tool call mein 'tool' name missing hai."
                val params = call.arguments["arguments"] as? Map<String, Any?> ?: emptyMap()
                val result = manager.execute(call.pluginId, mapOf("tool" to tool, "arguments" to params), context)
                history += PluginExecution(call.pluginId, tool, params, result)
            }
        }
        return "Tool-call limit complete. Results: " + history.joinToString(" | ") { resultText(it.result) }
    }

    private fun resultText(result: PluginResult): String = when (result) {
        is PluginResult.Success -> result.message
        is PluginResult.Failure -> result.message
        is PluginResult.PermissionRequired -> result.message
    }
}
