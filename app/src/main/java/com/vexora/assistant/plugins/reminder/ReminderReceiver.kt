package com.vexora.assistant.plugins.reminder
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.vexora.assistant.MainActivity
class ReminderReceiver:BroadcastReceiver() {
 override fun onReceive(context:Context,intent:Intent) {
  if(intent.action==Intent.ACTION_BOOT_COMPLETED) { ReminderPlugin(context).restoreAfterBoot(); return }
  if(intent.action!=ACTION_FIRE) return
  val title=intent.getStringExtra("title") ?: "Aap ka reminder"; val id=intent.getLongExtra("id",System.currentTimeMillis())
  ReminderPlugin(context).delete(id)
  val manager=context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
  if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.O) manager.createNotificationChannel(NotificationChannel(CHANNEL,"VEXORA Reminders",NotificationManager.IMPORTANCE_HIGH))
  val open=PendingIntent.getActivity(context,0,Intent(context,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  val n=NotificationCompat.Builder(context,CHANNEL).setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle("VEXORA Reminder").setContentText(title).setContentIntent(open).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH).build()
  manager.notify(id.hashCode(),n)
 }
 companion object { const val ACTION_FIRE="com.vexora.assistant.action.REMINDER_FIRE"; private const val CHANNEL="vexora_reminders" }
}