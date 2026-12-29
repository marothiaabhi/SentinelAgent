package com.sentinel.agent.control

import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import com.sentinel.agent.core.ActionExecutionResult
import com.sentinel.agent.core.SystemSettingType
import com.sentinel.agent.nlp.AppCatalog
import com.sentinel.agent.service.SentinelAccessibilityService

/**
 * Handles system-level controls, settings panels, app launching, clipboard access,
 * and runtime permission health inspection.
 */
class SystemSettingsController(private val context: Context) {

    data class PermissionStatus(
        val accessibilityEnabled: Boolean,
        val notificationsEnabled: Boolean,
        val canWriteSettings: Boolean,
        val dndPolicyAccess: Boolean,
        val ignoringBatteryOptimizations: Boolean
    )

    @Volatile
    private var cachedTorchState: Boolean = false

    fun getPermissionStatus(): PermissionStatus {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return PermissionStatus(
            accessibilityEnabled = isAccessibilityServiceEnabled(),
            notificationsEnabled = nm.areNotificationsEnabled(),
            canWriteSettings = Settings.System.canWrite(context),
            dndPolicyAccess = nm.isNotificationPolicyAccessGranted,
            ignoringBatteryOptimizations = pm.isIgnoringBatteryOptimizations(context.packageName)
        )
    }

    fun isAccessibilityServiceEnabled(): Boolean {
        if (SentinelAccessibilityService.isConnected) return true
        val expected = ComponentName(context, SentinelAccessibilityService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabled)
        while (splitter.hasNext()) {
            if (splitter.next().equals(expected, ignoreCase = true)) return true
        }
        return false
    }

    fun listInstalledLauncherApps(): List<AppCatalog.InstalledApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return runCatching {
            pm.queryIntentActivities(intent, 0)
                .map { info ->
                    AppCatalog.InstalledApp(
                        label = info.loadLabel(pm).toString(),
                        packageName = info.activityInfo.packageName
                    )
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
        }.getOrDefault(emptyList())
    }

    fun launchApp(appQuery: String, explicitPackage: String? = null): ActionExecutionResult {
        val installed = listInstalledLauncherApps()
        val resolvedPackage = explicitPackage?.takeIf { it.isNotBlank() }
            ?: AppCatalog.resolvePackage(appQuery, installed)
            ?: return ActionExecutionResult(
                success = false,
                message = "Could not find an installed app matching \"$appQuery\"",
                shouldReplan = true
            )

        val intent = context.packageManager.getLaunchIntentForPackage(resolvedPackage)
            ?: return ActionExecutionResult(
                success = false,
                message = "App \"$resolvedPackage\" is not launchable or not installed",
                shouldReplan = true
            )

        return runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            context.startActivity(intent)
            ActionExecutionResult(true, "Launched $resolvedPackage")
        }.getOrElse { err ->
            ActionExecutionResult(false, "Failed to launch $resolvedPackage: ${err.message}")
        }
    }

    fun applySetting(type: SystemSettingType, rawValue: String): ActionExecutionResult {
        val value = rawValue.trim().lowercase()
        return when (type) {
            SystemSettingType.BRIGHTNESS -> setBrightness(value)
            SystemSettingType.BRIGHTNESS_MODE -> setBrightnessMode(value)
            SystemSettingType.VOLUME_MEDIA -> setStreamVolume(AudioManager.STREAM_MUSIC, "Media", value)
            SystemSettingType.VOLUME_RING -> setStreamVolume(AudioManager.STREAM_RING, "Ring", value)
            SystemSettingType.VOLUME_ALARM -> setStreamVolume(AudioManager.STREAM_ALARM, "Alarm", value)
            SystemSettingType.VOLUME_NOTIFICATION -> setStreamVolume(AudioManager.STREAM_NOTIFICATION, "Notification", value)
            SystemSettingType.RINGER_MODE -> setRingerMode(value)
            SystemSettingType.DND -> setDnd(value)
            SystemSettingType.FLASHLIGHT -> setFlashlight(value)
            SystemSettingType.AUTO_ROTATE -> setAutoRotate(value)
            SystemSettingType.WIFI_PANEL -> openPanelOrSettings(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS,
                Settings.ACTION_WIFI_SETTINGS,
                "Opened Wi-Fi panel"
            )
            SystemSettingType.INTERNET_PANEL -> openPanelOrSettings(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_WIRELESS_SETTINGS,
                Settings.ACTION_WIRELESS_SETTINGS,
                "Opened Internet panel"
            )
            SystemSettingType.BLUETOOTH_SETTINGS -> openSettingsIntent(Settings.ACTION_BLUETOOTH_SETTINGS, "Opened Bluetooth settings")
            SystemSettingType.AIRPLANE_SETTINGS -> openSettingsIntent(Settings.ACTION_AIRPLANE_MODE_SETTINGS, "Opened Airplane mode settings")
            SystemSettingType.DISPLAY_SETTINGS -> openSettingsIntent(Settings.ACTION_DISPLAY_SETTINGS, "Opened Display settings")
            SystemSettingType.SOUND_SETTINGS -> openSettingsIntent(Settings.ACTION_SOUND_SETTINGS, "Opened Sound settings")
            SystemSettingType.BATTERY_SETTINGS -> openSettingsIntent(Intent.ACTION_POWER_USAGE_SUMMARY, "Opened Battery settings")
            SystemSettingType.BATTERY_SAVER_SETTINGS -> openSettingsIntent(Settings.ACTION_BATTERY_SAVER_SETTINGS, "Opened Battery Saver settings")
            SystemSettingType.LOCATION_SETTINGS -> openSettingsIntent(Settings.ACTION_LOCATION_SOURCE_SETTINGS, "Opened Location settings")
            SystemSettingType.ACCESSIBILITY_SETTINGS -> openSettingsIntent(Settings.ACTION_ACCESSIBILITY_SETTINGS, "Opened Accessibility settings")
            SystemSettingType.APP_SETTINGS -> openSettingsIntent(Settings.ACTION_APPLICATION_SETTINGS, "Opened Apps settings")
            SystemSettingType.SYSTEM_SETTINGS -> openSettingsIntent(Settings.ACTION_SETTINGS, "Opened System settings")
            SystemSettingType.DATE_SETTINGS -> openSettingsIntent(Settings.ACTION_DATE_SETTINGS, "Opened Date & Time settings")
        }
    }

    private fun setBrightness(value: String): ActionExecutionResult {
        if (!Settings.System.canWrite(context)) {
            openWriteSettingsPermission()
            return ActionExecutionResult(false, "Grant 'Modify system settings' permission to adjust brightness")
        }
        return runCatching {
            val cr = context.contentResolver
            val current = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128)
            val currentPercent = (current * 100) / 255
            val targetPercent = when {
                value.startsWith("+") -> (currentPercent + (value.drop(1).toIntOrNull() ?: 20)).coerceIn(1, 100)
                value.startsWith("-") -> (currentPercent - (value.drop(1).toIntOrNull() ?: 20)).coerceIn(1, 100)
                else -> (value.toIntOrNull() ?: 50).coerceIn(1, 100)
            }
            val raw = ((targetPercent / 100f) * 255f).toInt().coerceIn(5, 255)
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, raw)
            ActionExecutionResult(true, "Set brightness to $targetPercent%")
        }.getOrElse { ActionExecutionResult(false, "Brightness change failed: ${it.message}") }
    }

    private fun setBrightnessMode(value: String): ActionExecutionResult {
        if (!Settings.System.canWrite(context)) {
            openWriteSettingsPermission()
            return ActionExecutionResult(false, "Grant 'Modify system settings' permission first")
        }
        val mode = if (value.contains("auto")) {
            Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        } else {
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        }
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, mode)
        return ActionExecutionResult(
            true,
            "Set brightness mode to ${if (mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) "auto" else "manual"}"
        )
    }

    private fun setAutoRotate(value: String): ActionExecutionResult {
        if (!Settings.System.canWrite(context)) {
            openWriteSettingsPermission()
            return ActionExecutionResult(false, "Grant 'Modify system settings' permission to control rotation")
        }
        val cr = context.contentResolver
        val current = Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
        val next = when (value) {
            "on", "true", "1" -> true
            "off", "false", "0" -> false
            else -> !current
        }
        Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, if (next) 1 else 0)
        return ActionExecutionResult(true, "Auto-rotate ${if (next) "enabled" else "disabled"}")
    }

    private fun setStreamVolume(stream: Int, label: String, value: String): ActionExecutionResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(stream).coerceAtLeast(1)
        val current = am.getStreamVolume(stream)
        val currentPercent = (current * 100) / max
        val targetPercent = when {
            value.startsWith("+") -> (currentPercent + (value.drop(1).toIntOrNull() ?: 15)).coerceIn(0, 100)
            value.startsWith("-") -> (currentPercent - (value.drop(1).toIntOrNull() ?: 15)).coerceIn(0, 100)
            else -> (value.toIntOrNull() ?: 50).coerceIn(0, 100)
        }
        val targetIndex = ((targetPercent / 100f) * max).toInt().coerceIn(0, max)
        return runCatching {
            am.setStreamVolume(stream, targetIndex, AudioManager.FLAG_SHOW_UI)
            ActionExecutionResult(true, "$label volume set to $targetPercent% ($targetIndex/$max)")
        }.getOrElse { err ->
            ActionExecutionResult(false, "Volume change blocked: ${err.message}")
        }
    }

    private fun setRingerMode(value: String): ActionExecutionResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val target = when {
            value.contains("vibrate") -> AudioManager.RINGER_MODE_VIBRATE
            value.contains("normal") -> AudioManager.RINGER_MODE_NORMAL
            else -> AudioManager.RINGER_MODE_SILENT
        }
        if (target == AudioManager.RINGER_MODE_SILENT && !nm.isNotificationPolicyAccessGranted) {
            openDndPolicySettings()
            return ActionExecutionResult(false, "Grant Do Not Disturb access to switch ringer to silent")
        }
        return runCatching {
            am.ringerMode = target
            ActionExecutionResult(true, "Ringer mode set to ${value.ifBlank { "silent" }}")
        }.getOrElse { ActionExecutionResult(false, "Failed to change ringer mode: ${it.message}") }
    }

    private fun setDnd(value: String): ActionExecutionResult {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) {
            openDndPolicySettings()
            return ActionExecutionResult(false, "Grant Do Not Disturb access permission first")
        }
        val enable = !(value == "off" || value == "false" || value == "disable")
        val filter = if (enable) {
            NotificationManager.INTERRUPTION_FILTER_PRIORITY
        } else {
            NotificationManager.INTERRUPTION_FILTER_ALL
        }
        nm.setInterruptionFilter(filter)
        return ActionExecutionResult(true, "Do Not Disturb ${if (enable) "enabled" else "disabled"}")
    }

    private fun setFlashlight(value: String): ActionExecutionResult {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val cameraId = runCatching {
            cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val isBack = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                hasFlash && isBack
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull() ?: return ActionExecutionResult(false, "No flashlight hardware detected on this device")

        val nextState = when (value) {
            "on", "enable", "true" -> true
            "off", "disable", "false" -> false
            else -> !cachedTorchState
        }
        return runCatching {
            cm.setTorchMode(cameraId, nextState)
            cachedTorchState = nextState
            ActionExecutionResult(true, "Flashlight turned ${if (nextState) "ON" else "OFF"}")
        }.getOrElse { ActionExecutionResult(false, "Flashlight control failed: ${it.message}") }
    }

    fun copyToClipboard(text: String): ActionExecutionResult {
        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cb.setPrimaryClip(ClipData.newPlainText("Sentinel Agent", text))
        return ActionExecutionResult(true, "Copied ${text.length} chars to clipboard")
    }

    fun readClipboard(): String {
        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return runCatching {
            cb.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        }.getOrDefault("")
    }

    private fun openPanelOrSettings(panelAction: String, fallbackAction: String, successMsg: String): ActionExecutionResult {
        val opened = runCatching {
            context.startActivity(Intent(panelAction).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
        return if (opened) {
            ActionExecutionResult(true, successMsg)
        } else {
            openSettingsIntent(fallbackAction, successMsg)
        }
    }

    fun openSettingsIntent(action: String, successMsg: String = "Opened settings"): ActionExecutionResult {
        return runCatching {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            ActionExecutionResult(true, successMsg)
        }.getOrElse {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                ActionExecutionResult(true, "Opened System Settings fallback")
            }.getOrElse { err ->
                ActionExecutionResult(false, "Cannot open settings: ${err.message}")
            }
        }
    }

    fun openAccessibilitySettings() {
        openSettingsIntent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
    }

    fun openWriteSettingsPermission() {
        runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }.onFailure {
            openSettingsIntent(Settings.ACTION_SETTINGS)
        }
    }

    fun openDndPolicySettings() {
        openSettingsIntent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
    }

    fun openBatteryOptimizationSettings() {
        runCatching {
            val intent = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }.onFailure {
            openSettingsIntent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        }
    }

    fun openAppNotificationSettings() {
        runCatching {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }.onFailure {
            openSettingsIntent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        }
    }

    fun openAppInfoSettings() {
        runCatching {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }.onFailure {
            openSettingsIntent(Settings.ACTION_APPLICATION_SETTINGS)
        }
    }
}
