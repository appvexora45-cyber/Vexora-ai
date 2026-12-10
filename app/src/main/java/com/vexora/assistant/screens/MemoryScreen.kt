package com.vexora.assistant.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexora.assistant.core.theme.*

private data class DemoMemory(val date:String,val time:String,val title:String,val detail:String)
@Composable
fun MemoryScreen(onBack:()->Unit) {
    var query by remember { mutableStateOf("") }
    val entries=listOf(
        DemoMemory("10 Dec 2026","12:40 PM","VEXORA project","Step 2 screen design requested."),
        DemoMemory("09 Dec 2026","08:15 PM","Interface preference","Dark futuristic theme with cyan glow."),
        DemoMemory("08 Dec 2026","06:30 PM","Project roadmap","Build screens before backend integration.")
    )
    ScreenFrame {
        ScreenHeader("Memory","Your saved moments (sample)",onBack)
        OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),placeholder={Text("Search memory")},leadingIcon={Icon(Icons.Default.Search,null)})
        Spacer(Modifier.height(16.dp))
        entries.filter{it.title.contains(query,true)||it.detail.contains(query,true)}.forEach { item ->
            SectionCard(Modifier.padding(bottom=12.dp)) {
                Text(item.date+"  •  "+item.time,color=VexoraColors.Cyan,fontSize=10.sp)
                Spacer(Modifier.height(7.dp))
                Text(item.title,color=VexoraColors.TextPrimary,style=MaterialTheme.typography.titleMedium)
                Text(item.detail,color=VexoraColors.TextSecondary,style=MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
