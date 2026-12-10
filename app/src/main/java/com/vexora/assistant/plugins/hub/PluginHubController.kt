package com.vexora.assistant.plugins.hub

import com.vexora.assistant.core.plugin.PluginExecutionContext
import com.vexora.assistant.core.plugin.PluginRegistry
import com.vexora.assistant.core.plugin.PluginResult

/**
 * UI-facing adapter for the shared registry. Registration determines visibility;
 * this state holder controls whether Hub-triggered executions are allowed.
 */
class PluginHubController(private val registry: PluginRegistry) {
    private val enabledPlugins = registry.all().map { it.id }.toMutableSet()

    fun plugins() = registry.all()

    fun isEnabled(pluginId: String): Boolean =
        registry.isRegistered(pluginId) && enabledPlugins.contains(pluginId)

    suspend fun setEnabled(pluginId: String, enabled: Boolean): Boolean {
        val plugin = registry.find(pluginId) ?: return false
        if (enabled == isEnabled(pluginId)) return true
        return try {
            if (enabled) {
                plugin.onEnable()
                enabledPlugins.add(pluginId)
            } else {
                plugin.onDisable()
                enabledPlugins.remove(pluginId)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun executeTool(
        pluginId: String,
        toolName: String,
        arguments: Map<String, String>,
        context: PluginExecutionContext
    ): PluginResult {
        if (!isEnabled(pluginId)) {
            return PluginResult.Failure(
                code = "PLUGIN_DISABLED",
                message = "Pehle Plugins Hub mein plugin enable karein."
            )
        }
        return registry.executeSafely(pluginId, toolName, arguments, context)
    }
}
