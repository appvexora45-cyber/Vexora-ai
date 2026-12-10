package com.vexora.assistant.plugins.reminder
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import com.vexora.assistant.core.plugin.VexoraPlugin
data class VexoraReminder(val id:Long,val title:String,val triggerAt:Long)
class ReminderPlugin(private val context:Context):VexoraPlugin {
 override val id="reminder"; override val displayName="Reminders"
 private val prefs=context.getSharedPreferences("vexora_reminders",Context.MODE_PRIVATE)
 private val alarms=context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
 @Synchronized fun all():List<VexoraReminder> {
  val j=runCatching { JSONArray(prefs.getString("items","[]")) }.getOrElse { JSONArray() }
  return (0 until j.length()).mapNotNull { i -> runCatching { j.getJSONObject(i).let { VexoraReminder(it.getLong("id"),it.getString("title"),it.getLong("at")) } }.getOrNull() }.sortedBy { it.triggerAt }
 }
 @Synchronized fun add(title:String,at:Long):VexoraReminder {
  require(title.isNotBlank()) { "Reminder ka maqsad likhein." }; require(at>System.currentTimeMillis()) { "Reminder ka waqt future mein hona chahiye." }
  val item=VexoraReminder(System.currentTimeMillis(),title.trim(),at); save(all()+item); schedule(item); return item
 }
 @Synchronized fun update(id:Long,title:String,at:Long):VexoraReminder? {
  if(at<=System.currentTimeMillis()) return null
  val old=all().firstOrNull { it.id==id } ?: return null; cancel(id)
  val next=old.copy(title=title.trim().ifBlank { old.title },triggerAt=at); save(all().map { if(it.id==id) next else it }); schedule(next); return next
 }
 @Synchronized fun delete(id:Long):Boolean { if(all().none { it.id==id }) return false; cancel(id); save(all().filterNot { it.id==id }); return true }
 private fun save(items:List<VexoraReminder>) { val j=JSONArray(); items.forEach { j.put(JSONObject().put("id",it.id).put("title",it.title).put("at",it.triggerAt)) }; prefs.edit().putString("items",j.toString()).apply() }
 private fun pending(item:VexoraReminder):PendingIntent {
  val i=Intent(context,ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_FIRE).putExtra("id",item.id).putExtra("title",item.title)
  return PendingIntent.getBroadcast(context,item.id.hashCode(),i,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
 }
 private fun schedule(item:VexoraReminder) { val pi=pending(item); if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.S && alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,item.triggerAt,pi) else if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.M) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,item.triggerAt,pi) else alarms.set(AlarmManager.RTC_WAKEUP,item.triggerAt,pi) }
 private fun cancel(id:Long) { val pi=PendingIntent.getBroadcast(context,id.hashCode(),Intent(context,ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_FIRE),PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE); if(pi!=null) alarms.cancel(pi) }
 fun restoreAfterBoot() { all().filter { it.triggerAt>System.currentTimeMillis() }.forEach(::schedule) }
}