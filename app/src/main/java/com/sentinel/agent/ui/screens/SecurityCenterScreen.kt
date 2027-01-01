package com.sentinel.agent.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sentinel.agent.R
import com.sentinel.agent.core.SecurityAuditEvaluator
import com.sentinel.agent.ui.MainViewModel
import com.sentinel.agent.ui.components.SectionHeader
import com.sentinel.agent.ui.components.SentinelCard
import com.sentinel.agent.ui.components.StatusChip
import com.sentinel.agent.ui.theme.SentinelColors

@Composable
fun SecurityCenterScreen(
    viewModel: MainViewModel,
    onReviewDisclosure: () -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val apiKeyPresent by viewModel.apiKeyPresent.collectAsStateWithLifecycle()
    val serviceConnected by viewModel.serviceConnected.collectAsStateWithLifecycle()

    val report = SecurityAuditEvaluator.evaluate(
        settings = settings,
        apiKeyPresent = apiKeyPresent,
        accessibilityEnabled = serviceConnected
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero Privacy Score Card
        item {
            SentinelCard(
                borderColor = SentinelColors.Primary.copy(alpha = 0.45f),
                backgroundColor = SentinelColors.SurfaceElevated
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Image(
                        painter = painterResource(R.drawable.androbi_hero_privacy),
                        contentDescription = "Security Shield",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(74.dp)
                            .clip(RoundedCornerShape(18.dp))
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Security Score", style = MaterialTheme.typography.titleMedium)
                            StatusChip("GRADE ${report.grade}", SentinelColors.Primary)
                        }
                        Text(
                            "${report.scorePercent}% protected",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = SentinelColors.Primary
                        )
                        LinearProgressIndicator(
                            progress = { report.scorePercent / 100f },
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)),
                            color = SentinelColors.Primary,
                            trackColor = SentinelColors.SurfaceHigh
                        )
                    }
                }
            }
        }

        // Offline-only & quick toggles
        item {
            SentinelCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader("Privacy Controls")
                    SecuritySwitchRow(
                        title = "100% Offline Privacy Mode",
                        subtitle = "Never call cloud AI — keeps all prompts strictly on-device",
                        checked = settings.offlineOnlyMode,
                        onCheckedChange = viewModel::setOfflineOnlyMode
                    )
                    SecuritySwitchRow(
                        title = "Redact Passwords, OTP & Cards",
                        subtitle = "Masks sensitive fields before display or AI requests",
                        checked = settings.privacyRedactionEnabled,
                        onCheckedChange = viewModel::setPrivacyRedaction
                    )
                    SecuritySwitchRow(
                        title = "Confirm High-Risk Actions",
                        subtitle = "Require approval before pay/delete/send/reset actions",
                        checked = settings.confirmSensitiveActions,
                        onCheckedChange = viewModel::setConfirmSensitive
                    )
                }
            }
        }

        // Live Audit Checks
        item {
            SectionHeader("Hardening Audit", subtitle = "On-device security & policy protections")
        }
        items(report.checks, key = { it.id }) { check ->
            SentinelCard(
                borderColor = if (check.passed) SentinelColors.BorderSubtle else SentinelColors.Warning.copy(alpha = 0.6f)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (check.passed) Icons.Default.CheckCircle else Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = if (check.passed) SentinelColors.Success else SentinelColors.Warning,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(check.title, style = MaterialTheme.typography.titleSmall)
                        Text(check.detail, style = MaterialTheme.typography.bodySmall)
                    }
                    StatusChip(if (check.passed) "PASS" else "FIX", if (check.passed) SentinelColors.Success else SentinelColors.Warning)
                }
            }
        }

        // Transparent Play Protect explainer card
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SentinelColors.Surface,
                border = BorderStroke(1.dp, SentinelColors.Border)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Info, contentDescription = null, tint = SentinelColors.Accent, modifier = Modifier.size(18.dp))
                        Text("About Google Play Protect", style = MaterialTheme.typography.titleSmall)
                    }
                    Text(
                        "Android shows a caution warning for any sideloaded APK that isn't distributed via Google Play — especially when it includes Accessibility features. Androbi enforces HTTPS-only TLS, backup exclusion, minimal permissions (no WAKE_LOCK or battery-exemption requests), and an explicit Prominent Disclosure screen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SentinelColors.TextSecondary
                    )
                    Button(
                        onClick = onReviewDisclosure,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = SentinelColors.SurfaceHigh)
                    ) {
                        Text("Review Accessibility Disclosure", color = SentinelColors.TextPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun SecuritySwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF041C16),
                checkedTrackColor = SentinelColors.Primary
            )
        )
    }
}
