package com.vexora.assistant.core.plugin

import java.util.concurrent.CancellationException

/** One registry for phone plugins and future online connectors. */
class PluginRegistry {
    private val plugins = LinkedHashMap<String, VexoraPlugin>()

    @Synchronized
    fun register(plugin: VexoraPlugin) {
        require(plugin.id.isNotBlank()) { "Plugin id cannot be blank" }
        require(plugin.name.isNotBlank()) { "Plugin name cannot be blank" }
        require(plugin.tools.map { it.name }.distinct().size == plugin.tools.size) {
            "Tool names must be unique inside plugin ${plugin.id}"
        }
        check(!plugins.containsKey(plugin.id)) {
            "Plugin already registered: ${plugin.id}"
        }
        plugins[plugin.id] = plugin
    }

    @Synchronized
    fun unregister(pluginId: String): VexoraPlugin? = plugins.remove(pluginId)

    @Synchronized
    fun find(pluginId: String): VexoraPlugin? = plugins[pluginId]

    @Synchronized
    fun all(): List<VexoraPlugin> = plugins.values.toList()

    @Synchronized
    fun tools(): List<Pair<VexoraPlugin, PluginTool>> =
        plugins.values.flatMap { plugin -> plugin.tools.map { plugin to it } }

    @Synchronized
    fun isRegistered(pluginId: String): Boolean = plugins.containsKey(pluginId)

    /** Executes one tool without allowing an ordinary plugin exception to crash VEXORA. */
    suspend fun executeSafely(
        pluginId: String,
        toolName: String,
        arguments: Map<String, String>,
        context: PluginExecutionContext
    ): PluginResult {
        val plugin = find(pluginId) ?: return PluginResult.Failure(
            code = "PLUGIN_NOT_FOUND",
            message = "Plugin register mein nahi mila: $pluginId"
        )
        if (plugin.tools.none { it.name == toolName }) {
            return PluginResult.Failure(
                code = "TOOL_NOT_FOUND",
                message = "Plugin $pluginId mein tool nahi mila: $toolName"
            )
        }
        return try {
            plugin.execute(toolName, arguments, context)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            PluginResult.Failure(
                code = "PLUGIN_EXECUTION_FAILED",
                message = error.message ?: "Plugin execute nahi ho saka."
            )
        }
    }
}
