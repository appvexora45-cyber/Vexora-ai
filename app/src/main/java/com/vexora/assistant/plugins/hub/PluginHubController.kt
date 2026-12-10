package com.vexora.assistant.plugins.hub

import com.vexora.assistant.core.plugin.*

/** Hub and command router share one registry-owned enabled state. */
class PluginHubController(private val registry: PluginRegistry) {
    fun plugins() = registry.all()
    fun isEnabled(pluginId: String): Boolean = registry.isEnabled(pluginId)

    suspend fun setEnabled(pluginId: String, enabled: Boolean): Boolean {
        val plugin = registry.find(pluginId) ?: return false
        if (enabled == registry.isEnabled(pluginId)) return true
        return try {
            if (enabled) plugin.onEnable() else plugin.onDisable()
            registry.setEnabledState(pluginId, enabled)
        } catch (_: Exception) { false }
    }

    suspend fun executeTool(pluginId: String, toolName: String, arguments: Map<String, String>, context: PluginExecutionContext): PluginResult =
        registry.executeSafely(pluginId, toolName, arguments, context)
}
