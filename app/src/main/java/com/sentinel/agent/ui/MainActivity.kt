package com.sentinel.agent.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.sentinel.agent.ui.screens.CommandCenterScreen
import com.sentinel.agent.ui.screens.MonitorScreen
import com.sentinel.agent.ui.screens.SettingsScreen
import com.sentinel.agent.ui.screens.WorkflowsHistoryScreen
import com.sentinel.agent.ui.theme.SentinelColors
import com.sentinel.agent.ui.theme.SentinelTheme

private data class NavTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SentinelTheme {
                SentinelAppShell(viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissions()
    }
}

@Composable
private fun SentinelAppShell(viewModel: MainViewModel) {
    val tabs = listOf(
        NavTab("Agent", Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome),
        NavTab("Monitor", Icons.Rounded.Radar, Icons.Outlined.Radar),
        NavTab("Workflows", Icons.Rounded.History, Icons.Outlined.History),
        NavTab("Settings", Icons.Rounded.Settings, Icons.Outlined.Settings)
    )
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = SentinelColors.Background,
        bottomBar = {
            NavigationBar(
                containerColor = SentinelColors.Surface,
                contentColor = SentinelColors.TextPrimary
            ) {
                tabs.forEachIndexed { index, tab ->
                    val selected = selectedTab == index
                    NavigationBarItem(
                        selected = selected,
                        onClick = { selectedTab = index },
                        icon = {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label
                            )
                        },
                        label = { Text(tab.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = SentinelColors.Primary,
                            selectedTextColor = SentinelColors.Primary,
                            indicatorColor = SentinelColors.PrimaryMuted,
                            unselectedIconColor = SentinelColors.TextMuted,
                            unselectedTextColor = SentinelColors.TextMuted
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> CommandCenterScreen(
                    viewModel = viewModel,
                    onOpenSettingsTab = { selectedTab = 3 },
                    onOpenMonitorTab = { selectedTab = 1 }
                )
                1 -> MonitorScreen(viewModel = viewModel)
                2 -> WorkflowsHistoryScreen(
                    viewModel = viewModel,
                    onRunWorkflow = { command, id ->
                        viewModel.runCommand(command, id)
                        selectedTab = 0
                    }
                )
                3 -> SettingsScreen(viewModel = viewModel)
            }
        }
    }
}
