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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sentinel.agent.core.AgentSettings
import com.sentinel.agent.core.PlannerMode
import com.sentinel.agent.ui.MainViewModel
import com.sentinel.agent.ui.components.SectionHeader
import com.sentinel.agent.ui.components.SentinelCard
import com.sentinel.agent.ui.theme.SentinelColors

@Composable
fun SettingsScreen(viewModel: MainViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val apiTestStatus by viewModel.apiTestStatus.collectAsStateWithLifecycle()
    val isTesting by viewModel.isTestingApi.collectAsStateWithLifecycle()

    var apiKeyInput by remember { mutableStateOf(viewModel.getApiKey()) }
    var showKey by remember { mutableStateOf(false) }
    var newBlockedPkg by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text("Agent Settings", style = MaterialTheme.typography.headlineSmall)
                Text("AI planner, privacy guardrails, execution tuning, and permissions", style = MaterialTheme.typography.bodySmall)
            }
        }

        // AI Planner configuration
        item {
            SentinelCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "AI Planner & Gemini API",
                        subtitle = "Key stored encrypted in Android Keystore (store=false for screen privacy)"
                    )

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PlannerMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.plannerMode == mode,
                                onClick = { viewModel.setPlannerMode(mode) },
                                label = { Text(mode.name.replace('_', ' ')) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SentinelColors.PrimaryMuted,
                                    selectedLabelColor = SentinelColors.Primary
                                )
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AgentSettings.SUPPORTED_MODELS.forEach { model ->
                            FilterChip(
                                selected = settings.geminiModel == model,
                                onClick = { viewModel.setGeminiModel(model) },
                                label = { Text(model) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SentinelColors.PrimaryMuted,
                                    selectedLabelColor = SentinelColors.Primary
                                )
                            )
                        }
                    }

                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Gemini API Key (optional)") },
                        placeholder = { Text("Leave blank for offline Local NLP") },
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(
                                    if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Toggle key visibility"
                                )
                            }
                        },
                        shape = RoundedCornerShape(10.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.testGeminiConnection(apiKeyInput) },
                            enabled = !isTesting,
                            modifier = Modifier.weight(1f),
                            border = BorderStroke(1.dp, SentinelColors.Border)
                        ) {
                            Text(if (isTesting) "Testing..." else "Test Key")
                        }
                        Button(
                            onClick = { viewModel.saveApiKey(apiKeyInput) },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = SentinelColors.Primary)
                        ) {
                            Text("Save Key", color = Color(0xFF061621), fontWeight = FontWeight.Bold)
                        }
                    }

                    apiTestStatus?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (msg.startsWith("Failed")) SentinelColors.Danger else SentinelColors.Success
                        )
                    }
                }
            }
        }

        // Monitoring & execution controls
        item {
            SentinelCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader("Monitoring & Control")
                    SettingToggle(
                        title = "Continuous Screen Monitoring",
                        subtitle = "Parse Accessibility events in the background",
                        checked = settings.monitoringEnabled,
                        onCheckedChange = viewModel::setMonitoringEnabled
                    )
                    SettingToggle(
                        title = "Floating Agent Overlay Pill",
                        subtitle = "Show live progress & Stop button over other apps",
                        checked = settings.overlayEnabled,
                        onCheckedChange = viewModel::setOverlayEnabled
                    )
                    SettingToggle(
                        title = "Gesture Visual Feedback",
                        subtitle = "Flash cyan ripples on synthesized taps & swipes",
                        checked = settings.visualGestureFeedback,
                        onCheckedChange = viewModel::setVisualGestureFeedback
                    )

                    Text(
                        "Event Debounce: ${settings.eventDebounceMs}ms",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = settings.eventDebounceMs.toFloat(),
                        onValueChange = { viewModel.setEventDebounceMs(it.toLong()) },
                        valueRange = 80f..1000f,
                        colors = SliderDefaults.colors(
                            thumbColor = SentinelColors.Primary,
                            activeTrackColor = SentinelColors.Primary
                        )
                    )

                    Text(
                        "Inter-Step Delay: ${settings.stepDelayMs}ms",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = settings.stepDelayMs.toFloat(),
                        onValueChange = { viewModel.setStepDelayMs(it.toLong()) },
                        valueRange = 200f..2000f,
                        colors = SliderDefaults.colors(
                            thumbColor = SentinelColors.Primary,
                            activeTrackColor = SentinelColors.Primary
                        )
                    )

                    Text(
                        "Max Autonomous Steps (ReAct): ${settings.maxAutonomousSteps}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = settings.maxAutonomousSteps.toFloat(),
                        onValueChange = { viewModel.setMaxSteps(it.toInt()) },
                        valueRange = 3f..25f,
                        steps = 21,
                        colors = SliderDefaults.colors(
                            thumbColor = SentinelColors.Primary,
                            activeTrackColor = SentinelColors.Primary
                        )
                    )
                }
            }
        }

        // Safety & Privacy guardrails
        item {
            SentinelCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "Safety & Privacy Guardrails",
                        subtitle = "Protect passwords, payments, and destructive actions"
                    )
                    SettingToggle(
                        title = "Confirm High-Risk Actions",
                        subtitle = "Pause for approval before delete/pay/reset/send actions",
                        checked = settings.confirmSensitiveActions,
                        onCheckedChange = viewModel::setConfirmSensitive
                    )
                    SettingToggle(
                        title = "Redact Sensitive Fields",
                        subtitle = "Mask password, OTP, PIN, and card fields automatically",
                        checked = settings.privacyRedactionEnabled,
                        onCheckedChange = viewModel::setPrivacyRedaction
                    )

                    Text("Blocked Packages (${settings.blockedPackages.size})", style = MaterialTheme.typography.titleSmall)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = newBlockedPkg,
                            onValueChange = { newBlockedPkg = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            placeholder = { Text("com.example.bank") },
                            shape = RoundedCornerShape(10.dp)
                        )
                        IconButton(
                            onClick = {
                                viewModel.addBlockedPackage(newBlockedPkg)
                                newBlockedPkg = ""
                            }
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Add package", tint = SentinelColors.Primary)
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        settings.blockedPackages.sorted().forEach { pkg ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = SentinelColors.Background,
                                border = BorderStroke(1.dp, SentinelColors.BorderSubtle)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(pkg, style = MaterialTheme.typography.labelSmall, color = SentinelColors.TextSecondary)
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Remove $pkg",
                                        tint = SentinelColors.TextMuted,
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clickable { viewModel.removeBlockedPackage(pkg) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Permissions checklist
        item {
            SentinelCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader("System Permissions")
                    PermissionRow("Accessibility Service", "Screen reading, gestures & global nav", permissions.accessibilityEnabled) {
                        viewModel.systemController.openAccessibilitySettings()
                    }
                    PermissionRow("Notifications", "Foreground execution status & Stop button", permissions.notificationsEnabled) {
                        viewModel.systemController.openAppNotificationSettings()
                    }
                    PermissionRow("Modify System Settings", "Brightness & auto-rotate control", permissions.canWriteSettings) {
                        viewModel.systemController.openWriteSettingsPermission()
                    }
                    PermissionRow("Do Not Disturb Access", "Silent ringer & DND toggle", permissions.dndPolicyAccess) {
                        viewModel.systemController.openDndPolicySettings()
                    }
                    PermissionRow("Battery Optimization Exempt", "Reliable continuous background monitoring", permissions.ignoringBatteryOptimizations) {
                        viewModel.systemController.openBatteryOptimizationSettings()
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingToggle(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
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
                checkedThumbColor = Color(0xFF061621),
                checkedTrackColor = SentinelColors.Primary
            )
        )
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onAction)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.WarningAmber,
            contentDescription = null,
            tint = if (granted) SentinelColors.Success else SentinelColors.Warning,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Text(
            text = if (granted) "GRANTED" else "FIX",
            style = MaterialTheme.typography.labelMedium,
            color = if (granted) SentinelColors.Success else SentinelColors.Primary
        )
    }
}
