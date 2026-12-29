package com.sentinel.agent.ui.screens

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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sentinel.agent.core.LogLevel
import com.sentinel.agent.core.SavedWorkflow
import com.sentinel.agent.ui.MainViewModel
import com.sentinel.agent.ui.components.SectionHeader
import com.sentinel.agent.ui.components.SentinelCard
import com.sentinel.agent.ui.components.StatusChip
import com.sentinel.agent.ui.theme.SentinelColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WorkflowsHistoryScreen(
    viewModel: MainViewModel,
    onRunWorkflow: (commandChain: String, workflowId: String?) -> Unit
) {
    val workflows by viewModel.workflows.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()

    var section by remember { mutableIntStateOf(0) }
    var showCreateDialog by remember { mutableStateOf(false) }

    val timeFmt = remember { SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Workflows & Audit", style = MaterialTheme.typography.headlineSmall)
                    Text("Reusable macros, run history, and event trace", style = MaterialTheme.typography.bodySmall)
                }
                if (section == 0) {
                    Button(
                        onClick = { showCreateDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = SentinelColors.Primary),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = Color(0xFF061621), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New", color = Color(0xFF061621), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item {
            val labels = listOf("Macros (${workflows.size})", "Runs (${history.size})", "Log (${logs.size})")
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                labels.forEachIndexed { idx, label ->
                    SegmentedButton(
                        selected = section == idx,
                        onClick = { section = idx },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = labels.size),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = SentinelColors.PrimaryMuted,
                            activeContentColor = SentinelColors.Primary,
                            inactiveContainerColor = SentinelColors.Surface,
                            inactiveContentColor = SentinelColors.TextSecondary
                        )
                    ) {
                        Text(label, maxLines = 1, fontSize = 12.sp)
                    }
                }
            }
        }

        when (section) {
            0 -> {
                items(workflows, key = { it.id }) { wf ->
                    SentinelCard {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    StatusChip(wf.category.uppercase(), SentinelColors.Accent)
                                    Spacer(Modifier.width(8.dp))
                                    Text(wf.name, style = MaterialTheme.typography.titleSmall)
                                }
                                Text("${wf.runCount} runs", style = MaterialTheme.typography.labelSmall)
                            }
                            if (wf.description.isNotBlank()) {
                                Text(wf.description, style = MaterialTheme.typography.bodySmall)
                            }
                            Text(
                                text = wf.commandChain,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = SentinelColors.Primary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                IconButton(onClick = { viewModel.deleteWorkflow(wf.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = SentinelColors.TextMuted)
                                }
                                Button(
                                    onClick = { onRunWorkflow(wf.commandChain, wf.id) },
                                    colors = ButtonDefaults.buttonColors(containerColor = SentinelColors.Primary)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color(0xFF061621))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Run", color = Color(0xFF061621), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
            1 -> {
                if (history.isEmpty()) {
                    item {
                        SentinelCard {
                            Text(
                                "No executed commands recorded yet.",
                                modifier = Modifier.padding(20.dp),
                                color = SentinelColors.TextSecondary
                            )
                        }
                    }
                } else {
                    item {
                        SectionHeader(
                            title = "Recent Executions",
                            trailing = {
                                TextButton(onClick = { viewModel.clearHistory() }) {
                                    Text("Clear All", color = SentinelColors.Danger)
                                }
                            }
                        )
                    }
                    items(history, key = { it.id }) { item ->
                        val color = when (item.status) {
                            "COMPLETED" -> SentinelColors.Success
                            "FAILED" -> SentinelColors.Danger
                            "CANCELLED" -> SentinelColors.Warning
                            else -> SentinelColors.TextSecondary
                        }
                        SentinelCard {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StatusChip(item.status, color)
                                    Text(
                                        "${timeFmt.format(Date(item.timestampMs))} • ${item.durationMs}ms",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                Text(item.goal, style = MaterialTheme.typography.titleSmall)
                                Text(item.summary, style = MaterialTheme.typography.bodySmall)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "${item.succeededCount}/${item.stepCount} steps • ${item.plannerUsed}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                    Row {
                                        IconButton(onClick = { viewModel.deleteHistoryItem(item.id) }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = SentinelColors.TextMuted)
                                        }
                                        TextButton(onClick = { onRunWorkflow(item.goal, null) }) {
                                            Text("Re-run", color = SentinelColors.Primary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            2 -> {
                item {
                    SectionHeader(
                        title = "System Audit Log",
                        subtitle = "Persisted SQLite trace of perception & actions",
                        trailing = {
                            TextButton(onClick = { viewModel.clearLogs() }) {
                                Text("Clear", color = SentinelColors.Danger)
                            }
                        }
                    )
                }
                if (logs.isEmpty()) {
                    item {
                        SentinelCard {
                            Text("Audit log is empty.", modifier = Modifier.padding(20.dp), color = SentinelColors.TextSecondary)
                        }
                    }
                } else {
                    items(logs, key = { "${it.id}-${it.timestampMs}" }) { entry ->
                        val levelColor = when (entry.level) {
                            LogLevel.ERROR -> SentinelColors.Danger
                            LogLevel.WARN -> SentinelColors.Warning
                            LogLevel.ACTION -> SentinelColors.Primary
                            LogLevel.DEBUG -> SentinelColors.TextMuted
                            LogLevel.INFO -> SentinelColors.Success
                        }
                        SentinelCard {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "${entry.level.name} · ${entry.tag}",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        color = levelColor,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        timeFmt.format(Date(entry.timestampMs)),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                Text(entry.message, style = MaterialTheme.typography.bodySmall, color = SentinelColors.TextPrimary)
                                if (entry.packageName.isNotBlank()) {
                                    Text(entry.packageName, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateWorkflowDialog(
            onDismiss = { showCreateDialog = false },
            onSave = { name, desc, chain, category ->
                viewModel.saveWorkflow(
                    SavedWorkflow(
                        id = "",
                        name = name,
                        description = desc,
                        commandChain = chain,
                        category = category
                    )
                )
                showCreateDialog = false
            }
        )
    }
}

@Composable
private fun CreateWorkflowDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, description: String, commandChain: String, category: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var chain by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Custom") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SentinelColors.SurfaceElevated,
        title = { Text("New Multi-Step Macro", color = SentinelColors.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp)
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Category") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp)
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp)
                )
                OutlinedTextField(
                    value = chain,
                    onValueChange = { chain = it },
                    label = { Text("Command chain") },
                    placeholder = { Text("open Settings, then set brightness to 30%") },
                    minLines = 2,
                    shape = RoundedCornerShape(10.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, description, chain, category) },
                enabled = name.isNotBlank() && chain.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = SentinelColors.Primary)
            ) {
                Text("Save", color = Color(0xFF061621), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SentinelColors.TextSecondary)
            }
        }
    )
}
