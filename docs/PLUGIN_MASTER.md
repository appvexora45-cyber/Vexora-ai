# VEXORA Plugin Master: Small-First + Conversational Provisioning

## Lifecycle

`TEXT / VOICE transcript` -> `PluginCommandParser` -> `SmallFirstSelector` -> plugin/mode/permission checks -> `PluginManager` enable state -> optional `PluginHostBridge.attach/bind` -> `ProvisionEvent` -> chat/UI status.

- START enables a registered plugin.
- ATTACH enables it, checks permission, then asks the host adapter to bind it to CURRENT_SCREEN, CURRENT_APP or NAMED_TARGET.
- STOP asks the host adapter to unbind and disables the plugin.
- STATUS lists enabled plugins.
- An ONLINE plugin requested offline is queued in app-private SharedPreferences and retried by `flushPending()` after connectivity returns.

## Size policy

`SMALL` is the default. Offline/slow network, Data Saver, <=15% daily data remaining, <=20% battery or <=15% available RAM force SMALL. MEDIUM requires a normal/fast connection and a NORMAL detail request. FULL requires an explicit detailed request plus a fast connection and healthy battery/RAM/data budget. SMALL refuses plugins whose `isLightweight` is false.

Android does not expose a universal reliable "daily data remaining" figure. Supply that value from your own carrier/data-budget tracker through `AndroidRuntimeSignalsProvider.sample(dailyDataRemainingPercent = ...)`.

## Host / embeddable SDK

The core deliberately does not pretend it can inject UI into arbitrary third-party apps. A host app must register a `HostSurfaceAdapter` for `screen`, `app`, or a named host id. This keeps embedding permissioned and host-controlled.

Example from an Activity/Compose host:

```kotlin
val app = application as VexoraApplication
app.pluginSdk.registerHost(object : HostSurfaceAdapter {
    override val hostId = "screen"

    override suspend fun bind(pluginId: String, target: HostTarget, tier: SizeTier): BridgeResult {
        // Update your Compose state / plugin panel here.
        withContext(Dispatchers.Main) { pluginPanelState.value = pluginId to tier }
        return BridgeResult.Attached("Attached to current screen")
    }

    override suspend fun unbind(pluginId: String, target: HostTarget?): BridgeResult {
        withContext(Dispatchers.Main) { pluginPanelState.value = null }
        return BridgeResult.Detached()
    }
})
```

Register `app` and named adapters the same way. If no adapter exists, ATTACH returns HOST_NOT_READY instead of claiming success.

External plugin modules implement `VexoraPluginModule` and return `BasePlugin` implementations. Install with `app.pluginSdk.install(module)`; this is compile-time/module discovery, not arbitrary APK downloading or code execution.

## Voice-ready command entry

`PluginCommandParser.parse(text, plugins, InputChannel.VOICE)` accepts STT text exactly like typed text. MainActivity's voice transcript entry now passes `InputChannel.VOICE`. The parser supports:
- `start plugin Device Control` / `Device Control chalu karo`
- `attach Device Control to this screen`
- `support Local Notes Vault with current app`
- `stop Device Control`
- `plugin status`

A selected plugin id can be passed for short commands such as "chalao".

## Permission flow

The app composition root uses `AndroidPluginPermissionGate`. Plugins that need Android runtime permissions implement `AndroidPermissionAwarePlugin`. If permission is missing, provisioning returns PERMISSION_REQUIRED; the Activity/host UI must launch the relevant permission request and retry the same command after grant. The core never silently bypasses Android permission prompts.

## Starter integration

`VexoraApplication` exposes `hybridPluginManager`, `smallFirstSelector`, `runtimeSignalsProvider`, `pluginHostBridge`, `pluginAutoProvisioner` and `pluginSdk`. MainActivity routes recognized START/ATTACH/STOP/STATUS commands through the provisioner before ordinary chat processing.

## Branching

Keep each external plugin in its own Gradle module under `plugins/<plugin_id>/`, implement `BasePlugin`, and register its module in the app composition root or through `VexoraPluginSdk.install`. Avoid editing the core for new plugin features.
