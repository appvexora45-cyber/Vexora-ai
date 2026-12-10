package com.vexora.assistant.plugins.deviceactions

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.vexora.assistant.core.plugin.*

/**
 * Safe Android hand-off actions. Calls open the system dialer and SMS opens the
 * user's messaging composer; VEXORA never places calls or sends messages silently.
 */
class DeviceActionsPlugin(context: Context) : VexoraPlugin {
    private val app = context.applicationContext

    override val id = "phone.device_actions"
    override val name = "Calls, SMS & Apps"
    override val icon = "smartphone"
    override val category = PluginCategory.PHONE
    override val description = "Phone dialer, SMS composer aur installed apps ko safely open karein."
    override val permissions = emptyList<PluginPermission>()
    override val tools = listOf(
        PluginTool("dial_phone", "Phone dialer mein number kholein.", listOf(PluginToolInput("number", "Phone number", required = true)), PluginRiskLevel.MEDIUM),
        PluginTool("compose_sms", "SMS composer mein recipient aur message bharein; send user khud karega.", listOf(
            PluginToolInput("number", "Recipient phone number", required = true),
            PluginToolInput("message", "SMS text", required = true)
        ), PluginRiskLevel.MEDIUM),
        PluginTool("open_app", "Installed app ko uske naam ya package se kholein.", listOf(PluginToolInput("app", "App name or package", required = true)), PluginRiskLevel.LOW),
        PluginTool("list_apps", "Launchable installed apps ki list dein.", riskLevel = PluginRiskLevel.LOW)
    )

    override suspend fun execute(
        toolName: String,
        arguments: Map<String, String>,
        context: PluginExecutionContext
    ): PluginResult = when (toolName) {
        "dial_phone" -> dial(arguments["number"].orEmpty())
        "compose_sms" -> composeSms(arguments["number"].orEmpty(), arguments["message"].orEmpty())
        "open_app" -> openApp(arguments["app"].orEmpty())
        "list_apps" -> listApps()
        else -> PluginResult.Failure("UNKNOWN_TOOL", "Device action tool nahi mila: $toolName")
    }

    fun dial(number: String): PluginResult {
        val value = number.trim()
        if (value.isBlank() || value.length > 32 || !value.matches(Regex("[+0-9() .-]+"))) {
            return PluginResult.Failure("INVALID_NUMBER", "Phone number durust likhein.")
        }
        return launch(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", value, null)))
    }

    fun composeSms(number: String, message: String): PluginResult {
        val value = number.trim()
        if (value.isBlank() || value.length > 32 || !value.matches(Regex("[+0-9() .-]+"))) {
            return PluginResult.Failure("INVALID_NUMBER", "SMS recipient ka number durust likhein.")
        }
        if (message.isBlank() || message.length > 5000) {
            return PluginResult.Failure("INVALID_MESSAGE", "SMS message khali ya bohat lamba hai.")
        }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", value, null))
            .putExtra("sms_body", message)
        return launch(intent, "SMS composer khol diya. Bhejne se pehle message check karke Send dabayein.")
    }

    fun openApp(query: String): PluginResult {
        val target = query.trim()
        if (target.isBlank()) return PluginResult.Failure("APP_REQUIRED", "App ka naam batayein.")
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val matches = app.packageManager.queryIntentActivities(launcher, PackageManager.MATCH_ALL)
        val match = matches.firstOrNull {
            it.activityInfo.packageName.equals(target, true) ||
                it.loadLabel(app.packageManager).toString().equals(target, true)
        } ?: matches.firstOrNull {
            it.loadLabel(app.packageManager).toString().contains(target, true)
        } ?: return PluginResult.Failure("APP_NOT_FOUND", "Yeh app nahi mili: $target")
        val launch = app.packageManager.getLaunchIntentForPackage(match.activityInfo.packageName)
            ?: return PluginResult.Failure("APP_NOT_LAUNCHABLE", "Is app ko open nahi kiya ja saka.")
        return launch(launch, "${match.loadLabel(app.packageManager)} open ho rahi hai.")
    }

    fun listApps(): PluginResult {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val names = app.packageManager.queryIntentActivities(launcher, PackageManager.MATCH_ALL)
            .map { it.loadLabel(app.packageManager).toString() }
            .distinct().sorted()
        return PluginResult.Success("Installed launchable apps: " + names.joinToString(", "), mapOf("apps" to names.joinToString("|")))
    }

    private fun launch(intent: Intent, message: String = "Phone action khol diya."): PluginResult = try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(app.packageManager) == null) {
            PluginResult.Failure("NO_HANDLER", "Is action ke liye koi compatible phone app nahi mili.")
        } else {
            app.startActivity(intent)
            PluginResult.Success(message)
        }
    } catch (_: SecurityException) {
        PluginResult.Failure("ACTION_BLOCKED", "Android ne is action ko block kar diya.")
    } catch (error: Exception) {
        PluginResult.Failure("ACTION_FAILED", error.message ?: "Phone action nahi khul saka.")
    }
}
