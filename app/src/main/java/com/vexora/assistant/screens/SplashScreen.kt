package com.vexora.assistant.screens

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            GlowOrb(size = 116.dp)
            Spacer(Modifier.height(18.dp))
            androidx.compose.material3.Text(
                text = "VEXORA AI",
                color = com.vexora.assistant.core.theme.VexoraColors.Cyan,
                style = androidx.compose.material3.MaterialTheme.typography.headlineSmall
            )
        }
    }
    LaunchedEffect(Unit) {
        // Keep only a brief visual handoff; do not hold startup behind a long splash timer.
        delay(350)
        onFinished()
    }
}
