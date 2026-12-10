package com.vexora.assistant.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexora.assistant.core.theme.VexoraColors
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(onFinished:()->Unit) {
    var pulse by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { while (true) { pulse = 1-pulse; delay(900) } }
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
        Column(horizontalAlignment=Alignment.CenterHorizontally) {
            GlowOrb(size=if(pulse==0) 128.dp else 140.dp)
            Spacer(Modifier.height(26.dp))
            Text("V E X O R A",color=VexoraColors.Cyan,fontSize=28.sp,fontWeight=FontWeight.Bold,letterSpacing=3.sp)
            Spacer(Modifier.height(8.dp))
            Text("PERSONAL INTELLIGENCE SYSTEM",color=VexoraColors.TextSecondary,fontSize=10.sp,letterSpacing=2.sp)
        }
    }
    LaunchedEffect(Unit) { delay(1700); onFinished() }
}
