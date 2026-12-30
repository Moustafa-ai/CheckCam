package com.checkcam.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val ObsidianBg = Color(0xFF0B0F17)
val SurfaceDark = Color(0xFF131A26)
val CardDark = Color(0xFF1A2333)
val CyberCyan = Color(0xFF00E5FF)
val EmeraldSafe = Color(0xFF10B981)
val AmberWarn = Color(0xFFF59E0B)
val CrimsonAlert = Color(0xFFEF4444)
val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)

private val CheckCamColorScheme = darkColorScheme(
    primary = CyberCyan,
    onPrimary = Color(0xFF001F24),
    secondary = EmeraldSafe,
    onSecondary = Color(0xFF002114),
    tertiary = AmberWarn,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = CardDark,
    onSurfaceVariant = TextSecondary,
    error = CrimsonAlert,
    onError = Color.White
)

@Composable
fun CheckCamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CheckCamColorScheme,
        content = content
    )
}
