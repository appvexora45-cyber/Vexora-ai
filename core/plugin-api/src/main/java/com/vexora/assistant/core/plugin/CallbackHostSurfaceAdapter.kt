package com.vexora.assistant.core.plugin

/** Small adapter helper for Compose, Views, desktop hosts, or another Android app. */
class CallbackHostSurfaceAdapter(
    override val hostId: String,
    private val onBind: suspend (pluginId: String, target: HostTarget, tier: SizeTier) -> BridgeResult,
    private val onUnbind: suspend (pluginId: String, target: HostTarget?) -> BridgeResult
) : HostSurfaceAdapter {
    override suspend fun bind(pluginId: String, target: HostTarget, tier: SizeTier): BridgeResult =
        onBind(pluginId, target, tier)

    override suspend fun unbind(pluginId: String, target: HostTarget?): BridgeResult =
        onUnbind(pluginId, target)
}
