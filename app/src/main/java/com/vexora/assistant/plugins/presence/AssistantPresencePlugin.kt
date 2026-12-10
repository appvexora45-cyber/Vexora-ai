package com.vexora.assistant.plugins.presence

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.vexora.assistant.core.overlay.FloatingOrbService
import com.vexora.assistant.media.LiveMediaActivity
import com.vexora.assistant.core.voice.WakeWordService
import com.vexora.assistant.core.plugin.*

/** User-controlled background listening and floating launcher controls. */
class AssistantPresencePlugin(context: Context) : VexoraPlugin {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override val id = "phone.assistant_presence"
    override val name = "Assistant Presence"
    override val icon = "🎙️"
    override val category = PluginCategory.PHONE
    override val description = "Wake-word background listening aur floating VEXORA orb ko control karta hai."
    override val permissions = listOf(
        PluginPermission("Microphone", Manifest.permission.RECORD_AUDIO, true, "Wake word sunne ke liye microphone access."),
        PluginPermission("Notifications", Manifest.permission.POST_NOTIFICATIONS, Build.VERSION.SDK_INT >= 33, "Foreground listening ka persistent notification."),
        PluginPermission("Display over other apps", Settings.ACTION_MANAGE_OVERLAY_PERMISSION, false, "Floating orb ko doosri apps ke upar dikhane ke liye.")
    )
    override val tools = listOf(
        PluginTool("start_background_listening", "Hey VEXORA wake-word listener start karein.", riskLevel = PluginRiskLevel.MEDIUM),
        PluginTool("pause_background_listening", "Wake-word listener pause karein."),
        PluginTool("stop_background_listening", "Foreground listener band karein."),
        PluginTool("toggle_floating_orb", "Floating VEXORA orb on/off karein.", listOf(PluginToolInput("enabled", "true ya false", required = true)), riskLevel = PluginRiskLevel.MEDIUM),
        PluginTool("presence_status", "Wake word aur floating orb ka status dekhein."),
        PluginTool("open_live_media", "Camera preview, frame capture aur consent-based screen sharing kholein.", riskLevel = PluginRiskLevel.MEDIUM)
    )

    override suspend fun onDisable() {
        app.stopService(Intent(app, WakeWordService::class.java).setAction(WakeWordService.ACTION_STOP))
        app.stopService(Intent(app, FloatingOrbService::class.java).setAction(FloatingOrbService.ACTION_STOP))
        prefs.edit().putBoolean(KEY_WAKE, false).putBoolean(KEY_ORB, false).apply()
    }

    override suspend fun execute(
        toolName: String,
        arguments: Map<String, String>,
        context: PluginExecutionContext
    ): PluginResult {
        return when (toolName) {
            "start_background_listening" -> startListening()
            "pause_background_listening" -> {
                app.startService(Intent(app, WakeWordService::class.java).setAction(WakeWordService.ACTION_PAUSE))
                PluginResult.Success("Wake-word listening pause kar di.")
            }
            "stop_background_listening" -> {
                app.startService(Intent(app, WakeWordService::class.java).setAction(WakeWordService.ACTION_STOP))
                prefs.edit().putBoolean(KEY_WAKE, false).apply()
                PluginResult.Success("Background listening band kar di.")
            }
            "toggle_floating_orb" -> setOrb(arguments["enabled"].equals("true", true))
             "open_live_media" -> runCatching {\n                app.startActivity(Intent(app, LiveMediaActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))\n                PluginResult.Success(\"Live media controls khol diye. Camera aur screen sharing har session mein user consent maangte hain.\")\n            }.getOrElse { PluginResult.Failure(\"LIVE_MEDIA_START_FAILED\", it.message ?: \"Live media screen nahi khul saki.\") }\n            \"presence_status\" -> PluginResult.Success(
                "Wake word: ${if (prefs.getBoolean(KEY_WAKE, false)) "enabled" else "off"}; Floating orb: ${if (prefs.getBoolean(KEY_ORB, false)) "enabled" else "off"}."
            )
            else -> PluginResult.Failure("UNKNOWN_TOOL", "Assistant Presence tool nahi mila: $toolName")
        }
    }

    private fun startListening(): PluginResult {
        val missing = mutableListOf<PluginPermission>()
        if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            missing += permissions.first()
        }
        if (Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            missing += permissions[1]
        }
        if (missing.isNotEmpty()) return PluginResult.PermissionRequired(missing, "Wake-word service ke liye pehle permissions allow karein.")
        return runCatching {
            val intent = Intent(app, WakeWordService::class.java).setAction(WakeWordService.ACTION_RESUME)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) app.startForegroundService(intent) else app.startService(intent)
            prefs.edit().putBoolean(KEY_WAKE, true).apply()
            PluginResult.Success("Background wake-word listening shuru ho gayi. “Hey VEXORA” bolein.")
        }.getOrElse {
            PluginResult.Failure("FOREGROUND_SERVICE_START_FAILED", it.message ?: "Android ne background microphone service start nahi hone di.")
        }
    }

    private fun setOrb(enabled: Boolean): PluginResult {
        if (!enabled) {
            app.startService(Intent(app, FloatingOrbService::class.java).setAction(FloatingOrbService.ACTION_STOP))
            prefs.edit().putBoolean(KEY_ORB, false).apply()
            return PluginResult.Success("Floating orb band kar diya.")
        }
        if (!Settings.canDrawOverlays(app)) {
            val settingsIntent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${app.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                app.startActivity(settingsIntent)
                PluginResult.Failure("OVERLAY_PERMISSION_REQUIRED", "Display over other apps permission allow karein, phir Plugins Hub se dobara enable karein.")
            }.getOrElse { PluginResult.Failure("OVERLAY_SETTINGS_FAILED", "Overlay permission settings nahi khul sakin.") }
        }
        return runCatching {
            app.startService(Intent(app, FloatingOrbService::class.java))
            prefs.edit().putBoolean(KEY_ORB, true).apply()
            PluginResult.Success("Floating VEXORA orb active hai.")
        }.getOrElse { PluginResult.Failure("OVERLAY_START_FAILED", it.message ?: "Floating orb start nahi ho saka.") }
    }

    companion object {
        private const val PREFS = "vexora_background_controls"
        private const val KEY_WAKE = "wake_word_enabled"
        private const val KEY_ORB = "floating_orb_enabled"
    }
}
