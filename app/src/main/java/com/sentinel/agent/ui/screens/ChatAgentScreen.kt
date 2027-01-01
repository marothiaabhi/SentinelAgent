package com.sentinel.agent.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RemoveRedEye
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sentinel.agent.core.AgentStep
import com.sentinel.agent.core.ChatMessage
import com.sentinel.agent.core.ChatRole
import com.sentinel.agent.core.StepStatus
import com.sentinel.agent.ui.MainViewModel
import com.sentinel.agent.ui.components.ConfirmationBanner
import com.sentinel.agent.ui.components.MarkdownText
import com.sentinel.agent.ui.components.PulsingStatusDot
import com.sentinel.agent.ui.components.RiskBadge
import com.sentinel.agent.ui.theme.SentinelColors

@Composable
fun ChatAgentScreen(
    viewModel: MainViewModel,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val draft by viewModel.commandDraft.collectAsStateWithLifecycle()
    val includeScreen by viewModel.includeScreenContext.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGeneratingChat.collectAsStateWithLifecycle()
    val runtime by viewModel.runtimeState.collectAsStateWithLifecycle()
    val serviceConnected by viewModel.serviceConnected.collectAsStateWithLifecycle()
    val apiKeyPresent by viewModel.apiKeyPresent.collectAsStateWithLifecycle()
    val isListening by viewModel.isListening.collectAsStateWithLifecycle()
    val partialText by viewModel.voicePartialText.collectAsStateWithLifecycle()
    val voiceError by viewModel.voiceError.collectAsStateWithLifecycle()
    val speakingId by viewModel.speakingMessageId.collectAsStateWithLifecycle()
    val snapshot by viewModel.screenSnapshot.collectAsStateWithLifecycle()

    val listState = rememberLazyListState()
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startVoiceInput()
        }
    }

    LaunchedEffect(messages.size, messages.lastOrNull()?.content, messages.lastOrNull()?.steps?.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SentinelColors.Background)
            .imePadding()
    ) {
        // Conversation feed or ChatGPT-style centered empty state
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (messages.isEmpty()) {
                EmptyChatHero(
                    serviceConnected = serviceConnected,
                    apiKeyPresent = apiKeyPresent,
                    onSuggestionClick = { viewModel.sendChatMessage(it) },
                    onEnableAccessibility = { viewModel.systemController.openAccessibilitySettings() },
                    onOpenSettings = onOpenSettings
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        if (msg.role == ChatRole.USER) {
                            UserMessageBubble(msg)
                        } else {
                            AssistantMessageRow(
                                message = msg,
                                isSpeaking = speakingId == msg.id,
                                onCopy = { viewModel.copyText(msg.content) },
                                onCopyCode = { viewModel.copyText(it) },
                                onSpeak = { viewModel.toggleSpeakMessage(msg) }
                            )
                        }
                    }

                    // Inline confirmation banner when an action step needs user approval
                    runtime.pendingConfirmationStep?.let { pending ->
                        item(key = "confirm-${pending.id}") {
                            ConfirmationBanner(
                                step = pending,
                                onApprove = { viewModel.respondConfirmation(true) },
                                onDecline = { viewModel.respondConfirmation(false) }
                            )
                        }
                    }

                    item { Spacer(Modifier.height(6.dp)) }
                }
            }
        }

        // Live voice listening indicator bar
        AnimatedVisibility(visible = isListening || voiceError != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(14.dp),
                color = if (isListening) SentinelColors.PrimaryMuted else SentinelColors.DangerMuted,
                border = BorderStroke(
                    1.dp,
                    if (isListening) SentinelColors.Primary.copy(alpha = 0.5f) else SentinelColors.Danger.copy(alpha = 0.5f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isListening) {
                        PulsingStatusDot(color = SentinelColors.Primary, active = true)
                        Text(
                            text = partialText.ifBlank { "Listening (English / Hindi / Hinglish)..." },
                            style = MaterialTheme.typography.bodySmall,
                            color = SentinelColors.TextPrimary,
                            modifier = Modifier.weight(1f),
                            maxLines = 2
                        )
                    } else {
                        Text(
                            text = voiceError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = SentinelColors.Danger,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Floating ChatGPT-style pill composer
        val busy = isGenerating || runtime.isBusy
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            shape = RoundedCornerShape(28.dp),
            color = SentinelColors.SurfaceElevated,
            border = BorderStroke(1.dp, SentinelColors.Border)
        ) {
            Column(modifier = Modifier.padding(start = 10.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)) {
                if (includeScreen && serviceConnected && snapshot.packageName.isNotBlank()) {
                    Text(
                        text = "Seeing: ${snapshot.packageName.substringAfterLast('.')} (${snapshot.interactiveCount} controls)",
                        fontSize = 10.5.sp,
                        color = SentinelColors.Accent,
                        modifier = Modifier.padding(start = 8.dp, top = 2.dp, bottom = 2.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom
                ) {
                    // Toggle attaching live screen context
                    IconButton(
                        onClick = { viewModel.toggleScreenContext() },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = if (includeScreen) Icons.Default.RemoveRedEye else Icons.Outlined.VisibilityOff,
                            contentDescription = "Toggle screen context",
                            tint = if (includeScreen) SentinelColors.Accent else SentinelColors.TextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Auto-growing prompt field
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp, vertical = 9.dp)
                    ) {
                        if (draft.isEmpty()) {
                            Text(
                                text = "Ask Androbi or command phone...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SentinelColors.TextMuted
                            )
                        }
                        BasicTextField(
                            value = draft,
                            onValueChange = viewModel::updateCommandDraft,
                            modifier = Modifier.fillMaxWidth(),
                            maxLines = 5,
                            textStyle = TextStyle(
                                color = SentinelColors.TextPrimary,
                                fontSize = 15.sp,
                                lineHeight = 21.sp
                            ),
                            cursorBrush = SolidColor(SentinelColors.Primary)
                        )
                    }

                    // Voice Mic button
                    IconButton(
                        onClick = {
                            if (isListening) {
                                viewModel.stopVoiceInput()
                            } else {
                                val hasPerm = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasPerm) {
                                    viewModel.startVoiceInput()
                                } else {
                                    audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = if (isListening) Icons.Default.GraphicEq else Icons.Default.Mic,
                            contentDescription = "Voice input",
                            tint = if (isListening) SentinelColors.Danger else SentinelColors.TextSecondary,
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    Spacer(Modifier.width(2.dp))

                    // ChatGPT-style circular Send / Stop button
                    val canSend = draft.isNotBlank()
                    Surface(
                        modifier = Modifier
                            .size(38.dp)
                            .clickable(enabled = busy || canSend) {
                                if (busy) viewModel.stopAgent() else viewModel.sendChatMessage()
                            },
                        shape = CircleShape,
                        color = when {
                            busy -> Color.White
                            canSend -> Color.White
                            else -> SentinelColors.SurfaceHigh
                        }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (busy) Icons.Default.Stop else Icons.Default.ArrowUpward,
                                contentDescription = if (busy) "Stop" else "Send",
                                tint = if (busy || canSend) Color.Black else SentinelColors.TextMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyChatHero(
    serviceConnected: Boolean,
    apiKeyPresent: Boolean,
    onSuggestionClick: (String) -> Unit,
    onEnableAccessibility: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val suggestions = listOf(
        "What's on my screen?" to "Read live UI",
        "Settings kholo, phir Display tap karo" to "Hinglish chain",
        "Set brightness to 40%, then turn on flashlight" to "System control",
        "Namaste! Tum kya kar sakte ho?" to "Hindi chat"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            modifier = Modifier.size(56.dp),
            shape = CircleShape,
            color = SentinelColors.PrimaryMuted,
            border = BorderStroke(1.dp, SentinelColors.Primary.copy(alpha = 0.45f))
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = SentinelColors.Primary,
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        Text(
            text = "What can I help with?",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (apiKeyPresent) {
                "Chat in English/Hindi, analyze your screen, or automate apps."
            } else {
                "Use voice or text to control your phone. Add a Gemini key for full ChatGPT-style AI."
            },
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            color = SentinelColors.TextSecondary
        )

        Spacer(Modifier.height(22.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            suggestions.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    pair.forEach { (prompt, subtitle) ->
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onSuggestionClick(prompt) },
                            shape = RoundedCornerShape(16.dp),
                            color = SentinelColors.Surface,
                            border = BorderStroke(1.dp, SentinelColors.BorderSubtle)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = subtitle,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SentinelColors.Primary
                                )
                                Text(
                                    text = prompt,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SentinelColors.TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!serviceConnected || !apiKeyPresent) {
            Spacer(Modifier.height(18.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!serviceConnected) {
                    Surface(
                        modifier = Modifier.clickable(onClick = onEnableAccessibility),
                        shape = RoundedCornerShape(20.dp),
                        color = SentinelColors.WarningMuted,
                        border = BorderStroke(1.dp, SentinelColors.Warning.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Default.Security, contentDescription = null, tint = SentinelColors.Warning, modifier = Modifier.size(14.dp))
                            Text("Enable Accessibility", fontSize = 11.5.sp, color = SentinelColors.Warning, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                if (!apiKeyPresent) {
                    Surface(
                        modifier = Modifier.clickable(onClick = onOpenSettings),
                        shape = RoundedCornerShape(20.dp),
                        color = SentinelColors.SurfaceElevated,
                        border = BorderStroke(1.dp, SentinelColors.Border)
                    ) {
                        Text(
                            "+ Add Gemini Key",
                            fontSize = 11.5.sp,
                            color = SentinelColors.TextPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UserMessageBubble(message: ChatMessage) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 300.dp),
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp),
            color = SentinelColors.UserBubble
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SentinelColors.TextPrimary
                )
            }
        }
    }
}

@Composable
private fun AssistantMessageRow(
    message: ChatMessage,
    isSpeaking: Boolean,
    onCopy: () -> Unit,
    onCopyCode: (String) -> Unit,
    onSpeak: () -> Unit
) {
    var stepsExpanded by remember(message.id) { mutableStateOf(true) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        // Minimal ChatGPT-style assistant avatar
        Surface(
            modifier = Modifier.size(28.dp),
            shape = CircleShape,
            color = SentinelColors.PrimaryMuted,
            border = BorderStroke(1.dp, SentinelColors.Primary.copy(alpha = 0.45f))
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = SentinelColors.Primary,
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (message.content.isBlank() && message.isStreaming) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = SentinelColors.Primary
                    )
                    Text("Thinking...", style = MaterialTheme.typography.bodySmall, color = SentinelColors.TextSecondary)
                }
            } else if (message.content.isNotBlank()) {
                MarkdownText(
                    markdown = message.content,
                    onCopyCode = onCopyCode
                )
            }

            // Collapsible embedded tool-execution card (ChatGPT Agent / Operator style)
            if (message.steps.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SentinelColors.Surface,
                    border = BorderStroke(1.dp, SentinelColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val doneCount = message.steps.count { it.status == StepStatus.SUCCEEDED }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { stepsExpanded = !stepsExpanded },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Agent Actions ($doneCount/${message.steps.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = SentinelColors.Primary
                            )
                            Icon(
                                imageVector = if (stepsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = "Toggle steps",
                                tint = SentinelColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        AnimatedVisibility(visible = stepsExpanded) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                message.steps.forEach { step ->
                                    EmbeddedStepRow(step)
                                }
                            }
                        }
                    }
                }
            }

            // Action strip (Copy, Read Aloud, model badge)
            if (!message.isStreaming && message.content.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copy message",
                        tint = SentinelColors.TextMuted,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable(onClick = onCopy)
                    )
                    Icon(
                        imageVector = if (isSpeaking) Icons.Default.Stop else Icons.Default.VolumeUp,
                        contentDescription = if (isSpeaking) "Stop speaking" else "Read aloud",
                        tint = if (isSpeaking) SentinelColors.Primary else SentinelColors.TextMuted,
                        modifier = Modifier
                            .size(17.dp)
                            .clickable(onClick = onSpeak)
                    )
                    if (message.modelTag.isNotBlank()) {
                        Text(
                            text = message.modelTag,
                            fontSize = 10.5.sp,
                            color = SentinelColors.TextMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmbeddedStepRow(step: AgentStep) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        when (step.status) {
            StepStatus.RUNNING -> CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = SentinelColors.Primary
            )
            StepStatus.SUCCEEDED -> Icon(
                Icons.Default.CheckCircle,
                contentDescription = null,
                tint = SentinelColors.Success,
                modifier = Modifier.size(15.dp)
            )
            StepStatus.FAILED -> Icon(
                Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = SentinelColors.Danger,
                modifier = Modifier.size(15.dp)
            )
            else -> Box(
                modifier = Modifier
                    .size(14.dp)
                    .background(SentinelColors.SurfaceHigh, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text("${step.index + 1}", fontSize = 9.sp, color = SentinelColors.TextSecondary)
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(step.description, style = MaterialTheme.typography.bodySmall, color = SentinelColors.TextPrimary)
            if (step.resultMessage.isNotBlank()) {
                Text(
                    step.resultMessage,
                    fontSize = 11.sp,
                    color = if (step.status == StepStatus.FAILED) SentinelColors.Danger else SentinelColors.TextMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        RiskBadge(step.riskLevel)
    }
}
