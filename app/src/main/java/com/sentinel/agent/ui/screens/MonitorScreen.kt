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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sentinel.agent.core.UiNodeSnapshot
import com.sentinel.agent.ui.MainViewModel
import com.sentinel.agent.ui.components.SentinelCard
import com.sentinel.agent.ui.components.StatusChip
import com.sentinel.agent.ui.theme.SentinelColors

@Composable
fun MonitorScreen(viewModel: MainViewModel) {
    val snapshot by viewModel.screenSnapshot.collectAsStateWithLifecycle()
    val connected by viewModel.serviceConnected.collectAsStateWithLifecycle()
    val lastNotif by viewModel.lastNotification.collectAsStateWithLifecycle()
    val recentApps by viewModel.recentApps.collectAsStateWithLifecycle()

    var query by remember { mutableStateOf("") }
    var interactiveOnly by remember { mutableStateOf(false) }
    var editableOnly by remember { mutableStateOf(false) }
    var expandedIndex by remember { mutableStateOf<Int?>(null) }

    val filtered = remember(snapshot.nodes, query, interactiveOnly, editableOnly) {
        val q = query.trim().lowercase()
        snapshot.nodes.filter { node ->
            if (interactiveOnly && !node.isInteractive) return@filter false
            if (editableOnly && !node.isEditable) return@filter false
            if (q.isEmpty()) return@filter true
            node.text.lowercase().contains(q) ||
                node.contentDescription.lowercase().contains(q) ||
                node.viewId.lowercase().contains(q) ||
                node.shortClass.lowercase().contains(q)
        }
    }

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
                Column(modifier = Modifier.weight(1f)) {
                    Text("Live Screen Monitor", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = if (connected) "Streaming Accessibility UI hierarchy" else "Enable Accessibility to inspect screens",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                IconButton(onClick = { viewModel.refreshScreenSnapshot() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh snapshot", tint = SentinelColors.Primary)
                }
                IconButton(onClick = { viewModel.copyPromptContext() }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy LLM context", tint = SentinelColors.TextSecondary)
                }
            }
        }

        // Active window summary card
        item {
            SentinelCard(borderColor = if (snapshot.isBlockedPackage) SentinelColors.Warning else SentinelColors.BorderSubtle) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = snapshot.packageName.ifBlank { "No active package" },
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        StatusChip(
                            text = if (snapshot.isBlockedPackage) "REDACTED APP" else "HASH ${snapshot.structureHash.take(6)}",
                            color = if (snapshot.isBlockedPackage) SentinelColors.Warning else SentinelColors.Primary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("${snapshot.screenWidth}×${snapshot.screenHeight}", style = MaterialTheme.typography.labelSmall)
                        Text("nodes=${snapshot.nodes.size}", style = MaterialTheme.typography.labelSmall)
                        Text("interactive=${snapshot.interactiveCount}", style = MaterialTheme.typography.labelSmall)
                        Text("editable=${snapshot.editableCount}", style = MaterialTheme.typography.labelSmall)
                    }
                    if (lastNotif.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SentinelColors.Background,
                            border = BorderStroke(1.dp, SentinelColors.BorderSubtle)
                        ) {
                            Text(
                                text = "Last Notification: $lastNotif",
                                modifier = Modifier.padding(8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (recentApps.isNotEmpty()) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            recentApps.forEach { pkg ->
                                StatusChip(text = pkg.substringAfterLast('.'), color = SentinelColors.TextSecondary)
                            }
                        }
                    }
                }
            }
        }

        // Filter & Search bar
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = SentinelColors.TextMuted) },
                    placeholder = { Text("Filter by text, desc, class, or view ID") },
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SentinelColors.Primary,
                        unfocusedBorderColor = SentinelColors.Border,
                        focusedContainerColor = SentinelColors.Surface,
                        unfocusedContainerColor = SentinelColors.Surface
                    )
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = interactiveOnly,
                        onClick = { interactiveOnly = !interactiveOnly },
                        label = { Text("Interactive Only") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SentinelColors.PrimaryMuted,
                            selectedLabelColor = SentinelColors.Primary
                        )
                    )
                    FilterChip(
                        selected = editableOnly,
                        onClick = { editableOnly = !editableOnly },
                        label = { Text("Editable Inputs") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SentinelColors.PrimaryMuted,
                            selectedLabelColor = SentinelColors.Primary
                        )
                    )
                }
            }
        }

        if (snapshot.isBlockedPackage) {
            item {
                SentinelCard(borderColor = SentinelColors.Warning) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = SentinelColors.Warning)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "This package is in your Privacy Blocklist. Sentinel suppresses all screen parsing here.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        } else if (filtered.isEmpty()) {
            item {
                SentinelCard(borderColor = if (connected) SentinelColors.BorderSubtle else SentinelColors.Warning.copy(alpha = 0.6f)) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (connected) {
                                "No UI nodes match the current filter. Tap Refresh (↻) or switch to another app."
                            } else {
                                "Accessibility Service is OFF. On Android 13+, tap 'App Info' → ⋮ → 'Allow restricted settings', then enable Sentinel Autonomous Agent."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (connected) SentinelColors.TextSecondary else SentinelColors.TextPrimary
                        )
                        if (!connected) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { viewModel.systemController.openAppInfoSettings() },
                                    modifier = Modifier.weight(1f),
                                    border = BorderStroke(1.dp, SentinelColors.Border)
                                ) {
                                    Text("App Info", color = SentinelColors.TextPrimary)
                                }
                                Button(
                                    onClick = { viewModel.systemController.openAccessibilitySettings() },
                                    modifier = Modifier.weight(1.2f),
                                    colors = ButtonDefaults.buttonColors(containerColor = SentinelColors.Warning)
                                ) {
                                    Text("Accessibility", color = Color(0xFF1F1300), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            items(filtered, key = { "${it.index}-${it.bounds.left}-${it.bounds.top}" }) { node ->
                UiNodeCard(
                    node = node,
                    expanded = expandedIndex == node.index,
                    onToggle = { expandedIndex = if (expandedIndex == node.index) null else node.index },
                    onTapNode = { viewModel.inspectorTapNode(node.index, node.text.ifBlank { null }) }
                )
            }
        }
    }
}

@Composable
private fun UiNodeCard(
    node: UiNodeSnapshot,
    expanded: Boolean,
    onToggle: () -> Unit,
    onTapNode: () -> Unit
) {
    SentinelCard(
        modifier = Modifier.clickable(onClick = onToggle),
        borderColor = when {
            node.isRedacted -> SentinelColors.Warning.copy(alpha = 0.6f)
            expanded -> SentinelColors.Primary.copy(alpha = 0.6f)
            else -> SentinelColors.BorderSubtle
        }
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "[${node.index}]",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = SentinelColors.Primary
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = node.displayLabel,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = if (expanded) 4 else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = node.shortClass,
                    style = MaterialTheme.typography.labelSmall,
                    color = SentinelColors.Accent
                )
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (node.isClickable) StatusChip("CLICK", SentinelColors.Success)
                if (node.isEditable) StatusChip("EDIT", SentinelColors.Primary)
                if (node.isScrollable) StatusChip("SCROLL", SentinelColors.Accent)
                if (node.isCheckable) StatusChip(if (node.isChecked) "CHECKED" else "CHECK", SentinelColors.TextSecondary)
                if (node.isRedacted || node.isPassword) StatusChip("REDACTED", SentinelColors.Warning)
            }

            if (expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (node.viewId.isNotBlank()) {
                        Text("id: ${node.viewId}", style = MaterialTheme.typography.labelSmall)
                    }
                    if (node.contentDescription.isNotBlank()) {
                        Text("desc: ${node.contentDescription}", style = MaterialTheme.typography.labelSmall)
                    }
                    if (node.hintText.isNotBlank()) {
                        Text("hint: ${node.hintText}", style = MaterialTheme.typography.labelSmall)
                    }
                    Text(
                        "bounds: ${node.bounds.toShortString()}  center=(${node.bounds.centerX},${node.bounds.centerY})  depth=${node.depth}",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                OutlinedButton(
                    onClick = onTapNode,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    border = BorderStroke(1.dp, SentinelColors.Primary.copy(alpha = 0.5f))
                ) {
                    Icon(Icons.Default.TouchApp, contentDescription = null, modifier = Modifier.size(16.dp), tint = SentinelColors.Primary)
                    Spacer(Modifier.width(6.dp))
                    Text("Test Tap Node [${node.index}]", color = SentinelColors.Primary)
                }
            }
        }
    }
}
