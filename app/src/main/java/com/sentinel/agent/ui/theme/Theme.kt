package com.sentinel.agent.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object SentinelColors {
    val Background = Color(0xFF0A0E14)
    val Surface = Color(0xFF121821)
    val SurfaceElevated = Color(0xFF18212F)
    val SurfaceHigh = Color(0xFF1F2B3D)
    val Border = Color(0xFF263549)
    val BorderSubtle = Color(0xFF1C2736)

    val Primary = Color(0xFF38BDF8)
    val PrimaryMuted = Color(0xFF0C2E42)
    val Accent = Color(0xFF818CF8)

    val Success = Color(0xFF10B981)
    val SuccessMuted = Color(0xFF093125)
    val Warning = Color(0xFFF59E0B)
    val WarningMuted = Color(0xFF362407)
    val Danger = Color(0xFFEF4444)
    val DangerMuted = Color(0xFF3B1114)

    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
}

private val SentinelDarkScheme = darkColorScheme(
    primary = SentinelColors.Primary,
    onPrimary = Color(0xFF061621),
    primaryContainer = SentinelColors.PrimaryMuted,
    onPrimaryContainer = Color(0xFFBAE6FD),
    secondary = SentinelColors.Accent,
    onSecondary = Color(0xFF0B0E24),
    background = SentinelColors.Background,
    onBackground = SentinelColors.TextPrimary,
    surface = SentinelColors.Surface,
    onSurface = SentinelColors.TextPrimary,
    surfaceVariant = SentinelColors.SurfaceElevated,
    onSurfaceVariant = SentinelColors.TextSecondary,
    outline = SentinelColors.Border,
    error = SentinelColors.Danger,
    onError = Color.White
)

private val SentinelTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
        color = SentinelColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = SentinelColors.TextPrimary
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = SentinelColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = SentinelColors.TextPrimary
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = SentinelColors.TextSecondary
    ),
    labelMedium = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.4.sp,
        color = SentinelColors.TextSecondary
    ),
    labelSmall = TextStyle(
        fontSize = 10.sp,
        fontWeight = FontWeight.Medium,
        fontFamily = FontFamily.Monospace,
        color = SentinelColors.TextMuted
    )
)

@Composable
fun SentinelTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SentinelDarkScheme,
        typography = SentinelTypography,
        content = content
    )
}
