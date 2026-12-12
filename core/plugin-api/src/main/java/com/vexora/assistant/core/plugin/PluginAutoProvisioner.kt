package com.vexora.assistant.core.plugin

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

enum class PermissionDecision { GRANTED, NEEDS_USER_ACTION, DENIED }
fun interface PluginPermissionGate { suspend fun check(plugin: BasePlugin, tier: SizeTier): PermissionDecision }
interface AndroidPermissionAwarePlugin { val requiredAndroidPermissions: List<String> }
class AndroidPluginPermissionGate(private val context: Context) : PluginPermissionGate {
    override suspend fun check(plugin: BasePlugin, tier: SizeTier): PermissionDecision {
        val required = (plugin as? AndroidPermissionAwarePlugin)?.requiredAndroidPermissions.orEmpty()
        return if (required.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED })
            PermissionDecision.GRANTED else PermissionDecision.NEEDS_USER_ACTION
    }
}

data class ProvisionEvent(
    val action: ProvisionAction,
    val pluginId: String?,
    val status: String,
    val tier: SizeTier,
    val mode: RuntimeMode,
    val message: String,
    val target: HostTarget? = null,
    val requiredPermissions: List<String> = emptyList()
)
data class ProvisionReport(val success: Boolean, val pending: Boolean, val event: ProvisionEvent)
interface PluginLifecycleAware {
    suspend fun onProvisionStart(tier: SizeTier)
    suspend fun onProvisionStop()
}

/** Conversational start/attach/stop/status pipeline with offline queue and host-screen bridge. */
class PluginAutoProvisioner(
    context: Context,
    private val manager: PluginManager,
    private val selector: SmallFirstSelector,
    private val bridge: PluginHostBridge,
    private val permissionGate: PluginPermissionGate = PluginPermissionGate { _, _ -> PermissionDecision.GRANTED }
) {
    private val prefs = context.applicationContext.getSharedPreferences("vexora_provision_queue", Context.MODE_PRIVATE)
    private val parser = PluginCommandParser()

    suspend fun handle(prompt: String, signals: RuntimeSignals, channel: InputChannel = InputChannel.TEXT, selectedPluginId: String? = null): ProvisionReport? {
        val command = parser.parse(prompt, manager.all(), channel, selectedPluginId) ?: return null
        val selection = selector.select(signals, command.detailNeed)
        val report = provision(command, selection)
        bridge.publish(report.event)
        return report
    }

    suspend fun provision(command: PluginCommand, selection: Selection): ProvisionReport {
        if (command.action == ProvisionAction.STATUS) {
            val active = manager.all().filter { manager.isEnabled(it.id) }.joinToString { it.name }.ifBlank { "Koi plugin active nahi." }
            return report(command, selection, true, false, "STATUS", active)
        }
        val id = command.pluginId ?: return report(
            command, selection, false, false, "PLUGIN_REQUIRED",
            "Kaunsa plugin start/attach karna hai? Available: " + manager.all().joinToString { it.name }
        )
        val plugin = manager.find(id) ?: return report(command, selection, false, false, "PLUGIN_NOT_FOUND", "Plugin register nahi: $id")
        if (plugin.mode == PluginMode.ONLINE && selection.mode == RuntimeMode.OFFLINE) {
            enqueue(command)
            return report(command, selection, true, true, "PENDING", "Internet offline hai. Plugin action queue mein rakh diya; online hote hi retry hoga.")
        }
        if (selection.tier == SizeTier.SMALL && !plugin.isLightweight && command.action != ProvisionAction.STOP) {
            return report(command, selection, false, false, "LIGHTWEIGHT_ONLY", "SMALL mode mein yeh heavy plugin start nahi kiya. Detailed/full mode ya better resources par dobara try karein.")
        }
        if (command.action == ProvisionAction.STOP) {
            val detached = bridge.detach(id, command.target)
            if (plugin is PluginLifecycleAware) plugin.onProvisionStop()
            manager.setEnabled(id, false)
            val msg = if (detached is BridgeResult.Rejected) "Plugin disable kar diya. " + detached.reason else "Plugin stop/disable ho gaya."
            return report(command, selection, true, false, "STOPPED", msg)
        }

        // Never mark a plugin enabled or run its lifecycle until its declared permissions pass.
        when (permissionGate.check(plugin, selection.tier)) {
            PermissionDecision.NEEDS_USER_ACTION -> return report(command, selection, false, false, "PERMISSION_REQUIRED", "Permission prompt host UI se approve karna hoga.")
            PermissionDecision.DENIED -> return report(command, selection, false, false, "PERMISSION_DENIED", "Required permission deny hui; plugin start nahi hua.")
            PermissionDecision.GRANTED -> Unit
        }
        val wasEnabled = manager.isEnabled(id)
        if (command.action == ProvisionAction.ATTACH) {
            val target = command.target ?: HostTarget(HostTargetType.CURRENT_SCREEN)
            return when (val attached = bridge.attach(id, target, selection.tier)) {
                is BridgeResult.Attached -> try {
                    if (!wasEnabled) {
                        manager.setEnabled(id, true)
                        if (plugin is PluginLifecycleAware) plugin.onProvisionStart(selection.tier)
                    }
                    report(command, selection, true, false, "ATTACHED", attached.message, target)
                } catch (error: Exception) {
                    runCatching { bridge.detach(id, target) }
                    if (!wasEnabled) manager.setEnabled(id, false)
                    report(command, selection, false, false, "START_FAILED",
                        error.message ?: "Plugin attach lifecycle start nahi ho saka.", target)
                }
                is BridgeResult.Rejected -> report(command, selection, false, false, "HOST_NOT_READY", attached.reason, target)
                is BridgeResult.Detached -> report(command, selection, false, false, "ATTACH_FAILED", attached.message, target)
            }
        }
        return try {
            if (!wasEnabled) {
                manager.setEnabled(id, true)
                if (plugin is PluginLifecycleAware) plugin.onProvisionStart(selection.tier)
            }
            report(command, selection, true, false, "STARTED",
                plugin.name + " start/enable ho gaya (" + selection.tier + ").")
        } catch (error: Exception) {
            if (!wasEnabled) manager.setEnabled(id, false)
            report(command, selection, false, false, "START_FAILED",
                error.message ?: "Plugin lifecycle start nahi ho saka.")
        }
    }

    suspend fun flushPending(signals: RuntimeSignals): List<ProvisionReport> {
        if (signals.mode == RuntimeMode.OFFLINE) return emptyList()
        val queue = readQueue()
        val keep = JSONArray()
        val results = mutableListOf<ProvisionReport>()
        for (index in 0 until queue.length()) {
            val item = queue.optJSONObject(index) ?: continue
            val command = PluginCommand(
                action = ProvisionAction.valueOf(item.optString("action")),
                pluginId = item.optString("pluginId"),
                target = item.optString("targetType").takeIf { it.isNotBlank() }?.let {
                    HostTarget(HostTargetType.valueOf(it), item.optString("targetValue").takeIf { v -> v.isNotBlank() })
                },
                detailNeed = DetailNeed.valueOf(item.optString("detailNeed", DetailNeed.BRIEF.name))
            )
            val selection = selector.select(signals, command.detailNeed)
            val result = provision(command, selection)
            results += result
            if (!result.success || result.pending) keep.put(item)
        }
        prefs.edit().putString("queue", keep.toString()).apply()
        results.forEach { bridge.publish(it.event) }
        return results
    }

    fun pendingCount(): Int = readQueue().length()
    private fun enqueue(command: PluginCommand) {
        val queue = readQueue()
        queue.put(JSONObject().put("action", command.action.name).put("pluginId", command.pluginId)
            .put("targetType", command.target?.type?.name ?: "").put("targetValue", command.target?.value ?: "")
            .put("detailNeed", command.detailNeed.name).put("createdAt", System.currentTimeMillis()))
        prefs.edit().putString("queue", queue.toString()).apply()
    }
    private fun readQueue(): JSONArray = runCatching { JSONArray(prefs.getString("queue", "[]")) }.getOrElse { JSONArray() }
    private fun report(command: PluginCommand, selection: Selection, success: Boolean, pending: Boolean, status: String, message: String, target: HostTarget? = command.target): ProvisionReport {
        val required = (command.pluginId?.let(manager::find) as? AndroidPermissionAwarePlugin)?.requiredAndroidPermissions.orEmpty()
        return ProvisionReport(success, pending, ProvisionEvent(
            command.action, command.pluginId, status, selection.tier, selection.mode,
            message.take(selection.maxResponseChars), target, required
        ))
    }
}
