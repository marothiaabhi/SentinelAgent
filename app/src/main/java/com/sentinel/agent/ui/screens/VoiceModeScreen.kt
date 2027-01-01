package com.sentinel.agent.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sentinel.agent.R
import com.sentinel.agent.ui.MainViewModel
import com.sentinel.agent.ui.theme.SentinelColors

/**
 * Full-screen animated Voice Mode inspired by ChatGPT Advanced Voice Mode.
 * Reacts visually to Listening, Thinking, and Speaking states with EN/HI/Hinglish live captions.
 */
@Composable
fun VoiceModeScreen(
    viewModel: MainViewModel,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val isListening by viewModel.isListening.collectAsStateWithLifecycle()
    val partialText by viewModel.voicePartialText.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGeneratingChat.collectAsStateWithLifecycle()
    val speakingId by viewModel.speakingMessageId.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val voiceError by viewModel.voiceError.collectAsStateWithLifecycle()

    val isSpeaking = speakingId != null
    val latestAssistant = messages.lastOrNull { it.role == com.sentinel.agent.core.ChatRole.ASSISTANT }?.content.orEmpty()

    val audioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.startVoiceInput()
    }

    val transition = rememberInfiniteTransition(label = "voiceOrb")
    val orbScale by transition.animateFloat(
        initialValue = 1f,
        targetValue = when {
            isListening -> 1.14f
            isSpeaking -> 1.10f
            isGenerating -> 1.06f
            else -> 1.03f
        },
        animationSpec = infiniteRepeatable(
            tween(
                durationMillis = when {
                    isListening -> 750
                    isSpeaking -> 900
                    else -> 2200
                },
                easing = FastOutSlowInEasing
            ),
            RepeatMode.Reverse
        ),
        label = "orbScale"
    )
    val haloAlpha by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = if (isListening || isSpeaking) 0.72f else 0.35f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "haloAlpha"
    )

    val statusLabel = when {
        isListening -> "Listening…"
        isGenerating -> "Thinking…"
        isSpeaking -> "Speaking…"
        else -> "Tap the mic to talk"
    }

    val accentColor = when {
        isListening -> SentinelColors.Danger
        isSpeaking -> SentinelColors.Primary
        isGenerating -> SentinelColors.Accent
        else -> SentinelColors.Primary
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0A0F0E), SentinelColors.Background, Color(0xFF090C12))
                )
            )
            .padding(horizontal = 24.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Header badge
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Androbi Voice", fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = SentinelColors.TextPrimary)
            Text("English · हिंदी · Hinglish", style = MaterialTheme.typography.bodySmall, color = SentinelColors.TextMuted)
        }

        // Animated Plasma Orb
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(26.dp)
        ) {
            Box(
                modifier = Modifier.size(280.dp),
                contentAlignment = Alignment.Center
            ) {
                // Soft outer ambient halo
                Box(
                    modifier = Modifier
                        .size(255.dp)
                        .scale(orbScale * 1.08f)
                        .alpha(haloAlpha * 0.45f)
                        .background(
                            Brush.radialGradient(
                                listOf(accentColor, Color.Transparent)
                            ),
                            CircleShape
                        )
                )
                // Main plasma orb art
                Image(
                    painter = painterResource(R.drawable.androbi_voice_orb),
                    contentDescription = "Androbi Voice Orb",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(216.dp)
                        .scale(orbScale)
                        .clip(CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (isListening) {
                                viewModel.stopVoiceInput()
                            } else if (isSpeaking) {
                                viewModel.voiceController.stopSpeaking()
                            } else {
                                val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                if (ok) viewModel.startVoiceInput() else audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                )
            }

            Text(
                text = statusLabel,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = accentColor
            )

            // Live caption / reply snippet
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = SentinelColors.Surface.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, SentinelColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = when {
                        !voiceError.isNullOrBlank() -> voiceError.orEmpty()
                        isListening && partialText.isNotBlank() -> partialText
                        isListening -> "Speak naturally — e.g. \"Settings kholo\" or \"What's on my screen?\""
                        latestAssistant.isNotBlank() -> latestAssistant.replace(Regex("""[#*`]+"""), "").trim()
                        else -> "Ask anything or control your phone hands-free."
                    },
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (!voiceError.isNullOrBlank()) SentinelColors.Danger else SentinelColors.TextSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Bottom circular controls (Auto-Speak, Mic/Stop, Close)
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier
                    .size(58.dp)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.setAutoSpeakVoice(!settings.autoSpeakVoice)
                    },
                shape = CircleShape,
                color = if (settings.autoSpeakVoice) SentinelColors.PrimaryMuted else SentinelColors.SurfaceElevated,
                border = BorderStroke(1.dp, if (settings.autoSpeakVoice) SentinelColors.Primary else SentinelColors.Border)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (settings.autoSpeakVoice) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        contentDescription = "Toggle auto speak",
                        tint = if (settings.autoSpeakVoice) SentinelColors.Primary else SentinelColors.TextSecondary
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .size(76.dp)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        when {
                            isListening -> viewModel.stopVoiceInput()
                            isSpeaking -> viewModel.voiceController.stopSpeaking()
                            else -> {
                                val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                if (ok) viewModel.startVoiceInput() else audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                shape = CircleShape,
                color = when {
                    isListening -> SentinelColors.Danger
                    isSpeaking -> Color.White
                    else -> SentinelColors.Primary
                }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isListening || isSpeaking) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = if (isListening) "Stop listening" else "Start talking",
                        tint = if (isListening) Color.White else Color(0xFF041C16),
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .size(58.dp)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.stopVoiceInput()
                        viewModel.voiceController.stopSpeaking()
                        onClose()
                    },
                shape = CircleShape,
                color = SentinelColors.SurfaceElevated,
                border = BorderStroke(1.dp, SentinelColors.Border)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Close, contentDescription = "Close Voice Mode", tint = SentinelColors.TextPrimary)
                }
            }
        }
    }
}
