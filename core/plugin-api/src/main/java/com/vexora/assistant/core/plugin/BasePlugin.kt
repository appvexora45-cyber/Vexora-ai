package com.vexora.assistant.core.plugin

import android.content.Context

enum class PluginMode { OFFLINE, ONLINE, HYBRID }

data class PluginParameter(
    val name: String,
    val type: String = "string",
    val description: String,
    val required: Boolean = false,
    val enum: List<String> = emptyList()
)

/** Compact JSON-schema-like contract shared by local routing and remote tool calling. */
data class PluginInputSchema(
    val properties: Map<String, PluginParameter> = emptyMap(),
    val required: List<String> = emptyList()
)

data class PluginContext(
    val appContext: Context,
    val isOnline: Boolean,
    val userId: String? = null
)

data class PluginExecution(
    val pluginId: String,
    val toolName: String,
    val params: Map<String, Any?>,
    val result: PluginResult
)

interface BasePlugin {
    val id: String
    val name: String
    val description: String
    val mode: PluginMode
    val inputSchema: Map<String, PluginInputSchema>
    val offlineKeywords: Map<String, List<String>> get() = emptyMap()
    /** Plugins may opt out of SMALL-tier automatic startup. */
    val isLightweight: Boolean get() = true
    suspend fun execute(params: Map<String, Any?>, context: PluginContext): PluginResult
}
