package com.vexora.assistant.core.plugin

import java.util.concurrent.CancellationException

/** One synchronized registry with shared enabled state for Hub and command execution. */
class PluginRegistry {
    private val plugins = LinkedHashMap<String, VexoraPlugin>()
    private val enabled = LinkedHashSet<String>()

    @Synchronized fun register(plugin: VexoraPlugin) {
        require(plugin.id.isNotBlank()) { "Plugin id cannot be blank" }
        require(plugin.name.isNotBlank()) { "Plugin name cannot be blank" }
        require(plugin.tools.map { it.name }.distinct().size == plugin.tools.size) { "Tool names must be unique inside plugin ${plugin.id}" }
        check(!plugins.containsKey(plugin.id)) { "Plugin already registered: ${plugin.id}" }
        plugins[plugin.id] = plugin
        enabled.add(plugin.id)
    }
    @Synchronized fun unregister(pluginId: String): VexoraPlugin? {
        enabled.remove(pluginId)
        return plugins.remove(pluginId)
    }
    @Synchronized fun find(pluginId: String): VexoraPlugin? = plugins[pluginId]
    @Synchronized fun all(): List<VexoraPlugin> = plugins.values.toList()
    @Synchronized fun tools(): List<Pair<VexoraPlugin, PluginTool>> = plugins.values.flatMap { p -> p.tools.map { p to it } }
    @Synchronized fun isRegistered(pluginId: String): Boolean = plugins.containsKey(pluginId)
    @Synchronized fun isEnabled(pluginId: String): Boolean = plugins.containsKey(pluginId) && enabled.contains(pluginId)
    @Synchronized fun setEnabledState(pluginId: String, value: Boolean): Boolean {
        if (!plugins.containsKey(pluginId)) return false
        if (value) enabled.add(pluginId) else enabled.remove(pluginId)
        return true
    }
    suspend fun executeSafely(pluginId: String, toolName: String, arguments: Map<String, String>, context: PluginExecutionContext): PluginResult {
        val plugin = synchronized(this) {
            if (!plugins.containsKey(pluginId)) return PluginResult.Failure("PLUGIN_NOT_FOUND", "Plugin register mein nahi mila: $pluginId")
            if (!enabled.contains(pluginId)) return PluginResult.Failure("PLUGIN_DISABLED", "Pehle Plugins Hub mein plugin enable karein.")
            plugins[pluginId]!!
        }
        if (plugin.tools.none { it.name == toolName }) return PluginResult.Failure("TOOL_NOT_FOUND", "Plugin $pluginId mein tool nahi mila: $toolName")
        return try { plugin.execute(toolName, arguments, context) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { PluginResult.Failure("PLUGIN_EXECUTION_FAILED", error.message ?: "Plugin execute nahi ho saka.") }
    }
}
