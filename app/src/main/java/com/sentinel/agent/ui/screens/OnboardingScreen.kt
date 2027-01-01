package com.sentinel.agent.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sentinel.agent.R
import com.sentinel.agent.ui.theme.SentinelColors
import kotlinx.coroutines.launch

/**
 * First-run flagship onboarding culminating in a dedicated Google Play-compliant
 * Prominent Disclosure & Consent screen for AccessibilityService usage.
 */
@Composable
fun OnboardingScreen(
    onAcceptAndEnableAccessibility: () -> Unit,
    onContinueChatOnly: () -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SentinelColors.Background)
            .padding(horizontal = 22.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(10.dp))

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f)
        ) { page ->
            when (page) {
                0 -> OnboardingPageContent(
                    imageRes = R.drawable.androbi_hero_chat,
                    isWideBanner = true,
                    badge = "ANDROBI v3.0",
                    title = "Your Flagship AI &\nAndroid Copilot",
                    body = "Chat in English, Hindi, or Hinglish with rich Markdown, code blocks, persistent threads, and instant cross-app automation."
                )
                1 -> OnboardingPageContent(
                    imageRes = R.drawable.androbi_voice_orb,
                    isWideBanner = false,
                    badge = "VOICE & CONTROL DECK",
                    title = "Speak, Discover &\nControl Everything",
                    body = "Launch full-screen Voice Mode, browse curated Hindi/English prompts, and control brightness, volume, torch, and settings from one deck."
                )
                2 -> AccessibilityDisclosurePage()
            }
        }

        // Animated page indicator dots
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(vertical = 16.dp)
        ) {
            repeat(3) { idx ->
                val selected = pagerState.currentPage == idx
                val dotColor by animateColorAsState(
                    if (selected) SentinelColors.Primary else SentinelColors.Border,
                    label = "dotColor"
                )
                Box(
                    modifier = Modifier
                        .height(7.dp)
                        .width(if (selected) 26.dp else 7.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
        }

        if (pagerState.currentPage < 2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        scope.launch { pagerState.animateScrollToPage(2) }
                    },
                    modifier = Modifier.weight(1f).height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, SentinelColors.Border)
                ) {
                    Text("Skip", color = SentinelColors.TextSecondary)
                }
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    },
                    modifier = Modifier.weight(1.4f).height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SentinelColors.Primary)
                ) {
                    Text("Next", color = Color(0xFF041C16), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onAcceptAndEnableAccessibility()
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SentinelColors.Primary)
                ) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = Color(0xFF041C16))
                    Spacer(Modifier.width(8.dp))
                    Text("Agree & Enable Accessibility", color = Color(0xFF041C16), fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onContinueChatOnly()
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, SentinelColors.Border)
                ) {
                    Text("Use Chat Only (No Accessibility)", color = SentinelColors.TextPrimary)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun OnboardingPageContent(
    imageRes: Int,
    isWideBanner: Boolean,
    badge: String,
    title: String,
    body: String
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = if (isWideBanner) RoundedCornerShape(24.dp) else CircleShape,
            color = SentinelColors.Surface,
            border = BorderStroke(1.dp, SentinelColors.BorderSubtle),
            modifier = if (isWideBanner) {
                Modifier.fillMaxWidth().height(210.dp)
            } else {
                Modifier.size(210.dp)
            }
        ) {
            Image(
                painter = painterResource(imageRes),
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(Modifier.height(28.dp))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SentinelColors.PrimaryMuted,
            border = BorderStroke(1.dp, SentinelColors.Primary.copy(alpha = 0.4f))
        ) {
            Text(
                text = badge,
                color = SentinelColors.Primary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = title,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 32.sp,
            textAlign = TextAlign.Center,
            color = SentinelColors.TextPrimary
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = SentinelColors.TextSecondary,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
    }
}

@Composable
private fun AccessibilityDisclosurePage() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(R.drawable.androbi_hero_privacy),
            contentDescription = "Privacy Shield",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(132.dp)
                .clip(RoundedCornerShape(28.dp))
        )
        Spacer(Modifier.height(18.dp))
        Text(
            text = "Prominent Disclosure",
            fontSize = 23.sp,
            fontWeight = FontWeight.Bold,
            color = SentinelColors.TextPrimary
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Accessibility Service Permission & Privacy",
            style = MaterialTheme.typography.bodySmall,
            color = SentinelColors.Primary,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(14.dp))
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = SentinelColors.Surface,
            border = BorderStroke(1.dp, SentinelColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DisclosureBullet("Androbi uses Android's AccessibilityService API only to read visible UI layouts and execute taps, typing, scrolling, and navigation that you explicitly request.")
                DisclosureBullet("Password, OTP, PIN, CVV, and card fields are automatically redacted before display or cloud AI requests.")
                DisclosureBullet("Banking/wallet/vault apps on your Blocklist are completely ignored.")
                DisclosureBullet("No screen data is stored on remote servers (Gemini calls use store=false), and you can run 100% offline anytime.")
                DisclosureBullet("You can decline Accessibility and still use AI Chat, Voice Mode, Discover Prompts, and Device Controls.")
            }
        }
    }
}

@Composable
private fun DisclosureBullet(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Icon(
            Icons.Default.CheckCircle,
            contentDescription = null,
            tint = SentinelColors.Primary,
            modifier = Modifier.padding(top = 2.dp).size(16.dp)
        )
        Text(text, style = MaterialTheme.typography.bodySmall, color = SentinelColors.TextPrimary)
    }
}
