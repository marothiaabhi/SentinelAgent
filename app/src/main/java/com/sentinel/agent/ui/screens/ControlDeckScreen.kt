package com.sentinel.agent.ui.screens

import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.DoNotDisturb
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sentinel.agent.core.SystemSettingType
import com.sentinel.agent.ui.MainViewModel
import com.sentinel.agent.ui.components.SectionHeader
import com.sentinel.agent.ui.components.SentinelCard
import com.sentinel.agent.ui.theme.SentinelColors

/**
 * Interactive flagship Device Control Deck providing live hardware sliders,
 * quick toggles, system settings panels, and one-tap Accessibility actions.
 */
@Composable
fun ControlDeckScreen(
    viewModel: MainViewModel,
    onRunCommand: (String) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val am = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    var brightnessPct by remember {
        val raw = runCatching { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) }.getOrDefault(128)
        mutableFloatStateOf(((raw / 255f) * 100f).coerceIn(5f, 100f))
    }
    var mediaVolPct by remember {
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        mutableFloatStateOf((am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f) / max)
    }
    var ringVolPct by remember {
        val max = am.getStreamMaxVolume(AudioManager.STREAM_RING).coerceAtLeast(1)
        mutableFloatStateOf((am.getStreamVolume(AudioManager.STREAM_RING) * 100f) / max)
    }
    var alarmVolPct by remember {
        val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1)
        mutableFloatStateOf((am.getStreamVolume(AudioManager.STREAM_ALARM) * 100f) / max)
    }
    var torchOn by remember { mutableStateOf(false) }
    var dndOn by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text("Control Deck", style = MaterialTheme.typography.headlineSmall)
                Text("Direct system sliders, toggles & quick panels", style = MaterialTheme.typography.bodySmall)
            }
        }

        statusBanner?.let { msg ->
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SentinelColors.PrimaryMuted,
                    border = BorderStroke(1.dp, SentinelColors.Primary.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(msg, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall, color = SentinelColors.TextPrimary)
                }
            }
        }

        // Quick hardware toggles 2x2 grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    ToggleTile(
                        title = "Flashlight",
                        subtitle = if (torchOn) "ON" else "OFF",
                        icon = Icons.Default.FlashlightOn,
                        active = torchOn,
                        modifier = Modifier.weight(1f)
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        val next = !torchOn
                        val res = viewModel.systemController.applySetting(SystemSettingType.FLASHLIGHT, if (next) "on" else "off")
                        if (res.success) torchOn = next
                        statusBanner = res.message
                    }
                    ToggleTile(
                        title = "Do Not Disturb",
                        subtitle = if (dndOn) "ACTIVE" else "OFF",
                        icon = Icons.Default.DoNotDisturb,
                        active = dndOn,
                        modifier = Modifier.weight(1f)
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        val next = !dndOn
                        val res = viewModel.systemController.applySetting(SystemSettingType.DND, if (next) "on" else "off")
                        if (res.success) dndOn = next
                        statusBanner = res.message
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    ToggleTile(
                        title = "Auto-Rotate",
                        subtitle = "Toggle",
                        icon = Icons.Default.ScreenRotation,
                        active = false,
                        modifier = Modifier.weight(1f)
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        statusBanner = viewModel.systemController.applySetting(SystemSettingType.AUTO_ROTATE, "toggle").message
                    }
                    ToggleTile(
                        title = "Silent Ringer",
                        subtitle = "Tap to mute",
                        icon = Icons.Default.Notifications,
                        active = false,
                        modifier = Modifier.weight(1f)
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        statusBanner = viewModel.systemController.applySetting(SystemSettingType.RINGER_MODE, "silent").message
                    }
                }
            }
        }

        // Real-time sliders
        item {
            SentinelCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader("Display & Audio")
                    DeckSlider("Brightness", Icons.Default.BrightnessHigh, brightnessPct, onChange = { brightnessPct = it }) {
                        statusBanner = viewModel.systemController.applySetting(SystemSettingType.BRIGHTNESS, brightnessPct.toInt().toString()).message
                    }
                    DeckSlider("Media Volume", Icons.AutoMirrored.Filled.VolumeUp, mediaVolPct, onChange = { mediaVolPct = it }) {
                        statusBanner = viewModel.systemController.applySetting(SystemSettingType.VOLUME_MEDIA, mediaVolPct.toInt().toString()).message
                    }
                    DeckSlider("Ring Volume", Icons.Default.Notifications, ringVolPct, onChange = { ringVolPct = it }) {
                        statusBanner = viewModel.systemController.applySetting(SystemSettingType.VOLUME_RING, ringVolPct.toInt().toString()).message
                    }
                    DeckSlider("Alarm Volume", Icons.Default.Settings, alarmVolPct, onChange = { alarmVolPct = it }) {
                        statusBanner = viewModel.systemController.applySetting(SystemSettingType.VOLUME_ALARM, alarmVolPct.toInt().toString()).message
                    }
                }
            }
        }

        // System Settings Panels
        item {
            SectionHeader("System Panels", subtitle = "Opens native Android panels safely")
            Spacer(Modifier.height(6.dp))
            val panels = listOf(
                Triple("Wi-Fi", Icons.Default.Wifi, SystemSettingType.WIFI_PANEL),
                Triple("Bluetooth", Icons.Default.Bluetooth, SystemSettingType.BLUETOOTH_SETTINGS),
                Triple("Battery Saver", Icons.Default.BatteryChargingFull, SystemSettingType.BATTERY_SAVER_SETTINGS),
                Triple("Airplane", Icons.Default.Flight, SystemSettingType.AIRPLANE_SETTINGS),
                Triple("Display", Icons.Default.BrightnessHigh, SystemSettingType.DISPLAY_SETTINGS),
                Triple("Location", Icons.Default.LocationOn, SystemSettingType.LOCATION_SETTINGS)
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                panels.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { (label, icon, setting) ->
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        statusBanner = viewModel.systemController.applySetting(setting, "").message
                                    },
                                shape = RoundedCornerShape(14.dp),
                                color = SentinelColors.Surface,
                                border = BorderStroke(1.dp, SentinelColors.BorderSubtle)
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 14.dp, horizontal = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(icon, contentDescription = label, tint = SentinelColors.Accent, modifier = Modifier.size(22.dp))
                                    Text(label, fontSize = 11.5.sp, color = SentinelColors.TextPrimary)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Accessibility global shortcuts
        item {
            SectionHeader("Quick Agent Actions")
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                ActionShortcutTile("Screenshot", Icons.Default.Screenshot, Modifier.weight(1f)) {
                    onRunCommand("take a screenshot")
                }
                ActionShortcutTile("Lock Screen", Icons.Default.Lock, Modifier.weight(1f)) {
                    onRunCommand("lock screen")
                }
                ActionShortcutTile("Read Screen", Icons.Default.Notifications, Modifier.weight(1f)) {
                    onRunCommand("What's on my screen?")
                }
            }
        }
    }
}

@Composable
private fun ToggleTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = if (active) SentinelColors.PrimaryMuted else SentinelColors.Surface,
        border = BorderStroke(1.dp, if (active) SentinelColors.Primary else SentinelColors.BorderSubtle)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = title, tint = if (active) SentinelColors.Primary else SentinelColors.TextSecondary, modifier = Modifier.size(24.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, color = SentinelColors.TextPrimary)
                Text(subtitle, fontSize = 11.sp, color = if (active) SentinelColors.Primary else SentinelColors.TextMuted)
            }
        }
    }
}

@Composable
private fun DeckSlider(
    label: String,
    icon: ImageVector,
    value: Float,
    onChange: (Float) -> Unit,
    onFinish: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(icon, contentDescription = null, tint = SentinelColors.Primary, modifier = Modifier.size(16.dp))
                Text(label, style = MaterialTheme.typography.bodySmall, color = SentinelColors.TextPrimary)
            }
            Text("${value.toInt()}%", style = MaterialTheme.typography.labelSmall, color = SentinelColors.Primary)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = onFinish,
            valueRange = 0f..100f,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = SentinelColors.Primary,
                inactiveTrackColor = SentinelColors.SurfaceHigh
            )
        )
    }
}

@Composable
private fun ActionShortcutTile(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = SentinelColors.SurfaceElevated,
        border = BorderStroke(1.dp, SentinelColors.BorderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = label, tint = SentinelColors.Primary, modifier = Modifier.size(20.dp))
            Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = SentinelColors.TextPrimary)
        }
    }
}
