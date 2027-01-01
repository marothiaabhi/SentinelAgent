package com.sentinel.agent.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sentinel.agent.R
import com.sentinel.agent.ui.components.PulsingStatusDot
import com.sentinel.agent.ui.screens.ChatAgentScreen
import com.sentinel.agent.ui.screens.ControlDeckScreen
import com.sentinel.agent.ui.screens.DiscoverScreen
import com.sentinel.agent.ui.screens.MonitorScreen
import com.sentinel.agent.ui.screens.OnboardingScreen
import com.sentinel.agent.ui.screens.SecurityCenterScreen
import com.sentinel.agent.ui.screens.SettingsScreen
import com.sentinel.agent.ui.screens.VoiceModeScreen
import com.sentinel.agent.ui.screens.WorkflowsHistoryScreen
import com.sentinel.agent.ui.theme.SentinelColors
import com.sentinel.agent.ui.theme.SentinelTheme
import kotlinx.coroutines.launch

private enum class AppDestination(val title: String) {
    CHAT("Androbi"),
    VOICE("Voice Mode"),
    DISCOVER("Discover"),
    CONTROLS("Control Deck"),
    SECURITY("Security Center"),
    MONITOR("Screen Monitor"),
    WORKFLOWS("Macros & Audit"),
    SETTINGS("Settings")
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val pendingRoute = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingRoute.value = intent?.getStringExtra(EXTRA_OPEN_DEST)
        enableEdgeToEdge()
        setContent {
            SentinelTheme {
                AndrobiRoot(
                    viewModel = viewModel,
                    initialDeepLink = pendingRoute.value,
                    onConsumeDeepLink = { pendingRoute.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pendingRoute.value = intent.getStringExtra(EXTRA_OPEN_DEST)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissions()
    }

    companion object {
        const val EXTRA_OPEN_DEST = "extra_open_dest"
        const val DEST_CHAT = "chat"
        const val DEST_VOICE = "voice"
        const val DEST_CONTROLS = "controls"
        const val DEST_DISCOVER = "discover"
    }
}

@Composable
private fun AndrobiRoot(
    viewModel: MainViewModel,
    initialDeepLink: String?,
    onConsumeDeepLink: () -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var showDisclosureAgain by rememberSaveable { mutableStateOf(false) }

    if (!settings.onboardingCompleted || showDisclosureAgain) {
        OnboardingScreen(
            onAcceptAndEnableAccessibility = {
                viewModel.setOnboardingCompleted(true)
                showDisclosureAgain = false
                viewModel.systemController.openAccessibilitySettings()
            },
            onContinueChatOnly = {
                viewModel.setOnboardingCompleted(true)
                showDisclosureAgain = false
            }
        )
    } else {
        AndrobiAppShell(
            viewModel = viewModel,
            initialDeepLink = initialDeepLink,
            onConsumeDeepLink = onConsumeDeepLink,
            onReviewDisclosure = { showDisclosureAgain = true }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AndrobiAppShell(
    viewModel: MainViewModel,
    initialDeepLink: String?,
    onConsumeDeepLink: () -> Unit,
    onReviewDisclosure: () -> Unit
) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var destination by rememberSaveable { mutableStateOf(AppDestination.CHAT) }

    LaunchedEffect(initialDeepLink) {
        when (initialDeepLink) {
            MainActivity.DEST_VOICE -> destination = AppDestination.VOICE
            MainActivity.DEST_CONTROLS -> destination = AppDestination.CONTROLS
            MainActivity.DEST_DISCOVER -> destination = AppDestination.DISCOVER
            MainActivity.DEST_CHAT -> destination = AppDestination.CHAT
        }
        if (initialDeepLink != null) onConsumeDeepLink()
    }

    val threads by viewModel.chatThreads.collectAsStateWithLifecycle()
    val activeThreadId by viewModel.activeThreadId.collectAsStateWithLifecycle()
    val apiKeyPresent by viewModel.apiKeyPresent.collectAsStateWithLifecycle()
    val serviceConnected by viewModel.serviceConnected.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    if (destination == AppDestination.VOICE) {
        VoiceModeScreen(
            viewModel = viewModel,
            onClose = { destination = AppDestination.CHAT }
        )
        return
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = SentinelColors.Surface,
                drawerContentColor = SentinelColors.TextPrimary,
                modifier = Modifier
                    .width(300.dp)
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Brand header inside drawer
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Image(
                            painter = painterResource(R.drawable.androbi_emblem),
                            contentDescription = "Androbi",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(34.dp).clip(CircleShape)
                        )
                        Column {
                            Text("Androbi", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            Text("v3.0.0 · Flagship AI Agent", style = MaterialTheme.typography.labelSmall, color = SentinelColors.Primary)
                        }
                    }

                    Spacer(Modifier.height(4.dp))

                    // New Chat CTA
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.startNewChat()
                                destination = AppDestination.CHAT
                                scope.launch { drawerState.close() }
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = SentinelColors.SurfaceElevated,
                        border = BorderStroke(1.dp, SentinelColors.Border)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.EditNote, contentDescription = null, tint = SentinelColors.Primary)
                            Text("New Chat", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text("RECENT CHATS", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp))

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        if (threads.isEmpty()) {
                            item {
                                Text(
                                    text = "Your conversations appear here",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SentinelColors.TextMuted,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                )
                            }
                        } else {
                            items(threads, key = { it.id }) { thread ->
                                val selected = destination == AppDestination.CHAT && activeThreadId == thread.id
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            viewModel.selectChatThread(thread.id)
                                            destination = AppDestination.CHAT
                                            scope.launch { drawerState.close() }
                                        },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) SentinelColors.SurfaceHigh else SentinelColors.Surface
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Outlined.ChatBubbleOutline,
                                            contentDescription = null,
                                            tint = if (selected) SentinelColors.Primary else SentinelColors.TextMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            text = thread.title,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (selected) SentinelColors.TextPrimary else SentinelColors.TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            Icons.Default.DeleteOutline,
                                            contentDescription = "Delete chat",
                                            tint = SentinelColors.TextMuted,
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clickable { viewModel.deleteChatThread(thread.id) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = SentinelColors.BorderSubtle)
                    Text("WORKSPACE", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                    DrawerNavItem("Voice Mode", Icons.Default.GraphicEq, false) {
                        destination = AppDestination.VOICE
                        scope.launch { drawerState.close() }
                    }
                    DrawerNavItem("Discover Studio", Icons.Default.Explore, destination == AppDestination.DISCOVER) {
                        destination = AppDestination.DISCOVER
                        scope.launch { drawerState.close() }
                    }
                    DrawerNavItem("Control Deck", Icons.Default.Tune, destination == AppDestination.CONTROLS) {
                        destination = AppDestination.CONTROLS
                        scope.launch { drawerState.close() }
                    }
                    DrawerNavItem("Security Center", Icons.Default.Shield, destination == AppDestination.SECURITY) {
                        destination = AppDestination.SECURITY
                        scope.launch { drawerState.close() }
                    }
                    DrawerNavItem("Screen Monitor", Icons.Default.Radar, destination == AppDestination.MONITOR) {
                        destination = AppDestination.MONITOR
                        scope.launch { drawerState.close() }
                    }
                    DrawerNavItem("Macros & Audit", Icons.Default.History, destination == AppDestination.WORKFLOWS) {
                        destination = AppDestination.WORKFLOWS
                        scope.launch { drawerState.close() }
                    }
                    DrawerNavItem("Settings & API Key", Icons.Default.Settings, destination == AppDestination.SETTINGS) {
                        destination = AppDestination.SETTINGS
                        scope.launch { drawerState.close() }
                    }
                }
            }
        }
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = SentinelColors.Background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = SentinelColors.Background,
                        titleContentColor = SentinelColors.TextPrimary
                    ),
                    navigationIcon = {
                        if (destination == AppDestination.CHAT) {
                            IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                Icon(Icons.Default.Menu, contentDescription = "Open menu", tint = SentinelColors.TextPrimary)
                            }
                        } else {
                            IconButton(onClick = { destination = AppDestination.CHAT }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to chat", tint = SentinelColors.TextPrimary)
                            }
                        }
                    },
                    title = {
                        if (destination == AppDestination.CHAT) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Androbi", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = SentinelColors.SurfaceElevated,
                                    border = BorderStroke(1.dp, SentinelColors.BorderSubtle)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        PulsingStatusDot(
                                            color = if (serviceConnected) SentinelColors.Primary else SentinelColors.Warning,
                                            active = serviceConnected,
                                            modifier = Modifier.size(10.dp)
                                        )
                                        Text(
                                            text = when {
                                                settings.offlineOnlyMode -> "offline"
                                                apiKeyPresent -> settings.geminiModel.removePrefix("gemini-")
                                                else -> "local"
                                            },
                                            fontSize = 11.sp,
                                            color = SentinelColors.TextSecondary
                                        )
                                    }
                                }
                            }
                        } else {
                            Text(destination.title, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                        }
                    },
                    actions = {
                        if (destination == AppDestination.CHAT) {
                            IconButton(onClick = { destination = AppDestination.VOICE }) {
                                Icon(Icons.Default.GraphicEq, contentDescription = "Voice Mode", tint = SentinelColors.Primary)
                            }
                            IconButton(onClick = { viewModel.startNewChat() }) {
                                Icon(Icons.Default.EditNote, contentDescription = "New chat", tint = SentinelColors.TextPrimary)
                            }
                        }
                    }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (destination) {
                    AppDestination.CHAT -> ChatAgentScreen(
                        viewModel = viewModel,
                        onOpenSettings = { destination = AppDestination.SETTINGS }
                    )
                    AppDestination.DISCOVER -> DiscoverScreen(
                        onSelectPrompt = { prompt ->
                            destination = AppDestination.CHAT
                            viewModel.sendChatMessage(prompt)
                        }
                    )
                    AppDestination.CONTROLS -> ControlDeckScreen(
                        viewModel = viewModel,
                        onRunCommand = { cmd ->
                            destination = AppDestination.CHAT
                            viewModel.sendChatMessage(cmd)
                        }
                    )
                    AppDestination.SECURITY -> SecurityCenterScreen(
                        viewModel = viewModel,
                        onReviewDisclosure = onReviewDisclosure
                    )
                    AppDestination.MONITOR -> MonitorScreen(viewModel = viewModel)
                    AppDestination.WORKFLOWS -> WorkflowsHistoryScreen(
                        viewModel = viewModel,
                        onRunWorkflow = { command, id ->
                            destination = AppDestination.CHAT
                            viewModel.sendChatMessage(command, id)
                        }
                    )
                    AppDestination.SETTINGS -> SettingsScreen(viewModel = viewModel)
                    AppDestination.VOICE -> Unit
                }
            }
        }
    }
}

@Composable
private fun DrawerNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) SentinelColors.PrimaryMuted else SentinelColors.Surface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) SentinelColors.Primary else SentinelColors.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                fontSize = 13.5.sp,
                color = if (selected) SentinelColors.Primary else SentinelColors.TextPrimary
            )
        }
    }
}
