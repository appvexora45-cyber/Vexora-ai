package com.vexora.assistant.plugins.applauncher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import com.vexora.assistant.core.plugin.*

class AppLauncherPlugin(context: Context) : VexoraPlugin {
    private val app = context.applicationContext
    override val id = "phone.app_launcher"
    override val name = "App Launcher"
    override val icon = "app-window"
    override val category = PluginCategory.PHONE
    override val description = "Installed apps ko display name ya package name se launch karein."
    override val permissions = emptyList<PluginPermission>()
    override val tools = listOf(
        PluginTool("open_app", "Installed app ko naam ya package se kholein.", listOf(PluginToolInput("app", "App name or package", required = true)), PluginRiskLevel.LOW),
        PluginTool("list_apps", "Launchable apps ki list dein.", riskLevel = PluginRiskLevel.LOW),
        PluginTool("open_system_settings", "Android system settings kholein.", riskLevel = PluginRiskLevel.LOW),
        PluginTool("open_wifi_settings", "Android Wi-Fi settings kholein.", riskLevel = PluginRiskLevel.LOW)
    )
    override suspend fun execute(toolName: String, arguments: Map<String, String>, context: PluginExecutionContext): PluginResult =
        when (toolName) {
            "open_app" -> open(arguments["app"].orEmpty())
            "list_apps" -> list()
            "open_system_settings" -> openSettings(false)
            "open_wifi_settings" -> openSettings(true)
            else -> PluginResult.Failure("UNKNOWN_TOOL", "App launcher tool nahi mila: $toolName")
        }
    fun open(query: String): PluginResult {
        val target = query.trim()
        if (target.isBlank()) return PluginResult.Failure("APP_REQUIRED", "App ka naam batayein.")
        val pm = app.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val matches = runCatching { pm.queryIntentActivities(launcher, PackageManager.MATCH_ALL) }
            .getOrElse { return PluginResult.Failure("APP_QUERY_FAILED", "Android app list access nahi de raha.") }
        val candidates = matches.map { LaunchableApp(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
        val selected = AppLaunchMatcher.find(candidates, target)
            ?: return PluginResult.Failure("APP_NOT_FOUND_OR_HIDDEN", "App installed nahi, launchable nahi, ya Android ne package visibility se hide ki hai: $target")
        val launchIntent = pm.getLaunchIntentForPackage(selected.packageName)
            ?: return PluginResult.Failure("APP_NOT_LAUNCHABLE", "Is app ka launcher activity available nahi.")
        return try {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            app.startActivity(launchIntent)
            PluginResult.Success("${selected.label} open ho rahi hai.")
        } catch (e: Exception) { PluginResult.Failure("APP_LAUNCH_FAILED", e.message ?: "App open nahi ho saki.") }
    }
    fun openSettings(wifi: Boolean): PluginResult {
        val action = if (wifi) Settings.ACTION_WIFI_SETTINGS else Settings.ACTION_SETTINGS
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            if (intent.resolveActivity(app.packageManager) == null) PluginResult.Failure("SETTINGS_NOT_FOUND", "Required Android settings screen nahi mili.")
            else { app.startActivity(intent); PluginResult.Success(if (wifi) "Wi-Fi settings khol di." else "Android settings khol di.") }
        } catch (e: Exception) { PluginResult.Failure("SETTINGS_OPEN_FAILED", e.message ?: "Settings nahi khul sakin.") }
    }

    fun list(): PluginResult {
        val pm = app.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val names = runCatching { pm.queryIntentActivities(launcher, PackageManager.MATCH_ALL).map { it.loadLabel(pm).toString() }.distinct().sorted() }
            .getOrElse { return PluginResult.Failure("APP_QUERY_FAILED", "Installed apps ki list nahi mil saki.") }
        return PluginResult.Success("Launchable apps: " + names.joinToString(", "), mapOf("apps" to names.joinToString("|")))
    }
}
