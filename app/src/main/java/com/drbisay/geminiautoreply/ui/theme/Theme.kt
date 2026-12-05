package com.drbisay.geminiautoreply.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val EmeraldPrimary = Color(0xFF0D7A5F)
val EmeraldContainer = Color(0xFFD5F3E8)
val OnEmeraldContainer = Color(0xFF05382B)
val SlateSecondary = Color(0xFF335C67)
val AlertRed = Color(0xFFC62828)
val AlertRedBg = Color(0xFFFFEBEE)
val AmberWarn = Color(0xFFEF6C00)
val SurfaceLight = Color(0xFFF6FAF8)

private val AppColorScheme = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = Color.White,
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = OnEmeraldContainer,
    secondary = SlateSecondary,
    onSecondary = Color.White,
    error = AlertRed,
    background = SurfaceLight,
    surface = Color.White,
    surfaceVariant = Color(0xFFEAF2EE)
)

@Composable
fun GeminiAutoReplyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AppColorScheme,
        content = content
    )
}
