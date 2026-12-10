package com.vexora.assistant.core.plugin

import android.content.Context

/** Shared contract for local phone plugins and future online connectors. */
enum class PluginCategory { PHONE, ONLINE }
enum class PluginRiskLevel { LOW, MEDIUM, HIGH, CRITICAL }

data class PluginPermission(
    val name: String,
    val androidPermission: String? = null,
    val required: Boolean = true,
    val rationale: String
)

data class PluginToolInput(
    val name: String,
    val description: String,
    val type: String = "string",
    val required: Boolean = false,
    val enumValues: List<String> = emptyList()
)

data class PluginTool(
    val name: String,
    val description: String,
    val inputs: List<PluginToolInput> = emptyList(),
    val riskLevel: PluginRiskLevel = PluginRiskLevel.LOW
)

data class PluginExecutionContext(val appContext: Context)

/** A plugin reports errors as values so one plugin cannot crash the host app. */
sealed interface PluginResult {
    data class Success(
        val message: String,
        val data: Map<String, String> = emptyMap()
    ) : PluginResult

    data class PermissionRequired(
        val permissions: List<PluginPermission>,
        val message: String
    ) : PluginResult

    data class Failure(
        val code: String,
        val message: String,
        val recoverable: Boolean = true
    ) : PluginResult
}

interface VexoraPlugin {
    val id: String
    val name: String
    val icon: String
    val category: PluginCategory
    val description: String
    val permissions: List<PluginPermission>
    val tools: List<PluginTool>

    suspend fun onEnable() {}
    suspend fun onDisable() {}

    suspend fun execute(
        toolName: String,
        arguments: Map<String, String>,
        context: PluginExecutionContext
    ): PluginResult
}
