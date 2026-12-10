package com.vexora.assistant.core.plugin

/**
 * Har feature apne plugin package mein rahega.
 * App sirf interface ke zariye plugin ko register/use karegi.
 */
interface VexoraPlugin {
    val id: String
    val displayName: String
    val version: String get() = "1.0.0"
    suspend fun onEnable() {}
    suspend fun onDisable() {}
}

class VexoraPluginRegistry {
    private val plugins = linkedMapOf<String, VexoraPlugin>()

    fun register(plugin: VexoraPlugin) {
        require(plugin.id.isNotBlank()) { "Plugin id cannot be blank" }
        plugins[plugin.id] = plugin
    }

    fun find(id: String): VexoraPlugin? = plugins[id]
    fun all(): List<VexoraPlugin> = plugins.values.toList()
}
