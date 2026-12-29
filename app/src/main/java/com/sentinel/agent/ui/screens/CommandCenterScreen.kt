package com.sentinel.agent.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Preview
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sentinel.agent.core.AgentRunState
import com.sentinel.agent.core.AgentStep
import com.sentinel.agent.core.StepStatus
import com.sentinel.agent.ui.MainViewModel
import com.sentinel.agent.ui.components.ConfirmationBanner
import com.sentinel.agent.ui.components.PulsingStatusDot
import com.sentinel.agent.ui.components.RiskBadge
import com.sentinel.agent.ui.components.SectionHeader
import com.sentinel.agent.ui.components.SentinelCard
import com.sentinel.agent.ui.components.StatusChip
import com.sentinel.agent.ui.components.StepStatusBadge
import com.sentinel.agent.ui.theme.SentinelColors

@Composable
fun CommandCenterScreen(
    viewModel: MainViewModel,
    onOpenSettingsTab: () -> Unit,
    onOpenMonitorTab: () -> Unit
) {
    val serviceConnected by viewModel.serviceConnected.collectAsStateWithLifecycle()
    val snapshot by viewModel.screenSnapshot.collectAsStateWithLifecycle()
    val eventCount by viewModel.eventCount.collectAsStateWithLifecycle()
    val runtime by viewModel.runtimeState.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val draft by viewModel.commandDraft.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val apiKeyPresent by viewModel.apiKeyPresent.collectAsStateWithLifecycle()
    val workflows by viewModel.workflows.collectAsStateWithLifecycle()

    val quickPrompts = listOf(
        "Open Settings, then scroll down and tap Display",
        "Set brightness to 40%, then turn on flashlight",
        "Set ringer to vibrate, then open Chrome",
        "Open wifi settings, then wait 2 seconds",
        "Take a screenshot"
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(text = "Sentinel Agent", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "Autonomous Screen & System Controller",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                StatusChip(
                    text = if (apiKeyPresent) "HYBRID AI" else "LOCAL NLP",
                    color = if (apiKeyPresent) SentinelColors.Primary else SentinelColors.Accent
                )
            }
        }

        // Hero live status card
        item {
            val activeColor = when {
                runtime.runState == AgentRunState.AWAITING_CONFIRMATION -> SentinelColors.Warning
                runtime.runState == AgentRunState.FAILED -> SentinelColors.Danger
                runtime.isBusy -> SentinelColors.Primary
                serviceConnected -> SentinelColors.Success
                else -> SentinelColors.Warning
            }
            SentinelCard(
                borderColor = activeColor.copy(alpha = 0.45f),
                backgroundColor = SentinelColors.SurfaceElevated
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PulsingStatusDot(
                                color = activeColor,
                                active = serviceConnected || runtime.isBusy
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = when {
                                    runtime.isBusy -> runtime.runState.name.replace('_', ' ')
                                    serviceConnected -> "Monitoring Active"
                                    else -> "Accessibility Required"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = activeColor
                            )
                        }
                        if (runtime.plannerUsed.isNotBlank()) {
                            StatusChip(text = runtime.plannerUsed, color = SentinelColors.TextSecondary)
                        }
                    }

                    Text(
                        text = runtime.statusMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SentinelColors.TextPrimary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetricPill(
                            label = "ACTIVE APP",
                            value = snapshot.packageName.substringAfterLast('.').ifBlank { "—" },
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onOpenMonitorTab() }
                        )
                        MetricPill(
                            label = "UI NODES",
                            value = "${snapshot.nodes.size} (${snapshot.interactiveCount} int)",
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onOpenMonitorTab() }
                        )
                        MetricPill(
                            label = "EVENTS",
                            value = eventCount.toString(),
                            modifier = Modifier.weight(0.75f)
                        )
                    }

                    if (!serviceConnected) {
                        Button(
                            onClick = { viewModel.systemController.openAccessibilitySettings() },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = SentinelColors.Warning)
                        ) {
                            Icon(Icons.Default.Security, contentDescription = null, tint = Color(0xFF1F1300))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Enable Sentinel Accessibility Service",
                                color = Color(0xFF1F1300),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else if (runtime.isBusy) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.pauseOrResume() },
                                modifier = Modifier.weight(1f),
                                border = BorderStroke(1.dp, SentinelColors.Primary.copy(alpha = 0.5f))
                            ) {
                                Icon(
                                    if (runtime.runState == AgentRunState.PAUSED) Icons.Default.PlayArrow else Icons.Default.Pause,
                                    contentDescription = null,
                                    tint = SentinelColors.Primary
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (runtime.runState == AgentRunState.PAUSED) "Resume" else "Pause",
                                    color = SentinelColors.Primary
                                )
                            }
                            Button(
                                onClick = { viewModel.stopAgent() },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = SentinelColors.Danger)
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = null, tint = Color.White)
                                Spacer(Modifier.width(6.dp))
                                Text("Emergency Stop", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Permission strip when optional powers are missing
        if (!permissions.canWriteSettings || !permissions.dndPolicyAccess || !permissions.notificationsEnabled) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!permissions.canWriteSettings) {
                        PermissionBadge("Grant Write Settings") {
                            viewModel.systemController.openWriteSettingsPermission()
                        }
                    }
                    if (!permissions.dndPolicyAccess) {
                        PermissionBadge("Grant DND Access") {
                            viewModel.systemController.openDndPolicySettings()
                        }
                    }
                    if (!permissions.notificationsEnabled) {
                        PermissionBadge("Enable Notifications") {
                            viewModel.systemController.openAppNotificationSettings()
                        }
                    }
                    PermissionBadge("Configure AI Key", color = SentinelColors.Primary, onClick = onOpenSettingsTab)
                }
            }
        }

        // Inline sensitive action confirmation gate
        runtime.pendingConfirmationStep?.let { pending ->
            item {
                ConfirmationBanner(
                    step = pending,
                    onApprove = { viewModel.respondConfirmation(true) },
                    onDecline = { viewModel.respondConfirmation(false) }
                )
            }
        }

        // Multi-step NLP command composer
        item {
            SentinelCard {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SectionHeader(
                        title = "Command Composer",
                        subtitle = "Chain multi-step instructions using \"then\", \";\", or \"->\""
                    )
                    OutlinedTextField(
                        value = draft,
                        onValueChange = viewModel::updateCommandDraft,
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4,
                        placeholder = {
                            Text(
                                "e.g. Open Settings, then scroll to find Battery, then set brightness to 35%",
                                color = SentinelColors.TextMuted
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SentinelColors.Primary,
                            unfocusedBorderColor = SentinelColors.Border,
                            focusedContainerColor = SentinelColors.Background,
                            unfocusedContainerColor = SentinelColors.Background,
                            focusedTextColor = SentinelColors.TextPrimary,
                            unfocusedTextColor = SentinelColors.TextPrimary
                        )
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        quickPrompts.forEach { sample ->
                            FilterChip(
                                selected = false,
                                onClick = { viewModel.updateCommandDraft(sample) },
                                label = { Text(sample, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = SentinelColors.SurfaceElevated,
                                    labelColor = SentinelColors.TextSecondary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = false,
                                    borderColor = SentinelColors.Border
                                )
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.previewCommand() },
                            enabled = draft.isNotBlank() && !runtime.isBusy,
                            modifier = Modifier.weight(1f),
                            border = BorderStroke(1.dp, SentinelColors.Border)
                        ) {
                            Icon(Icons.Default.Preview, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Preview Plan")
                        }
                        Button(
                            onClick = { viewModel.runCommand() },
                            enabled = draft.isNotBlank(),
                            modifier = Modifier.weight(1.2f),
                            colors = ButtonDefaults.buttonColors(containerColor = SentinelColors.Primary)
                        ) {
                            Icon(
                                Icons.Default.Bolt,
                                contentDescription = null,
                                tint = Color(0xFF061621),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Execute", color = Color(0xFF061621), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Live execution timeline
        if (runtime.steps.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Execution Plan",
                    subtitle = "Mode: ${runtime.plannerUsed.ifBlank { settings.plannerMode.name }}"
                )
            }
            items(runtime.steps, key = { it.id }) { step ->
                StepRowCard(step)
            }
        }

        // Quick saved workflows
        if (workflows.isNotEmpty()) {
            item {
                SectionHeader(title = "Quick Workflows", subtitle = "One-tap multi-step automations")
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    workflows.take(5).forEach { wf ->
                        Surface(
                            modifier = Modifier
                                .width(188.dp)
                                .clickable { viewModel.runCommand(wf.commandChain, wf.id) },
                            shape = RoundedCornerShape(14.dp),
                            color = SentinelColors.Surface,
                            border = BorderStroke(1.dp, SentinelColors.BorderSubtle)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StatusChip(text = wf.category.uppercase(), color = SentinelColors.Accent)
                                    Icon(
                                        Icons.Default.PlayArrow,
                                        contentDescription = "Run ${wf.name}",
                                        tint = SentinelColors.Primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Text(wf.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    wf.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricPill(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = SentinelColors.Background,
        border = BorderStroke(1.dp, SentinelColors.BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(text = label, style = MaterialTheme.typography.labelSmall)
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PermissionBadge(label: String, color: Color = SentinelColors.Warning, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f))
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            style = MaterialTheme.typography.labelMedium,
            color = color
        )
    }
}

@Composable
private fun StepRowCard(step: AgentStep) {
    val border = when (step.status) {
        StepStatus.RUNNING -> SentinelColors.Primary
        StepStatus.FAILED -> SentinelColors.Danger.copy(alpha = 0.7f)
        StepStatus.WAITING_CONFIRMATION -> SentinelColors.Warning
        else -> SentinelColors.BorderSubtle
    }
    SentinelCard(borderColor = border) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when (step.status) {
                StepStatus.RUNNING -> CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = SentinelColors.Primary
                )
                StepStatus.SUCCEEDED -> Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = SentinelColors.Success,
                    modifier = Modifier.size(20.dp)
                )
                StepStatus.FAILED -> Icon(
                    Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = SentinelColors.Danger,
                    modifier = Modifier.size(20.dp)
                )
                else -> Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = SentinelColors.SurfaceHigh
                ) {
                    Text(
                        text = "${step.index + 1}",
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = SentinelColors.TextSecondary
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(step.description, style = MaterialTheme.typography.bodyMedium)
                if (step.resultMessage.isNotBlank()) {
                    Text(
                        step.resultMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (step.status == StepStatus.FAILED) SentinelColors.Danger else SentinelColors.TextSecondary
                    )
                } else if (step.rawClause.isNotBlank() && step.rawClause != step.description) {
                    Text(
                        "From: \"${step.rawClause}\"",
                        style = MaterialTheme.typography.bodySmall,
                        color = SentinelColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StepStatusBadge(step.status)
                RiskBadge(step.riskLevel)
            }
        }
    }
}
