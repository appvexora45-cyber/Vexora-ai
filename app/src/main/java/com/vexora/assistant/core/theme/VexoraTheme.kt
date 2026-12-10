package com.vexora.assistant.core.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val VexoraDarkScheme = darkColorScheme(
    primary = VexoraColors.Cyan,
    onPrimary = VexoraColors.Background,
    secondary = VexoraColors.Blue,
    onSecondary = VexoraColors.TextPrimary,
    background = VexoraColors.Background,
    onBackground = VexoraColors.TextPrimary,
    surface = VexoraColors.Surface,
    onSurface = VexoraColors.TextPrimary,
    surfaceVariant = VexoraColors.SurfaceElevated,
    onSurfaceVariant = VexoraColors.TextSecondary,
    outline = VexoraColors.Outline,
    error = VexoraColors.Error
)

@Composable
fun VexoraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VexoraDarkScheme,
        typography = VexoraTypography,
        content = content
    )
}
