package com.vexora.assistant.plugins.phonecall

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.vexora.assistant.core.plugin.*

class PhoneCallPlugin(context: Context) : VexoraPlugin {
    private val app = context.applicationContext
    override val id = "phone.calls"
    override val name = "Phone Calls"
    override val icon = "phone"
    override val category = PluginCategory.PHONE
    override val description = "Contacts se number dhoond kar dialer ya phone call kholein."
    override val permissions = listOf(
        PluginPermission("Phone call", Manifest.permission.CALL_PHONE, false, "Direct call ke liye; warna Dialer khulta hai."),
        PluginPermission("Contacts", Manifest.permission.READ_CONTACTS, false, "Contact name ko number mein resolve karne ke liye.")
    )
    override val tools = listOf(
        PluginTool("dial_phone", "Phone number ko Dialer mein kholein.", listOf(PluginToolInput("number", "Phone number", required = true)), PluginRiskLevel.MEDIUM),
        PluginTool("place_call", "Permission ho to direct call; warna Dialer fallback.", listOf(PluginToolInput("number", "Phone number", required = true)), PluginRiskLevel.HIGH),
        PluginTool("call_contact", "Contact name se number dhoond kar Dialer kholein.", listOf(PluginToolInput("name", "Contact name", required = true)), PluginRiskLevel.HIGH)
    )
    override suspend fun execute(toolName: String, arguments: Map<String, String>, context: PluginExecutionContext): PluginResult =
        when (toolName) {
            "dial_phone" -> dial(arguments["number"].orEmpty())
            "place_call" -> call(arguments["number"].orEmpty())
            "call_contact" -> callContact(arguments["name"].orEmpty())
            else -> PluginResult.Failure("UNKNOWN_TOOL", "Phone call tool nahi mila: $toolName")
        }
    fun dial(number: String): PluginResult {
        val value = validNumber(number) ?: return PluginResult.Failure("INVALID_NUMBER", "Phone number durust likhein.")
        return launch(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", value, null)), "Dialer khol diya.")
    }
    fun call(number: String): PluginResult {
        val value = validNumber(number) ?: return PluginResult.Failure("INVALID_NUMBER", "Phone number durust likhein.")
        val allowed = ContextCompat.checkSelfPermission(app, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val intent = if (PhoneCallPermissionPolicy.mode(allowed) == PhoneCallMode.DIRECT_CALL) Intent(Intent.ACTION_CALL, Uri.fromParts("tel", value, null)) else Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", value, null))
        return launch(intent, if (allowed) "Call request phone app ko de di." else "CALL_PHONE permission nahi hai; safe Dialer fallback khol diya.")
    }
    fun resolveContactCandidates(name: String): List<ContactMatch> {
        val value = name.trim()
        if (value.isBlank() || ContextCompat.checkSelfPermission(app, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val found = runCatching {
            app.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$value%"),
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE NOCASE ASC"
            )?.use { cursor ->
                buildList {
                    val nameIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val numberIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    while (cursor.moveToNext()) {
                        val displayName = cursor.getString(nameIndex).orEmpty().trim()
                        val number = validNumber(cursor.getString(numberIndex).orEmpty()) ?: continue
                        if (displayName.isNotBlank()) add(ContactMatch(displayName, number))
                    }
                }
            }.orEmpty()
        }.getOrDefault(emptyList())
        return ContactMatchPolicy.matchingCandidates(value, found)
    }

    fun callContact(name: String): PluginResult {
        val value = name.trim()
        if (value.isBlank()) return PluginResult.Failure("CONTACT_REQUIRED", "Contact ka naam batayein.")
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return PluginResult.PermissionRequired(listOf(PluginPermission("Contacts", Manifest.permission.READ_CONTACTS, true, "Contact name ko phone number mein dhoondne ke liye.")), "Contact search ke liye Contacts permission chahiye. Ya phone number dein.")
        }
        return when (val match = ContactMatchPolicy.resolve(value, resolveContactCandidates(value))) {
            ContactMatchResolution.NotFound -> PluginResult.Failure("CONTACT_NOT_FOUND", "Contact nahi mila: $value")
            is ContactMatchResolution.Ambiguous -> PluginResult.Failure(
                "CONTACT_AMBIGUOUS",
                "Is naam ke multiple contacts mile: " + match.matches.joinToString("; ") { "${it.displayName} (••••${it.number.takeLast(4)})" } +
                    ". Meherbani karke contact ka poora naam batayein."
            )
            is ContactMatchResolution.Resolved -> when (val result = call(match.contact.number)) {
                is PluginResult.Success -> result.copy(message = "${match.contact.displayName} (${match.contact.number}) ke liye: ${result.message}")
                else -> result
            }
        }
    }
    private fun validNumber(raw: String): String? = raw.trim().takeIf { it.isNotBlank() && it.length <= 32 && it.matches(Regex("[+0-9() .-]+")) }
    private fun launch(intent: Intent, message: String): PluginResult = try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(app.packageManager) == null) PluginResult.Failure("NO_PHONE_APP", "Compatible phone app nahi mili.")
        else { app.startActivity(intent); PluginResult.Success(message) }
    } catch (_: SecurityException) { PluginResult.Failure("CALL_BLOCKED", "Android ne call action block kar diya.") }
      catch (e: Exception) { PluginResult.Failure("CALL_FAILED", e.message ?: "Call action nahi khul saka.") }
}
