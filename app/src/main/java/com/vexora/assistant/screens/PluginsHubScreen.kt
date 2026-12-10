package com.vexora.assistant.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexora.assistant.core.theme.*

private data class PluginCardInfo(val name:String,val detail:String,val examples:String)
private val devicePlugins=listOf(
 PluginCardInfo("Torch","Phone flash control through Android CameraManager.","“torch on”, “torch band karo”"),
 PluginCardInfo("Reminder","Confirmed reminders, notifications, restart recovery, edit and delete.","“10 minute baad paani yaad dilana”, “reminders list”"),
 PluginCardInfo("Recorder","Visible foreground audio recording with REC status, play, rename, delete and share.","“recording shuru karo”, “recording band karo”, “recordings list”"),
 PluginCardInfo("Memory","Offline-first Room memory with timestamps, explicit remember, safe filtering, cloud sync and recall.","“yaad rakho ke mujhe chai pasand hai”, “maine kal kya kaha tha?”"),
 PluginCardInfo("Security","Android BiometricPrompt and device PIN fallback for sensitive actions. Voice identity is not active yet.","“fingerprint check” — Settings mein test karein.")
)
private val plannedPlugins=listOf("Live Vision","App Bridge","Screen Operator","Specialist Agents")
@Composable
fun PluginsHubScreen(onBack:()->Unit) {
 ScreenFrame {
  ScreenHeader("Plugins Hub","Independent VEXORA device plugins",onBack)
  Text("Device commands chat aur voice dono se chal sakte hain. Basic commands offline process hote hain; mushkil jumlon ke liye Gemini function calling use hoti hai.",color=VexoraColors.TextSecondary,style=MaterialTheme.typography.bodyMedium)
  Spacer(Modifier.height(16.dp))
  devicePlugins.forEach { plugin ->
   SectionCard(Modifier.padding(bottom=10.dp)) {
    Text(plugin.name,color=VexoraColors.Cyan,style=MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(5.dp))
    Text(plugin.detail,color=VexoraColors.TextPrimary,style=MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(7.dp))
    Text("Try: "+plugin.examples,color=VexoraColors.TextSecondary,fontSize=12.sp)
   }
  }
  Spacer(Modifier.height(8.dp))
  Text("NEXT PLUGINS",color=VexoraColors.Cyan,letterSpacing=1.sp)
  plannedPlugins.forEach { name ->
   SectionCard(Modifier.padding(top=8.dp)) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
     Text(name,color=VexoraColors.TextPrimary,style=MaterialTheme.typography.titleSmall)
     Text("Planned",color=VexoraColors.TextSecondary,fontSize=11.sp)
    }
   }
  }
 }
}