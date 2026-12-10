package com.vexora.assistant.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexora.assistant.core.theme.*

@Composable
fun VoiceScreen(onClose:()->Unit) {
    var muted by remember { mutableStateOf(false) }
    var phase by remember { mutableStateOf("Listening") }
    Box(Modifier.fillMaxSize().padding(24.dp)) {
        IconButton(onClick=onClose,modifier=Modifier.align(Alignment.TopEnd)){Icon(Icons.Default.Close,"Close voice",tint=VexoraColors.TextPrimary)}
        Column(Modifier.align(Alignment.Center),horizontalAlignment=Alignment.CenterHorizontally) {
            Text("VEXORA VOICE",color=VexoraColors.Cyan,letterSpacing=2.sp)
            Spacer(Modifier.height(48.dp));GlowOrb(size=190.dp)
            Spacer(Modifier.height(34.dp))
            Text(phase,color=VexoraColors.TextPrimary,style=MaterialTheme.typography.headlineMedium)
            Text("Voice interface preview • no microphone access",color=VexoraColors.TextSecondary,fontSize=12.sp)
            Spacer(Modifier.height(30.dp))
            Row(horizontalArrangement=Arrangement.spacedBy(18.dp),verticalAlignment=Alignment.CenterVertically) {
                FilledTonalIconButton(onClick={muted=!muted},modifier=Modifier.size(58.dp),shape=CircleShape){Icon(if(muted)Icons.Default.MicOff else Icons.Default.Mic,if(muted)"Unmute" else "Mute")}
                FilledTonalButton(onClick={phase=when(phase){"Listening"->"Thinking";"Thinking"->"Speaking";else->"Listening"}},shape=CircleShape){Text("Change demo state")}
            }
        }
    }
}
