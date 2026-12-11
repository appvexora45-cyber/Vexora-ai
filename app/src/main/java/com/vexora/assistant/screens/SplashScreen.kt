package com.vexora.assistant.screens

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(onFinished:()->Unit) {
    var pulse by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { while (true) { pulse = 1-pulse; delay(900) } }
    Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
        BrandSvg(
            assetName = "vexora-splash-logo.svg",
            modifier = Modifier.size(300.dp).graphicsLayer {
                val scale = if (pulse == 0) 1f else 1.035f
                scaleX = scale
                scaleY = scale
            }
        )
    }
    LaunchedEffect(Unit) { delay(1700); onFinished() }
}
