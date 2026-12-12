package com.vexora.assistant.plugins.modular.device_control

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.Settings
import com.vexora.assistant.core.plugin.*
import com.vexora.assistant.plugins.torch.TorchPlugin

/** Android limits Wi-Fi/Bluetooth toggling for ordinary apps; this plugin opens system controls instead. */
class DeviceControlPlugin(context: Context) : BasePlugin {
    private val app = context.applicationContext
    private val torch = TorchPlugin(app)
    override val id = "device_control"
    override val name = "Device Control"
    override val description = "Offline Android actions: flashlight, Wi-Fi/Bluetooth settings and alarm creation."
    override val mode = PluginMode.OFFLINE
    override val inputSchema = mapOf(
        "flashlight_on" to PluginInputSchema(),
        "flashlight_off" to PluginInputSchema(),
        "wifi_settings" to PluginInputSchema(),
        "bluetooth_settings" to PluginInputSchema(),
        "create_alarm" to PluginInputSchema(mapOf("hour" to PluginParameter("hour", description = "0-23", required = true), "minutes" to PluginParameter("minutes", description = "0-59", required = true), "message" to PluginParameter("message", description = "Alarm label")) , listOf("hour", "minutes"))
    )
    override val offlineKeywords = mapOf(
        "flashlight_on" to listOf("flashlight on", "torch on", "torch jalao", "light on"),
        "flashlight_off" to listOf("flashlight off", "torch off", "torch band"),
        "wifi_settings" to listOf("wifi settings", "wi-fi settings"),
        "bluetooth_settings" to listOf("bluetooth settings"),
        "create_alarm" to listOf("set alarm", "alarm lagao", "alarm banao")
    )

    override suspend fun execute(params: Map<String, Any?>, context: PluginContext): PluginResult {
        val tool = params["tool"] as? String ?: return PluginResult.Failure("TOOL_REQUIRED", "Device action tool missing hai.")
        val args = params["arguments"] as? Map<*, *> ?: emptyMap<Any, Any>()
        return when (tool) {
            "flashlight_on", "flashlight_off" -> torch.execute(if (tool == "flashlight_on") "torch_on" else "torch_off", emptyMap(), PluginExecutionContext(app))
            "wifi_settings" -> openSettings(Settings.Panel.ACTION_INTERNET_CONNECTIVITY, "Wi-Fi settings khol di.")
            "bluetooth_settings" -> openSettings(Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth settings khol di.")
            "create_alarm" -> {
                val hour = (args["hour"] as? Number)?.toInt() ?: return PluginResult.Failure("INVALID_TIME", "Alarm hour required hai.")
                val minute = (args["minutes"] as? Number)?.toInt() ?: return PluginResult.Failure("INVALID_TIME", "Alarm minutes required hain.")
                if (hour !in 0..23 || minute !in 0..59) return PluginResult.Failure("INVALID_TIME", "Alarm time valid nahi.")
                val intent = Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, hour).putExtra(AlarmClock.EXTRA_MINUTES, minute).putExtra(AlarmClock.EXTRA_MESSAGE, args["message"]?.toString() ?: "VEXORA Alarm").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (intent.resolveActivity(app.packageManager) == null) PluginResult.Failure("NO_ALARM_APP", "Alarm app nahi mili.")
                else { app.startActivity(intent); PluginResult.Success("Alarm screen khol di; save karne se pehle time confirm karein.") }
            }
            else -> PluginResult.Failure("UNKNOWN_TOOL", "Unknown device action: $tool")
        }
    }

    private fun openSettings(action: String, message: String): PluginResult = try {
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        app.startActivity(intent)
        PluginResult.Success(message)
    } catch (error: Exception) { PluginResult.Failure("SETTINGS_FAILED", error.message ?: "Settings nahi khul sakin.") }
}
