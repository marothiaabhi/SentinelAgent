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
    // ChatGPT-inspired sleek dark obsidian palette
    val Background = Color(0xFF0E0E10)
    val Surface = Color(0xFF17171A)
    val SurfaceElevated = Color(0xFF212125)
    val SurfaceHigh = Color(0xFF2B2B30)
    val UserBubble = Color(0xFF2A2A2E)
    val CodeBg = Color(0xFF09090B)
    val Border = Color(0xFF34343B)
    val BorderSubtle = Color(0xFF242429)

    val Primary = Color(0xFF10A37F) // Crisp conversational emerald
    val PrimaryMuted = Color(0xFF0D2E25)
    val Accent = Color(0xFF38BDF8)  // Live screen vision accent

    val Success = Color(0xFF10B981)
    val SuccessMuted = Color(0xFF093125)
    val Warning = Color(0xFFF59E0B)
    val WarningMuted = Color(0xFF362407)
    val Danger = Color(0xFFEF4444)
    val DangerMuted = Color(0xFF3B1114)

    val TextPrimary = Color(0xFFECECEE)
    val TextSecondary = Color(0xFFA1A1AA)
    val TextMuted = Color(0xFF71717A)
}

private val SentinelDarkScheme = darkColorScheme(
    primary = SentinelColors.Primary,
    onPrimary = Color(0xFF041C16),
    primaryContainer = SentinelColors.PrimaryMuted,
    onPrimaryContainer = Color(0xFFA7F3D0),
    secondary = SentinelColors.Accent,
    onSecondary = Color(0xFF061621),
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
        fontSize = 24.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp,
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
        fontSize = 15.sp,
        lineHeight = 22.sp,
        color = SentinelColors.TextPrimary
    ),
    bodySmall = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        color = SentinelColors.TextSecondary
    ),
    labelMedium = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.3.sp,
        color = SentinelColors.TextSecondary
    ),
    labelSmall = TextStyle(
        fontSize = 10.5.sp,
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
