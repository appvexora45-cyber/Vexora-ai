package com.vexora.assistant.diagnostics

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.vexora.assistant.core.plugin.PluginCategory
import com.vexora.assistant.core.plugin.PluginExecutionContext
import com.vexora.assistant.core.plugin.PluginPermission
import com.vexora.assistant.core.plugin.PluginResult
import com.vexora.assistant.core.plugin.PluginRiskLevel
import com.vexora.assistant.core.plugin.PluginTool
import com.vexora.assistant.core.plugin.VexoraPlugin
import com.vexora.assistant.plugins.accessibility.VexoraAccessibilityService

/** Read-only device setup checks. Never changes permissions or system settings automatically. */
class DeviceReadinessPlugin(context: Context) : VexoraPlugin {
    private val app = context.applicationContext

    override val id = "assistant.device_readiness"
    override val name = "Device Readiness"
    override val icon = "shield-check"
    override val category = PluginCategory.PHONE
    override val description = "Checks Android permissions and setup needed by VEXORA features."
    override val permissions: List<PluginPermission> = emptyList()
    override val tools = listOf(
        PluginTool(
            "run_readiness_check",
            "Check microphone, camera, notifications, overlay, accessibility and battery settings.",
            riskLevel = PluginRiskLevel.LOW
        )
    )

    override suspend fun onEnable() = Unit

    override suspend fun execute(
        toolName: String,
        arguments: Map<String, String>,
        context: PluginExecutionContext
    ): PluginResult {
        if (toolName != "run_readiness_check") {
            return PluginResult.Failure("TOOL_NOT_FOUND", "Unknown device readiness tool.")
        }
        return runCatching {
            val pm = app.packageManager
            val items = mutableListOf<ReadinessItem>()
            val microphone = ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            items += ReadinessItem(
                "microphone", "Microphone",
                if (microphone) ReadinessState.READY else ReadinessState.ACTION_REQUIRED,
                if (microphone) "Permission granted." else "Allow microphone permission for voice commands and Live Voice."
            )

            val camera = ContextCompat.checkSelfPermission(app, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            val cameraExists = pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
            items += ReadinessItem(
                "camera", "Camera",
                when { !cameraExists -> ReadinessState.OPTIONAL; camera -> ReadinessState.READY; else -> ReadinessState.ACTION_REQUIRED },
                when { !cameraExists -> "This device reports no camera hardware."; camera -> "Permission granted."; else -> "Allow camera permission before opening Live Vision." }
            )

            val notificationsAllowed = (app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).areNotificationsEnabled()
            val postNotifications = Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            val notificationsReady = notificationsAllowed && postNotifications
            items += ReadinessItem(
                "notifications", "Notifications",
                if (notificationsReady) ReadinessState.READY else ReadinessState.ACTION_REQUIRED,
                if (notificationsReady) "Notifications are enabled." else "Enable app notifications so foreground-service status remains visible."
            )

            val overlay = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(app)
            items += ReadinessItem(
                "overlay", "Floating orb overlay",
                if (overlay) ReadinessState.READY else ReadinessState.OPTIONAL,
                if (overlay) "Overlay access is available." else "Allow display-over-other-apps if you want the floating orb."
            )

            val enabledServices = Settings.Secure.getString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            val serviceName = ComponentName(app, VexoraAccessibilityService::class.java).flattenToString()
            val accessibility = enabledServices.split(':').any { it.equals(serviceName, ignoreCase = true) }
            items += ReadinessItem(
                "accessibility", "Accessibility automation",
                if (accessibility) ReadinessState.READY else ReadinessState.OPTIONAL,
                if (accessibility) "VEXORA accessibility service is enabled." else "Enable VEXORA Accessibility in Android Settings only if you want screen automation."
            )

            val power = app.getSystemService(Context.POWER_SERVICE) as PowerManager
            val batteryOptimized = Build.VERSION.SDK_INT >= 23 && !power.isIgnoringBatteryOptimizations(app.packageName)
            items += ReadinessItem(
                "battery", "Background reliability",
                if (batteryOptimized) ReadinessState.OPTIONAL else ReadinessState.READY,
                if (batteryOptimized) "Battery optimization may delay background wake-word service; review system battery settings if it stops unexpectedly."
                else "Battery optimization exemption is active or not applicable."
            )

            PluginResult.Success(
                ReadinessReport.format(items),
                mapOf(
                    "ready" to items.count { it.state == ReadinessState.READY }.toString(),
                    "action_required" to items.count { it.state == ReadinessState.ACTION_REQUIRED }.toString(),
                    "optional" to items.count { it.state == ReadinessState.OPTIONAL }.toString()
                )
            )
        }.getOrElse { error ->
            PluginResult.Failure("READINESS_CHECK_FAILED", error.message ?: "Device checks could not be completed.")
        }
    }
}
