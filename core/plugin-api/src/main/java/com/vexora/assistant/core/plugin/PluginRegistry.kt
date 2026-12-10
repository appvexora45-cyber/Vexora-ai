package com.vexora.assistant.core.plugin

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
}
