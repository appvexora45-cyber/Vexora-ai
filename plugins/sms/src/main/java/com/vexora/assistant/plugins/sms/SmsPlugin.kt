package com.vexora.assistant.plugins.sms

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.vexora.assistant.core.plugin.*

class SmsPlugin(context: Context) : VexoraPlugin {
    private val app = context.applicationContext
    override val id = "phone.sms"
    override val name = "SMS"
    override val icon = "message-square"
    override val category = PluginCategory.PHONE
    override val description = "SMS compose karein ya explicit high-risk tool se SMS bhejein."
    override val permissions = listOf(PluginPermission("Send SMS", Manifest.permission.SEND_SMS, false, "Direct SMS sending ke liye; permission na ho to composer khulta hai."))
    override val tools = listOf(
        PluginTool("compose_sms", "SMS app mein message tayyar karein; Send user dabayega.", listOf(PluginToolInput("number", "Recipient number", required = true), PluginToolInput("message", "SMS message", required = true)), PluginRiskLevel.MEDIUM),
        PluginTool("send_sms", "SMS directly bhejein; explicit user approval aur SEND_SMS permission zaroori.", listOf(PluginToolInput("number", "Recipient number", required = true), PluginToolInput("message", "SMS message", required = true)), PluginRiskLevel.HIGH)
    )
    override suspend fun execute(toolName: String, arguments: Map<String, String>, context: PluginExecutionContext): PluginResult =
        when (toolName) {
            "compose_sms" -> compose(arguments["number"].orEmpty(), arguments["message"].orEmpty())
            "send_sms" -> send(arguments["number"].orEmpty(), arguments["message"].orEmpty())
            else -> PluginResult.Failure("UNKNOWN_TOOL", "SMS tool nahi mila: $toolName")
        }
    fun compose(number: String, message: String): PluginResult {
        val pair = validate(number, message) ?: return validationError(number)
        val intent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", pair.first, null)).putExtra("sms_body", pair.second)
        return launch(intent, "SMS composer khol diya. Message check karke Send dabayein.")
    }
    fun send(number: String, message: String): PluginResult {
        val pair = validate(number, message) ?: return validationError(number)
        if (SmsPermissionPolicy.mode(ContextCompat.checkSelfPermission(app, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) == SmsMode.COMPOSER_FALLBACK) {
            return compose(pair.first, pair.second)
        }
        return try {
            @Suppress("DEPRECATION")
            val manager = if (android.os.Build.VERSION.SDK_INT >= 31) app.getSystemService(SmsManager::class.java) else SmsManager.getDefault()
            manager.sendTextMessage(pair.first, null, pair.second, null, null)
            PluginResult.Success("SMS send request Android ko de di gayi; delivery status network/operator par depend karta hai.")
        } catch (_: SecurityException) { compose(pair.first, pair.second) }
          catch (e: Exception) { PluginResult.Failure("SMS_SEND_FAILED", e.message ?: "SMS send nahi ho saka.") }
    }
    private fun validate(number: String, message: String): Pair<String, String>? {
        val n = number.trim(); val m = message.trim()
        if (n.isBlank() || n.length > 32 || !n.matches(Regex("[+0-9() .-]+")) || m.isBlank() || m.length > 5000) return null
        return n to m
    }
    private fun validationError(number: String): PluginResult =
        if (number.isBlank() || !number.trim().matches(Regex("[+0-9() .-]{1,32}"))) PluginResult.Failure("INVALID_RECIPIENT", "SMS recipient number durust likhein.")
        else PluginResult.Failure("INVALID_MESSAGE", "SMS message khali ya bohat lamba hai.")
    private fun launch(intent: Intent, message: String): PluginResult = try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(app.packageManager) == null) PluginResult.Failure("NO_SMS_APP", "SMS app nahi mili.")
        else { app.startActivity(intent); PluginResult.Success(message) }
    } catch (e: Exception) { PluginResult.Failure("SMS_COMPOSER_FAILED", e.message ?: "SMS composer nahi khul saka.") }
}
