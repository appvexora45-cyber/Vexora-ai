package com.vexora.assistant.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexora.assistant.core.theme.*

@Composable
fun ChatScreen(onMenu:()->Unit,onVoice:()->Unit,onPlugins:()->Unit,onMemory:()->Unit) {
    var input by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }
    val suggestions=listOf("Explain something","Plan my day","Write a message","Explore ideas")
    Column(Modifier.fillMaxSize().padding(horizontal=16.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
            IconButton(onClick=onMenu){Icon(Icons.Default.Menu,"Open menu",tint=VexoraColors.TextPrimary)}
            Column(Modifier.weight(1f)){Text("VEXORA",color=VexoraColors.Cyan,fontWeight=FontWeight.Bold,fontSize=19.sp,letterSpacing=2.sp);Text("PERSONAL AI CONSOLE",color=VexoraColors.TextSecondary,fontSize=9.sp,letterSpacing=1.sp)}
            IconButton(onClick={sent=false;input=""}){Icon(Icons.Default.Add,"New chat",tint=VexoraColors.Cyan)}
        }
        HorizontalDivider(color=VexoraColors.Outline)
        if(!sent) {
            Column(Modifier.weight(1f).fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                GlowOrb(size=116.dp); Spacer(Modifier.height(24.dp))
                Text("Kya hukm hai?",color=VexoraColors.TextPrimary,style=MaterialTheme.typography.headlineMedium)
                Text("I’m ready when you are.",color=VexoraColors.TextSecondary,style=MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(26.dp))
                suggestions.chunked(2).forEach { pair -> Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) { pair.forEach { item -> Card(Modifier.weight(1f).padding(vertical=5.dp).clickable { input=item },colors=CardDefaults.cardColors(containerColor=VexoraColors.Surface),border=androidx.compose.foundation.BorderStroke(1.dp,VexoraColors.Outline)){Text(item,Modifier.padding(14.dp),color=VexoraColors.TextPrimary,fontSize=12.sp)} } } }
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(vertical=24.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
                item { SectionCard { Text("YOU",color=VexoraColors.Cyan,fontSize=10.sp);Text(input,color=VexoraColors.TextPrimary) } }
                item { SectionCard { Text("VEXORA • DEMO",color=VexoraColors.Cyan,fontSize=10.sp);Text("UI preview mode is active. AI replies will be connected in a later step.",color=VexoraColors.TextPrimary) } }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical=12.dp).heightIn(min=58.dp),verticalAlignment=Alignment.CenterVertically) {
            IconButton(onClick=onPlugins){Icon(Icons.Default.Add,"Attachments and tools",tint=VexoraColors.Cyan)}
            OutlinedTextField(input,{input=it},Modifier.weight(1f),placeholder={Text("Message VEXORA…")},shape=RoundedCornerShape(28.dp),maxLines=3)
            IconButton(onClick=onVoice){Icon(Icons.Default.Mic,"Voice mode",tint=VexoraColors.Cyan)}
            IconButton(onClick={if(input.isNotBlank())sent=true}){Icon(Icons.Default.Send,"Send",tint=VexoraColors.Cyan)}
        }
    }
}
