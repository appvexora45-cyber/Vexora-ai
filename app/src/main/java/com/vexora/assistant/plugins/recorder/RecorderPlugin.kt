package com.vexora.assistant.plugins.recorder
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.core.content.ContextCompat
import com.vexora.assistant.core.plugin.VexoraPlugin
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
class RecorderPlugin(private val context:Context):VexoraPlugin {
 override val id="recorder"; override val displayName="Voice Recorder"
 private val folder=File(context.filesDir,"recordings").apply { mkdirs() }
 fun start():String { val f=File(folder,"VEXORA_${System.currentTimeMillis()}.m4a"); return try { ContextCompat.startForegroundService(context,Intent(context,RecorderService::class.java).setAction(RecorderService.ACTION_START).putExtra(RecorderService.EXTRA_PATH,f.absolutePath)); "Recording shuru ho gayi hai. Screen par REC aur notification dono nazar aayenge." } catch(e:Exception) { "Recording shuru nahi ho saki: ${e.message ?: "permission ya microphone masla"}" } }
 fun stop():String { context.startService(Intent(context,RecorderService::class.java).setAction(RecorderService.ACTION_STOP)); return "Recording band karne ki request bhej di hai." }
 fun list():List<File> = folder.listFiles()?.filter { it.isFile && it.extension=="m4a" }?.sortedByDescending { it.lastModified() }.orEmpty()
 fun rename(n:Int,name:String):String { val f=list().getOrNull(n-1) ?: return "Is number ki recording nahi mili."; val safe=name.trim().replace(Regex("[^A-Za-z0-9 _-]"),"").take(50).trim(); if(safe.isBlank()) return "Naya naam batayein."; val target=File(folder,"$safe.m4a"); if(target.exists()) return "Is naam ki recording pehle se maujood hai."; return if(f.renameTo(target)) "Recording ka naam $safe rakh diya." else "Recording rename nahi ho saki." }
 fun delete(n:Int):String { val f=list().getOrNull(n-1) ?: return "Is number ki recording nahi mili."; return if(f.delete()) "Recording delete kar di." else "Recording delete nahi ho saki." }
 fun play(n:Int):String { val f=list().getOrNull(n-1) ?: return "Is number ki recording nahi mili."; return try { val uri=FileProvider.getUriForFile(context,context.packageName+".fileprovider",f); context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"audio/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)); "Recording player mein khol di." } catch(_:Exception) { "Recording play nahi ho saki. Audio player check karein." } }
 fun share(n:Int):String { val f=list().getOrNull(n-1) ?: return "Is number ki recording nahi mili."; return try { val uri=FileProvider.getUriForFile(context,context.packageName+".fileprovider",f); val i=Intent(Intent.ACTION_SEND).setType("audio/mp4").putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK); context.startActivity(Intent.createChooser(i,"Share VEXORA recording").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); "Share menu khol diya." } catch(_:Exception) { "Recording share nahi ho saki." } }
 fun formattedList():String = list().takeIf { it.isNotEmpty() }?.mapIndexed { i,f -> "${i+1}. ${f.nameWithoutExtension} — ${SimpleDateFormat("dd MMM, hh:mm a",Locale.getDefault()).format(Date(f.lastModified()))}" }?.joinToString("\n") ?: "Abhi koi recording saved nahi hai."
}