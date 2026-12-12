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
    private val adapters = linkedMapOf<String, HostSurfaceAdapter>()
    private val listeners = linkedSetOf<(ProvisionEvent) -> Unit>()
    private val bindings = linkedMapOf<String, MutableList<Pair<String, HostTarget>>>()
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
        val result = adapter.bind(pluginId, target, tier)
        if (result is BridgeResult.Attached) synchronized(this) {
            val list = bindings.getOrPut(pluginId) { mutableListOf() }
            val binding = hostId to target
            if (binding !in list) list += binding
        }
        return result
    }
    override suspend fun detach(pluginId: String, target: HostTarget?): BridgeResult {
        val selected = synchronized(this) {
            val all = bindings[pluginId] ?: return@synchronized emptyList()
            val matches = if (target == null) all.toList() else all.filter { it.second == target }
            matches.forEach { all.remove(it) }
            if (all.isEmpty()) bindings.remove(pluginId)
            matches
        }
        if (selected.isEmpty()) return BridgeResult.Detached("Is plugin ki active host binding nahi thi.")
        var failure: String? = null
        selected.forEach { (hostId, boundTarget) ->
            val adapter = synchronized(this) { adapters[hostId] }
            if (adapter == null) failure = "Host adapter '$hostId' ab register nahi."
            else when (val result = adapter.unbind(pluginId, boundTarget)) {
                is BridgeResult.Rejected -> failure = result.reason
                else -> Unit
            }
        }
        return if (failure != null) BridgeResult.Rejected(failure!!) else BridgeResult.Detached()
    }
    override fun publish(event: ProvisionEvent) {
        synchronized(this) { listeners.toList() }.forEach { listener -> runCatching { listener(event) } }
    }
}
