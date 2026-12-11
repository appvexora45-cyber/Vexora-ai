package com.vexora.assistant.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Extension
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
    var logsExpanded by remember { mutableStateOf(messages.isNotEmpty()) }
    val suggestions=listOf("What can you do?","Plan my day","Read my screen","Tell me a joke")
    BoxWithConstraints(Modifier.fillMaxSize().background(VexoraColors.Background)) {
        val compact = maxWidth < 560.dp
        Column(
            Modifier.widthIn(max=minOf(maxWidth, 1120.dp)).fillMaxSize()
                .align(Alignment.TopCenter).padding(horizontal=if(compact)12.dp else 24.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
                IconButton(onClick=onMenu){Icon(Icons.Default.Menu,"Open menu",tint=VexoraColors.TextPrimary)}
                Column(Modifier.weight(1f)) {
                    Text("VEXORA // JARVIS",color=VexoraColors.Cyan,fontWeight=FontWeight.Black,fontSize=18.sp,letterSpacing=2.sp)
                    Text("COMMAND CENTER  •  $email",color=VexoraColors.TextSecondary,fontSize=9.sp,letterSpacing=1.sp)
                }
                Column(horizontalAlignment=Alignment.End) {
                    Text(if(connectivityMode=="ONLINE") "● SYSTEM ONLINE" else "● OFFLINE BRAIN",color=if(connectivityMode=="ONLINE")VexoraColors.Cyan else VexoraColors.Blue,fontSize=9.sp,fontWeight=FontWeight.Bold)
                    if(recordingActive) Text("● MIC RECORDING",color=VexoraColors.Error,fontSize=9.sp,fontWeight=FontWeight.Bold)
                }
                IconButton(onClick={input="";onNewChat()}){Icon(Icons.Default.Add,"New session",tint=VexoraColors.Cyan)}
            }
            HorizontalDivider(color=VexoraColors.Outline)
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment=Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(if(compact)18.dp else 28.dp))
                Text("AUTONOMOUS ASSISTANT",color=VexoraColors.TextSecondary,fontSize=10.sp,fontWeight=FontWeight.Bold,letterSpacing=3.sp)
                Spacer(Modifier.height(14.dp))
                GlowOrb(size=if(compact)116.dp else 154.dp)
                Spacer(Modifier.height(12.dp))
                Text(
                    when { busy -> "PROCESSING COMMAND"; recordingActive -> "LISTENING / RECORDING"; else -> "AT YOUR SERVICE" },
                    color=VexoraColors.Cyan,fontSize=if(compact)13.sp else 15.sp,fontWeight=FontWeight.Bold,letterSpacing=2.sp
                )
                Text(
                    when { busy -> "Executing your request…"; connectivityMode!="ONLINE" -> "Local intelligence is ready"; else -> "Say “Hey Vexora” or enter a command" },
                    color=VexoraColors.TextSecondary,fontSize=11.sp
                )
                Spacer(Modifier.height(22.dp))
                if(compact) {
                    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            TelemetryTile("NETWORK",connectivityMode,Modifier.weight(1f))
                            TelemetryTile("VOICE",if(recordingActive)"ACTIVE" else "STANDBY",Modifier.weight(1f))
                        }
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            TelemetryTile("COMMANDS",messages.size.toString(),Modifier.weight(1f))
                            TelemetryTile("ENGINE",if(busy)"BUSY" else "READY",Modifier.weight(1f))
                        }
                    }
                } else {
                    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        TelemetryTile("NETWORK",connectivityMode,Modifier.weight(1f))
                        TelemetryTile("VOICE",if(recordingActive)"ACTIVE" else "STANDBY",Modifier.weight(1f))
                        TelemetryTile("COMMANDS",messages.size.toString(),Modifier.weight(1f))
                        TelemetryTile("ENGINE",if(busy)"BUSY" else "READY",Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(18.dp))
                SectionCard {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("QUICK SYSTEM ACCESS",color=VexoraColors.Cyan,fontSize=10.sp,fontWeight=FontWeight.Bold,letterSpacing=1.5.sp)
                            Text("Tools, memory and live voice controls",color=VexoraColors.TextSecondary,fontSize=10.sp)
                        }
                        TextButton(onClick=onPlugins){Icon(Icons.Default.Extension,null,tint=VexoraColors.Cyan);Text(" PLUGINS",color=VexoraColors.Cyan,fontSize=10.sp)}
                        TextButton(onClick=onMemory){Icon(Icons.Default.Memory,null,tint=VexoraColors.Cyan);Text(" MEMORY",color=VexoraColors.Cyan,fontSize=10.sp)}
                    }
                    HorizontalDivider(color=VexoraColors.Outline)
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically) {
                        suggestions.take(2).forEach { item ->
                            TextButton(onClick={input=item}){Text(item,color=VexoraColors.TextPrimary,fontSize=10.sp)}
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                SectionCard {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("MISSION / EVENT LOG",color=VexoraColors.Cyan,fontSize=10.sp,fontWeight=FontWeight.Bold,letterSpacing=1.5.sp)
                            Text("${messages.size} session events",color=VexoraColors.TextSecondary,fontSize=10.sp)
                        }
                        TextButton(onClick={logsExpanded=!logsExpanded}) {
                            Text(if(logsExpanded)"COLLAPSE" else "EXPAND",color=VexoraColors.Cyan,fontSize=10.sp)
                        }
                    }
                    if(logsExpanded) {
                        if(messages.isEmpty()) {
                            Text("No events yet. Your commands and assistant responses will appear here.",color=VexoraColors.TextSecondary,fontSize=11.sp)
                        } else {
                            LazyColumn(Modifier.fillMaxWidth().heightIn(max=190.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                items(messages,key={it.id}) { message ->
                                    val user=message.role=="user"
                                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.Top) {
                                        Text(if(user)"YOU  ›" else "AI   ›",color=if(user)VexoraColors.Blue else VexoraColors.Cyan,fontSize=10.sp,fontWeight=FontWeight.Bold,modifier=Modifier.width(52.dp))
                                        Text(message.content,color=VexoraColors.TextPrimary,fontSize=11.sp)
                                    }
                                }
                            }
                        }
                    }
                    if(error!=null) {
                        Spacer(Modifier.height(8.dp))
                        Text(error,color=VexoraColors.Error,fontSize=11.sp)
                    }
                    if(busy) {
                        Spacer(Modifier.height(8.dp))
                        Text("PROCESSING…",color=VexoraColors.Cyan,fontSize=10.sp,fontWeight=FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical=10.dp).heightIn(min=58.dp),
                verticalAlignment=Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value=input,onValueChange={input=it},modifier=Modifier.weight(1f),
                    placeholder={Text("Enter a command for VEXORA…")},shape=RoundedCornerShape(24.dp),
                    maxLines=3,enabled=!busy
                )
                IconButton(onClick=onVoice){Icon(Icons.Default.Mic,"Start live voice",tint=VexoraColors.Cyan)}
                if(busy) IconButton(onClick=onStopAutomation){Icon(Icons.Default.Stop,"Stop automation",tint=VexoraColors.Error)}
                IconButton(enabled=input.isNotBlank()&&!busy,onClick={val command=input.trim();input="";onSend(command)}){Icon(Icons.Default.Send,"Run command",tint=VexoraColors.Cyan)}
            }
        }
    }
}

@Composable
private fun TelemetryTile(label:String,value:String,modifier:Modifier=Modifier) {
    Column(
        modifier.background(VexoraColors.Surface, RoundedCornerShape(12.dp))
            .border(1.dp,VexoraColors.Outline,RoundedCornerShape(12.dp)).padding(horizontal=12.dp,vertical=10.dp)
    ) {
        Text(label,color=VexoraColors.TextSecondary,fontSize=9.sp,fontWeight=FontWeight.Bold,letterSpacing=1.sp)
        Spacer(Modifier.height(4.dp))
        Text(value,color=VexoraColors.Cyan,fontSize=11.sp,fontWeight=FontWeight.Bold,maxLines=1)
    }
}
