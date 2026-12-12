package com.vexora.assistant.core.plugin

interface PluginHostBridge {
    suspend fun attach(pluginId: String, target: HostTarget, tier: SizeTier): BridgeResult
    suspend fun detach(pluginId: String, target: HostTarget? = null): BridgeResult
    fun publish(event: ProvisionEvent)
}
sealed interface BridgeResult {
    data class Attached(val message: String = "Plugin host surface se attach ho gaya.") : BridgeResult
    data class Detached(val message: String = "Plugin host surface se detach ho gaya.") : BridgeResult
    data class Rejected(val reason: String) : BridgeResult
}
interface HostSurfaceAdapter {
    val hostId: String
    suspend fun bind(pluginId: String, target: HostTarget, tier: SizeTier): BridgeResult
    suspend fun unbind(pluginId: String, target: HostTarget?): BridgeResult
}

/** Host applications register their own screen/app adapters; no engine edits are needed. */
class MultiplexPluginHostBridge : PluginHostBridge {
    private val adapters = LinkedMapOf<String, HostSurfaceAdapter>()
    private val listeners = LinkedHashSet<(ProvisionEvent) -> Unit>()
    @Synchronized fun register(adapter: HostSurfaceAdapter) { adapters[adapter.hostId] = adapter }
    @Synchronized fun unregister(hostId: String) { adapters.remove(hostId) }
    @Synchronized fun addListener(listener: (ProvisionEvent) -> Unit) { listeners += listener }
    @Synchronized fun removeListener(listener: (ProvisionEvent) -> Unit) { listeners -= listener }

    override suspend fun attach(pluginId: String, target: HostTarget, tier: SizeTier): BridgeResult {
        val hostId = when (target.type) {
            HostTargetType.CURRENT_SCREEN -> "screen"
            HostTargetType.CURRENT_APP -> "app"
            HostTargetType.NAMED_TARGET -> target.value.orEmpty()
        }
        val adapter = synchronized(this) { adapters[hostId] }
            ?: return BridgeResult.Rejected("Host adapter '$hostId' register nahi. Host app ko HostSurfaceAdapter dena hoga.")
        return adapter.bind(pluginId, target, tier)
    }
    override suspend fun detach(pluginId: String, target: HostTarget?): BridgeResult {
        val hostId = when (target?.type) {
            HostTargetType.CURRENT_APP -> "app"
            HostTargetType.NAMED_TARGET -> target.value.orEmpty()
            else -> "screen"
        }
        val adapter = synchronized(this) { adapters[hostId] }
            ?: return BridgeResult.Rejected("Host adapter '$hostId' register nahi.")
        return adapter.unbind(pluginId, target)
    }
    override fun publish(event: ProvisionEvent) {
        synchronized(this) { listeners.toList() }.forEach { listener -> runCatching { listener(event) } }
    }
}
