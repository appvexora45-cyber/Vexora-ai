package com.vexora.assistant.core.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun VexoraOrb(size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(size)
            .shadow(size * 0.18f, CircleShape, ambientColor = VexoraColors.Blue.copy(alpha = 0.45f), spotColor = VexoraColors.Cyan.copy(alpha = 0.35f))
            .background(Brush.radialGradient(listOf(Color(0xFFB8FAFF), VexoraColors.Cyan, VexoraColors.Blue, VexoraColors.Background)), CircleShape)
            .border(1.5.dp, VexoraColors.Cyan.copy(alpha = 0.9f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(size * 0.76f)
                .border(1.dp, Color.White.copy(alpha = 0.58f), CircleShape)
                .background(VexoraColors.Background.copy(alpha = 0.88f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text("V", color = VexoraColors.Cyan, fontWeight = FontWeight.Black, fontSize = (size.value * 0.42f).sp)
        }
    }
}

@Composable
fun VexoraCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(VexoraSpacing.CardRadius),
        colors = CardDefaults.cardColors(containerColor = VexoraColors.Surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, VexoraColors.Outline)
    ) {
        Column(Modifier.padding(VexoraSpacing.Large)) { content() }
    }
}

@Composable
fun VexoraPrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(VexoraSpacing.ButtonHeight),
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = VexoraColors.Cyan,
            contentColor = VexoraColors.Background,
            disabledContainerColor = VexoraColors.Outline,
            disabledContentColor = VexoraColors.TextSecondary
        )
    ) {
        Text(text, fontWeight = FontWeight.Bold)
    }
}
