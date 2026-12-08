package com.fabiangs.mpvworkstation.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Instrument-panel palette: near-black surfaces, phosphor-green accent. */
object WorkstationColors {
    val Background = Color(0xFF0B0D10)
    val Surface = Color(0xFF12161B)
    val SurfaceHigh = Color(0xFF1A2026)
    val Outline = Color(0xFF2A323A)
    val Accent = Color(0xFF4ADE80)
    val AccentDim = Color(0xFF1F6B3D)
    val Secondary = Color(0xFF7DD3FC)
    val Warning = Color(0xFFFBBF24)
    val Error = Color(0xFFF87171)
    val TextPrimary = Color(0xFFE5E7EB)
    val TextMuted = Color(0xFF9AA4AF)
    val TerminalText = Color(0xFFB7F7CE)
    val TerminalDim = Color(0xFF6B7280)
}

private val WorkstationColorScheme = darkColorScheme(
    primary = WorkstationColors.Accent,
    onPrimary = Color(0xFF04140B),
    primaryContainer = WorkstationColors.AccentDim,
    onPrimaryContainer = WorkstationColors.TextPrimary,
    secondary = WorkstationColors.Secondary,
    onSecondary = Color(0xFF04202E),
    background = WorkstationColors.Background,
    onBackground = WorkstationColors.TextPrimary,
    surface = WorkstationColors.Surface,
    onSurface = WorkstationColors.TextPrimary,
    surfaceVariant = WorkstationColors.SurfaceHigh,
    onSurfaceVariant = WorkstationColors.TextMuted,
    outline = WorkstationColors.Outline,
    outlineVariant = WorkstationColors.Outline,
    error = WorkstationColors.Error,
    onError = Color(0xFF2B0B0B),
)

private val WorkstationTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        letterSpacing = 0.2.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 1.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
    ),
)

@Composable
fun MpvWorkstationTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = WorkstationColorScheme,
        typography = WorkstationTypography,
        content = content,
    )
}
