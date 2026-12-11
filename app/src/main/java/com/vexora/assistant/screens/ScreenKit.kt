package com.vexora.assistant.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexora.assistant.core.theme.*

@Composable
fun ScreenFrame(scrollable: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(VexoraColors.Background)) {
        val scrollModifier = if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier
        Column(
            Modifier.widthIn(max = minOf(maxWidth, 760.dp)).fillMaxSize().align(Alignment.TopCenter)
                .then(scrollModifier).padding(horizontal = VexoraSpacing.ScreenHorizontal),
            content = content
        )
    }
}
@Composable
fun ScreenHeader(title: String, subtitle: String = "", onBack: (() -> Unit)? = null, action: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top=18.dp,bottom=16.dp), verticalAlignment=Alignment.CenterVertically) {
        if (onBack != null) Text("‹", Modifier.clickable { onBack() }.padding(end=14.dp), color=VexoraColors.Cyan, fontSize=34.sp)
        Column(Modifier.weight(1f)) {
            Text(title, color=VexoraColors.TextPrimary, style=MaterialTheme.typography.titleLarge)
            if (subtitle.isNotBlank()) Text(subtitle, color=VexoraColors.TextSecondary, style=MaterialTheme.typography.bodySmall)
        }
        action?.invoke()
    }
}
@Composable
fun GlowOrb(modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 132.dp) {
    Box(modifier.size(size).shadow(28.dp,CircleShape,ambientColor=VexoraColors.Cyan.copy(alpha=.5f),spotColor=VexoraColors.Blue.copy(alpha=.45f)).background(Brush.radialGradient(listOf(VexoraColors.TextPrimary,VexoraColors.Cyan,VexoraColors.Blue,VexoraColors.Background)),CircleShape).border(1.dp,VexoraColors.Cyan.copy(alpha=.8f),CircleShape),contentAlignment=Alignment.Center) {
        Box(Modifier.fillMaxSize(.72f).background(VexoraColors.Background.copy(alpha=.86f),CircleShape).border(1.dp,VexoraColors.Cyan.copy(alpha=.6f),CircleShape),contentAlignment=Alignment.Center) {
            Text("V",color=VexoraColors.Cyan,fontSize=(size.value*.34f).sp,fontWeight=FontWeight.Black)
        }
    }
}
@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier=modifier.fillMaxWidth(),shape=RoundedCornerShape(VexoraSpacing.CardRadius),colors=CardDefaults.cardColors(containerColor=VexoraColors.Surface),border=androidx.compose.foundation.BorderStroke(1.dp,VexoraColors.Outline)) {
        Column(Modifier.padding(16.dp),content=content)
    }
}
@Composable
fun SmallAction(text:String,onClick:()->Unit) {
    TextButton(onClick=onClick,modifier=Modifier.heightIn(min=VexoraSpacing.MinimumTouchTarget)){ Text(text,color=VexoraColors.Cyan) }
}
