package com.vexora.assistant.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexora.assistant.StoredMessage
import com.vexora.assistant.core.theme.*

@Composable
fun ChatScreen(
    email:String,
    messages:List<StoredMessage>,
    busy:Boolean,
    error:String?,
    onMenu:()->Unit,
    onVoice:()->Unit,
    onPlugins:()->Unit,
    onMemory:()->Unit,
    onSend:(String)->Unit,
    onNewChat:()->Unit,
    onStopAutomation:()->Unit={},
    recordingActive:Boolean=false,
    connectivityMode:String="ONLINE"
) {
    var input by remember { mutableStateOf("") }
    val suggestions=listOf("Explain something","Plan my day","Write a message","Explore ideas")
    BoxWithConstraints(Modifier.fillMaxSize()) {
    Column(Modifier.widthIn(max=minOf(maxWidth, 900.dp)).fillMaxSize().align(Alignment.TopCenter).padding(horizontal=16.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
            IconButton(onClick=onMenu){Icon(Icons.Default.Menu,"Open menu",tint=VexoraColors.TextPrimary)}
            Column(Modifier.weight(1f)){Text("VEXORA",color=VexoraColors.Cyan,fontWeight=FontWeight.Bold,fontSize=19.sp,letterSpacing=2.sp);Text(email,color=VexoraColors.TextSecondary,fontSize=9.sp);Text(if(connectivityMode=="ONLINE") "● ONLINE" else "● OFFLINE FALLBACK",color=if(connectivityMode=="ONLINE") VexoraColors.Cyan else VexoraColors.Blue,fontSize=9.sp,fontWeight=FontWeight.SemiBold)}
            if(recordingActive) Text("● REC",color=VexoraColors.Error,fontWeight=FontWeight.Bold,fontSize=11.sp)
            IconButton(onClick={input="";onNewChat()}){Icon(Icons.Default.Add,"New chat",tint=VexoraColors.Cyan)}
        }
        HorizontalDivider(color=VexoraColors.Outline)
        if(messages.isEmpty()) {
            Column(Modifier.weight(1f).fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                GlowOrb(size=116.dp);Spacer(Modifier.height(24.dp))
                Text("Kya hukm hai?",color=VexoraColors.TextPrimary,style=MaterialTheme.typography.headlineMedium)
                Text("I’m ready when you are.",color=VexoraColors.TextSecondary,style=MaterialTheme.typography.bodyMedium)
                if(error!=null){Spacer(Modifier.height(10.dp));Text(error,color=VexoraColors.Error,style=MaterialTheme.typography.bodySmall)}
                Spacer(Modifier.height(26.dp))
                suggestions.chunked(2).forEach { pair -> Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) { pair.forEach { item -> Card(Modifier.weight(1f).padding(vertical=5.dp).clickable { input=item },colors=CardDefaults.cardColors(containerColor=VexoraColors.Surface),border=androidx.compose.foundation.BorderStroke(1.dp,VexoraColors.Outline)){Text(item,Modifier.padding(14.dp),color=VexoraColors.TextPrimary,fontSize=12.sp)} } } }
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(vertical=18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                items(messages,key={it.id}) { message ->
                    val user=message.role=="user"
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=if(user)Arrangement.End else Arrangement.Start) {
                        Column(Modifier.widthIn(max=520.dp).background(if(user)VexoraColors.UserBubble else VexoraColors.Surface,RoundedCornerShape(17.dp)).padding(14.dp)) {
                            Text(if(user)"YOU" else "VEXORA",color=VexoraColors.Cyan,fontSize=9.sp,fontWeight=FontWeight.Bold)
                            Spacer(Modifier.height(5.dp));Text(message.content,color=VexoraColors.TextPrimary,style=MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if(busy)item { Text("VEXORA soch raha hai…",color=VexoraColors.Cyan,fontSize=12.sp) }
                if(error!=null)item { Text(error,color=VexoraColors.Error,fontSize=12.sp) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical=12.dp).heightIn(min=58.dp),verticalAlignment=Alignment.CenterVertically) {
            IconButton(onClick=onPlugins){Icon(Icons.Default.Add,"Tools",tint=VexoraColors.Cyan)}
            OutlinedTextField(input,{input=it},Modifier.weight(1f),placeholder={Text("Message VEXORA…")},shape=RoundedCornerShape(28.dp),maxLines=4,enabled=!busy)
            IconButton(onClick=onVoice){Icon(Icons.Default.Mic,"Voice mode",tint=VexoraColors.Cyan)}
            if(busy) IconButton(onClick=onStopAutomation){Icon(Icons.Default.Stop,"Stop automation",tint=VexoraColors.Error)}
            IconButton(enabled=input.isNotBlank()&&!busy,onClick={val text=input.trim();input="";onSend(text)}){Icon(Icons.Default.Send,"Send",tint=VexoraColors.Cyan)}
        }
    }
    }
}
