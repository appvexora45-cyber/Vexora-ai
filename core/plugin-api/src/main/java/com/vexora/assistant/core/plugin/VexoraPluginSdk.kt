package com.vexora.assistant.core.plugin

interface VexoraPluginModule {
    val moduleId: String
    fun createPlugins(): List<BasePlugin>
}

/** Small embeddable facade: external modules register plugins and host surfaces independently. */
class VexoraPluginSdk(
    val manager: PluginManager,
    val provisioner: PluginAutoProvisioner,
    val hostBridge: MultiplexPluginHostBridge
) {
    fun install(module: VexoraPluginModule) { manager.discover(module.createPlugins()) }
    fun registerHost(adapter: HostSurfaceAdapter) { hostBridge.register(adapter) }
    fun unregisterHost(hostId: String) { hostBridge.unregister(hostId) }
}
