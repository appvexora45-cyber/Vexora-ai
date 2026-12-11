package com.vexora.assistant.plugins.recorder
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.vexora.assistant.MainActivity
import java.io.File
class RecorderService:Service() {
 private var recorder:MediaRecorder?=null
 override fun onCreate(){super.onCreate(); if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.O) getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL,"VEXORA Recording",NotificationManager.IMPORTANCE_LOW))}
 override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int { when(intent?.action){ACTION_STOP->stopRecording(); ACTION_START->startRecording(intent.getStringExtra(EXTRA_PATH)); ACTION_PAUSE->pauseRecording(); ACTION_RESUME->resumeRecording()}; return START_NOT_STICKY }
 private fun startRecording(path:String?) {
  if(recorder!=null) return
  if(path.isNullOrBlank()){stopSelf();return}
  try {
   startForeground(NOTIFICATION_ID,notification("● REC — VEXORA recording is active"))
   val r=if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.S) MediaRecorder(this) else MediaRecorder()
   recorder=r
   r.setAudioSource(MediaRecorder.AudioSource.MIC); r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC); r.setAudioEncodingBitRate(128000); r.setAudioSamplingRate(44100); File(path).parentFile?.mkdirs(); r.setOutputFile(path); r.prepare(); r.start(); recorder=r
   getSharedPreferences("vexora_recorder_state",MODE_PRIVATE).edit().putBoolean("recording_active",true).putBoolean("recording_paused",false).apply()
   getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID,notification("● REC — Recording in progress"))
  } catch(_:Exception) { runCatching { recorder?.release() }; recorder=null; getSharedPreferences("vexora_recorder_state",MODE_PRIVATE).edit().putBoolean("recording_active",false).apply(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
 }
 private fun pauseRecording(){ val r=recorder ?: return; if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.N){ runCatching { r.pause(); getSharedPreferences("vexora_recorder_state",MODE_PRIVATE).edit().putBoolean("recording_paused",true).apply(); getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID,notification("Ⅱ PAUSED — Recording is paused")) } } }
 private fun resumeRecording(){ val r=recorder ?: return; if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.N){ runCatching { r.resume(); getSharedPreferences("vexora_recorder_state",MODE_PRIVATE).edit().putBoolean("recording_paused",false).apply(); getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID,notification("● REC — Recording in progress")) } } }
 private fun stopRecording(){ getSharedPreferences("vexora_recorder_state",MODE_PRIVATE).edit().putBoolean("recording_active",false).putBoolean("recording_paused",false).apply(); val r=recorder; if(r!=null){runCatching{r.stop()};runCatching{r.reset();r.release()};recorder=null};stopForeground(STOP_FOREGROUND_REMOVE);stopSelf() }
 private fun notification(text:String):Notification { val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE); return NotificationCompat.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("VEXORA Recorder").setContentText(text).setContentIntent(open).setOngoing(true).setCategory(NotificationCompat.CATEGORY_SERVICE).build() }
 override fun onDestroy(){if(recorder!=null)stopRecording();super.onDestroy()}
 override fun onBind(intent:Intent?):IBinder?=null
 companion object { const val ACTION_START="com.vexora.assistant.recorder.START";const val ACTION_STOP="com.vexora.assistant.recorder.STOP";const val ACTION_PAUSE="com.vexora.assistant.recorder.PAUSE";const val ACTION_RESUME="com.vexora.assistant.recorder.RESUME";const val EXTRA_PATH="output_path";private const val CHANNEL="vexora_recording";private const val NOTIFICATION_ID=4201 }
}