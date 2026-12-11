package com.vexora.assistant.plugins.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.Manifest
import com.vexora.assistant.core.plugin.PluginCategory
import com.vexora.assistant.core.plugin.PluginExecutionContext
import com.vexora.assistant.core.plugin.PluginPermission
import com.vexora.assistant.core.plugin.PluginResult
import com.vexora.assistant.core.plugin.PluginRiskLevel
import com.vexora.assistant.core.plugin.PluginTool
import com.vexora.assistant.core.plugin.PluginToolInput
import com.vexora.assistant.core.plugin.VexoraPlugin
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

data class VexoraReminder(val id: Long, val title: String, val triggerAt: Long)

/** Local reminder and alarm persistence/scheduling service. */
class ReminderPlugin(private val context: Context) {
    private val prefs = context.getSharedPreferences("vexora_reminders", Context.MODE_PRIVATE)
    private val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    @Synchronized
    fun all(): List<VexoraReminder> {
        val json = runCatching { JSONArray(prefs.getString("items", "[]")) }
            .getOrElse { JSONArray() }
        return (0 until json.length()).mapNotNull { index ->
            runCatching {
                json.getJSONObject(index).let {
                    VexoraReminder(it.getLong("id"), it.getString("title"), it.getLong("at"))
                }
            }.getOrNull()
        }.sortedBy { it.triggerAt }
    }

    @Synchronized
    fun add(title: String, at: Long): VexoraReminder {
        require(title.isNotBlank()) { "Reminder ka maqsad likhein." }
        require(at > System.currentTimeMillis()) { "Reminder ka waqt future mein hona chahiye." }
        val item = VexoraReminder(System.currentTimeMillis(), title.trim(), at)
        save(all() + item)
        schedule(item)
        return item
    }

    @Synchronized
    fun update(id: Long, title: String, at: Long): VexoraReminder? {
        if (at <= System.currentTimeMillis()) return null
        val old = all().firstOrNull { it.id == id } ?: return null
        cancel(id)
        val next = old.copy(title = title.trim().ifBlank { old.title }, triggerAt = at)
        save(all().map { if (it.id == id) next else it })
        schedule(next)
        return next
    }

    @Synchronized
    fun delete(id: Long): Boolean {
        if (all().none { it.id == id }) return false
        cancel(id)
        save(all().filterNot { it.id == id })
        return true
    }

    private fun save(items: List<VexoraReminder>) {
        val json = JSONArray()
        items.forEach {
            json.put(JSONObject().put("id", it.id).put("title", it.title).put("at", it.triggerAt))
        }
        prefs.edit().putString("items", json.toString()).apply()
    }

    private fun pending(item: VexoraReminder): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java)
            .setAction(ReminderReceiver.ACTION_FIRE)
            .putExtra("id", item.id)
            .putExtra("title", item.title)
        return PendingIntent.getBroadcast(
            context, item.id.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun schedule(item: VexoraReminder) {
        val pendingIntent = pending(item)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.triggerAt, pendingIntent)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.triggerAt, pendingIntent)
        } else {
            alarms.set(AlarmManager.RTC_WAKEUP, item.triggerAt, pendingIntent)
        }
    }

    private fun cancel(id: Long) {
        val pendingIntent = PendingIntent.getBroadcast(
            context, id.hashCode(),
            Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_FIRE),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) alarms.cancel(pendingIntent)
    }

    fun restoreAfterBoot() {
        all().filter { it.triggerAt > System.currentTimeMillis() }.forEach(::schedule)
    }
}


/** Registered reminder capability exposed through the shared Plugins Hub. */
class ReminderVexoraPlugin(context: Context) : VexoraPlugin {
    private val reminders = ReminderPlugin(context.applicationContext)

    override val id = "phone.reminders"
    override val name = "Reminders & Alarms"
    override val icon = "alarm-clock"
    override val category = PluginCategory.PHONE
    override val description = "Create, list, edit, and delete locally persisted reminders and alarms."
    override val permissions = listOf(
        PluginPermission(
            name = "Exact alarms",
            androidPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Manifest.permission.SCHEDULE_EXACT_ALARM else null,
            required = false,
            rationale = "Exact-alarm access improves delivery time; approximate alarms remain available when it is not granted."
        ),
        PluginPermission(
            name = "Notifications",
            androidPermission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.POST_NOTIFICATIONS else null,
            required = false,
            rationale = "Notifications display reminder alerts."
        )
    )
    override val tools = listOf(
        PluginTool("create_reminder", "Create a local reminder", listOf(PluginToolInput("title", "Reminder title", required = true), PluginToolInput("trigger_at_epoch_ms", "Future trigger time in epoch milliseconds", required = true))),
        PluginTool("list_reminders", "List active local reminders"),
        PluginTool("edit_reminder", "Edit a reminder", listOf(PluginToolInput("number", "Displayed reminder number", required = true), PluginToolInput("title", "New title"), PluginToolInput("trigger_at_epoch_ms", "New future trigger time", required = true))),
        PluginTool("delete_reminder", "Delete a reminder", listOf(PluginToolInput("number", "Displayed reminder number", required = true)), PluginRiskLevel.HIGH)
    )

    override suspend fun execute(
        toolName: String,
        arguments: Map<String, String>,
        context: PluginExecutionContext
    ): PluginResult {
        return try {
            val result = when (toolName) {
                "create_reminder" -> {
                    val at = arguments["trigger_at_epoch_ms"]?.toLongOrNull()
                        ?: return PluginResult.Failure("INVALID_TIME", "Reminder ka valid future time dein.")
                    reminders.add(arguments["title"].orEmpty(), at)
                    "Reminder save ho gaya."
                }
                "list_reminders" -> reminders.all().takeIf { it.isNotEmpty() }
                    ?.mapIndexed { index, item -> "${index + 1}. ${item.title} — ${item.triggerAt}" }
                    ?.joinToString("\n") ?: "Koi active reminder nahi hai."
                "edit_reminder" -> {
                    val item = reminders.all().getOrNull((arguments["number"]?.toIntOrNull() ?: 0) - 1)
                        ?: return PluginResult.Failure("NOT_FOUND", "Is number ka reminder nahi mila.")
                    val at = arguments["trigger_at_epoch_ms"]?.toLongOrNull()
                        ?: return PluginResult.Failure("INVALID_TIME", "Reminder ka valid future time dein.")
                    if (reminders.update(item.id, arguments["title"].orEmpty(), at) == null) {
                        return PluginResult.Failure("UPDATE_FAILED", "Reminder update nahi ho saka.")
                    }
                    "Reminder update ho gaya."
                }
                "delete_reminder" -> {
                    val item = reminders.all().getOrNull((arguments["number"]?.toIntOrNull() ?: 0) - 1)
                        ?: return PluginResult.Failure("NOT_FOUND", "Is number ka reminder nahi mila.")
                    if (!reminders.delete(item.id)) return PluginResult.Failure("DELETE_FAILED", "Reminder delete nahi ho saka.")
                    "Reminder delete kar diya: ${item.title}."
                }
                else -> return PluginResult.Failure("UNKNOWN_TOOL", "Reminder tool nahi mila: $toolName")
            }
            PluginResult.Success(result)
        } catch (error: IllegalArgumentException) {
            PluginResult.Failure("INVALID_REMINDER", error.message ?: "Reminder details invalid hain.")
        } catch (error: Exception) {
            PluginResult.Failure("REMINDER_FAILED", error.message ?: "Reminder schedule nahi ho saka.")
        }
    }
}
