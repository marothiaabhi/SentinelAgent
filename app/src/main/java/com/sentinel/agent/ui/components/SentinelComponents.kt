package com.sentinel.agent.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sentinel.agent.core.AgentStep
import com.sentinel.agent.core.RiskLevel
import com.sentinel.agent.core.StepStatus
import com.sentinel.agent.ui.theme.SentinelColors

@Composable
fun PulsingStatusDot(
    color: Color,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val scale by transition.animateFloat(
        initialValue = 1f,
        targetValue = if (active) 2.1f else 1f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Restart),
        label = "pulseScale"
    )
    val alpha by transition.animateFloat(
        initialValue = if (active) 0.55f else 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Restart),
        label = "pulseAlpha"
    )
    Box(modifier = modifier.size(16.dp), contentAlignment = Alignment.Center) {
        if (active) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .scale(scale)
                    .alpha(alpha)
                    .background(color, CircleShape)
            )
        }
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(color, CircleShape)
        )
    }
}

@Composable
fun SentinelCard(
    modifier: Modifier = Modifier,
    borderColor: Color = SentinelColors.BorderSubtle,
    backgroundColor: Color = SentinelColors.Surface,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = backgroundColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        content()
    }
}

@Composable
fun StatusChip(
    text: String,
    color: Color,
    backgroundColor: Color = color.copy(alpha = 0.14f)
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = backgroundColor,
        border = BorderStroke(0.5.dp, color.copy(alpha = 0.35f))
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = color
        )
    }
}

@Composable
fun RiskBadge(risk: RiskLevel) {
    val (label, color) = when (risk) {
        RiskLevel.LOW -> "LOW" to SentinelColors.Success
        RiskLevel.MEDIUM -> "MED" to SentinelColors.Warning
        RiskLevel.HIGH -> "HIGH" to SentinelColors.Danger
        RiskLevel.CRITICAL -> "CRIT" to SentinelColors.Danger
    }
    if (risk != RiskLevel.LOW) {
        StatusChip(text = label, color = color)
    }
}

@Composable
fun StepStatusBadge(status: StepStatus) {
    val (label, color) = when (status) {
        StepStatus.PENDING -> "QUEUED" to SentinelColors.TextMuted
        StepStatus.RUNNING -> "RUNNING" to SentinelColors.Primary
        StepStatus.WAITING_CONFIRMATION -> "CONFIRM" to SentinelColors.Warning
        StepStatus.SUCCEEDED -> "DONE" to SentinelColors.Success
        StepStatus.SKIPPED -> "SKIPPED" to SentinelColors.TextSecondary
        StepStatus.FAILED -> "FAILED" to SentinelColors.Danger
    }
    StatusChip(text = label, color = color)
}

@Composable
fun ConfirmationBanner(
    step: AgentStep,
    onApprove: () -> Unit,
    onDecline: () -> Unit
) {
    SentinelCard(
        borderColor = SentinelColors.Warning,
        backgroundColor = SentinelColors.WarningMuted.copy(alpha = 0.55f)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = SentinelColors.Warning,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Sensitive Action Confirmation",
                    style = MaterialTheme.typography.titleSmall,
                    color = SentinelColors.Warning
                )
            }
            Text(
                text = step.description,
                style = MaterialTheme.typography.bodyMedium
            )
            if (step.rawClause.isNotBlank() && step.rawClause != step.description) {
                Text(
                    text = "Reason: ${step.rawClause}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDecline,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, SentinelColors.Border)
                ) {
                    Text("Decline", color = SentinelColors.TextPrimary)
                }
                Button(
                    onClick = onApprove,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = SentinelColors.Warning)
                ) {
                    Text("Approve & Run", color = Color(0xFF1F1300), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            if (!subtitle.isNullOrBlank()) {
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall)
            }
        }
        trailing?.invoke()
    }
}
