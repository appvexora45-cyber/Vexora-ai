package com.vexora.assistant.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexora.assistant.core.theme.*

private val pluginNames=listOf("Voice Assistant","Reminders","Memory","Live Vision","Offline Commands","App Bridge","Screen Operator","Specialist Agents")
@Composable
fun PluginsHubScreen(onBack:()->Unit) {
    val enabled= remember { mutableStateListOf<Boolean>().apply { repeat(pluginNames.size){add(false)} } }
    ScreenFrame {
        ScreenHeader("Plugins Hub","Extend your VEXORA system",onBack)
        Text("Manage demo plugin availability. These switches do not activate device features yet.",color=VexoraColors.TextSecondary,style=MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(16.dp))
        pluginNames.forEachIndexed { index,name ->
            SectionCard(Modifier.padding(bottom=10.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)){Text(name,color=VexoraColors.TextPrimary,style=MaterialTheme.typography.titleMedium);Text(if(enabled[index])"Enabled (demo)" else "Ready to configure",color=VexoraColors.TextSecondary,fontSize=11.sp)}
                    Switch(checked=enabled[index],onCheckedChange={enabled[index]=it})
                }
            }
        }
    }
}
