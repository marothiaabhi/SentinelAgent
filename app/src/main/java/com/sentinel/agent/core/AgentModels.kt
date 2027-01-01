package com.sentinel.agent.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Pure Kotlin bounding rectangle so perception/planning logic stays JVM-testable
 * without depending on android.graphics.Rect.
 */
@Serializable
data class RectBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerX: Int get() = left + width / 2
    val centerY: Int get() = top + height / 2
    val area: Int get() = width * height
    val isValid: Boolean get() = width > 0 && height > 0

    fun toShortString(): String = "[$left,$top-$right,$bottom]"
}

/**
 * Sanitized semantic representation of a single AccessibilityNodeInfo.
 */
@Serializable
data class UiNodeSnapshot(
    val index: Int,
    val packageName: String,
    val viewId: String = "",
    val className: String = "",
    val text: String = "",
    val contentDescription: String = "",
    val hintText: String = "",
    val bounds: RectBounds = RectBounds(0, 0, 0, 0),
    val depth: Int = 0,
    val isClickable: Boolean = false,
    val isLongClickable: Boolean = false,
    val isEditable: Boolean = false,
    val isScrollable: Boolean = false,
    val isCheckable: Boolean = false,
    val isChecked: Boolean = false,
    val isFocused: Boolean = false,
    val isEnabled: Boolean = true,
    val isPassword: Boolean = false,
    val isRedacted: Boolean = false
) {
    val shortClass: String
        get() = className.substringAfterLast('.').ifEmpty { "View" }

    val shortViewId: String
        get() = viewId.substringAfter(":id/").ifEmpty { viewId }

    val displayLabel: String
        get() = when {
            isRedacted -> "[REDACTED]"
            text.isNotBlank() -> text
            contentDescription.isNotBlank() -> contentDescription
            hintText.isNotBlank() -> "hint:$hintText"
            shortViewId.isNotBlank() -> "#$shortViewId"
            else -> shortClass
        }

    val isInteractive: Boolean
        get() = isClickable || isLongClickable || isEditable || isScrollable || isCheckable

    fun capabilitiesSummary(): String = buildList {
        if (isClickable) add("CLICK")
        if (isLongClickable) add("LONG")
        if (isEditable) add("EDIT")
        if (isScrollable) add("SCROLL")
        if (isCheckable) add(if (isChecked) "CHECKED" else "CHECK")
        if (isFocused) add("FOCUS")
        if (isPassword || isRedacted) add("SENSITIVE")
    }.joinToString(",")
}

/**
 * Immutable snapshot of the active screen produced by SentinelAccessibilityService.
 */
@Serializable
data class ScreenSnapshot(
    val packageName: String = "",
    val activityName: String = "",
    val windowTitle: String = "",
    val timestampMs: Long = 0L,
    val screenWidth: Int = 1080,
    val screenHeight: Int = 2400,
    val nodes: List<UiNodeSnapshot> = emptyList(),
    val isBlockedPackage: Boolean = false,
    val structureHash: String = "",
    val lastEventType: String = ""
) {
    val interactiveCount: Int get() = nodes.count { it.isInteractive }
    val editableCount: Int get() = nodes.count { it.isEditable }

    /**
     * Compact, privacy-safe text representation formatted for LLM context windows.
     */
    fun toPromptSummary(maxNodes: Int = 90): String {
        if (isBlockedPackage) {
            return "APP: $packageName (PRIVACY BLOCKED - UI tree withheld for security)"
        }
        val sb = StringBuilder()
        sb.appendLine("APP: $packageName${if (windowTitle.isNotBlank()) " | TITLE: $windowTitle" else ""}")
        sb.appendLine("SCREEN: ${screenWidth}x${screenHeight} | NODES: ${nodes.size} (interactive=$interactiveCount)")
        val prioritized = nodes
            .filter {
                it.isInteractive || it.text.isNotBlank() || it.contentDescription.isNotBlank() || it.isRedacted
            }
            .take(maxNodes)
        if (prioritized.isEmpty()) {
            sb.appendLine("(no meaningful semantic nodes detected)")
        } else {
            prioritized.forEach { node ->
                val flags = node.capabilitiesSummary()
                val label = when {
                    node.isRedacted -> "[REDACTED]"
                    node.text.isNotBlank() -> "\"${node.text.take(80).replace("\n", " ")}\""
                    node.contentDescription.isNotBlank() -> "desc=\"${node.contentDescription.take(60)}\""
                    node.hintText.isNotBlank() -> "hint=\"${node.hintText.take(40)}\""
                    else -> ""
                }
                val idPart = if (node.shortViewId.isNotBlank()) " id=${node.shortViewId}" else ""
                val flagsPart = if (flags.isNotBlank()) " [$flags]" else ""
                sb.appendLine("[${node.index}] ${node.shortClass} $label$idPart$flagsPart ${node.bounds.toShortString()}")
            }
        }
        return sb.toString().trim()
    }
}

@Serializable
enum class RiskLevel {
    LOW,
    MEDIUM,
    HIGH,
    CRITICAL
}

@Serializable
enum class SwipeDirection {
    UP,
    DOWN,
    LEFT,
    RIGHT
}

@Serializable
enum class GlobalNavAction {
    HOME,
    BACK,
    RECENTS,
    NOTIFICATIONS,
    QUICK_SETTINGS,
    POWER_DIALOG,
    LOCK_SCREEN,
    TAKE_SCREENSHOT
}

@Serializable
enum class SystemSettingType {
    BRIGHTNESS,
    BRIGHTNESS_MODE,
    VOLUME_MEDIA,
    VOLUME_RING,
    VOLUME_ALARM,
    VOLUME_NOTIFICATION,
    RINGER_MODE,
    DND,
    FLASHLIGHT,
    AUTO_ROTATE,
    WIFI_PANEL,
    INTERNET_PANEL,
    BLUETOOTH_SETTINGS,
    AIRPLANE_SETTINGS,
    DISPLAY_SETTINGS,
    SOUND_SETTINGS,
    BATTERY_SETTINGS,
    BATTERY_SAVER_SETTINGS,
    LOCATION_SETTINGS,
    ACCESSIBILITY_SETTINGS,
    APP_SETTINGS,
    SYSTEM_SETTINGS,
    DATE_SETTINGS
}

@Serializable
sealed class AgentAction {
    @Serializable
    @SerialName("open_app")
    data class OpenApp(
        val appQuery: String,
        val packageName: String? = null
    ) : AgentAction()

    @Serializable
    @SerialName("tap_node")
    data class TapNode(
        val targetText: String? = null,
        val contentDesc: String? = null,
        val viewId: String? = null,
        val nodeIndex: Int? = null,
        val x: Float? = null,
        val y: Float? = null
    ) : AgentAction()

    @Serializable
    @SerialName("double_tap")
    data class DoubleTap(
        val targetText: String? = null,
        val x: Float? = null,
        val y: Float? = null
    ) : AgentAction()

    @Serializable
    @SerialName("long_press")
    data class LongPress(
        val targetText: String? = null,
        val x: Float? = null,
        val y: Float? = null,
        val durationMs: Long = 700L
    ) : AgentAction()

    @Serializable
    @SerialName("input_text")
    data class InputText(
        val text: String,
        val targetHint: String? = null,
        val nodeIndex: Int? = null,
        val clearFirst: Boolean = true,
        val submit: Boolean = false
    ) : AgentAction()

    @Serializable
    @SerialName("swipe")
    data class Swipe(
        val direction: SwipeDirection,
        val distanceRatio: Float = 0.55f,
        val durationMs: Long = 350L
    ) : AgentAction()

    @Serializable
    @SerialName("drag")
    data class Drag(
        val startX: Float,
        val startY: Float,
        val endX: Float,
        val endY: Float,
        val durationMs: Long = 500L
    ) : AgentAction()

    @Serializable
    @SerialName("scroll_to_find")
    data class ScrollToFind(
        val targetText: String,
        val direction: SwipeDirection = SwipeDirection.DOWN,
        val maxScrolls: Int = 5,
        val tapWhenFound: Boolean = false
    ) : AgentAction()

    @Serializable
    @SerialName("global_nav")
    data class GlobalNav(
        val nav: GlobalNavAction
    ) : AgentAction()

    @Serializable
    @SerialName("set_setting")
    data class SetSetting(
        val setting: SystemSettingType,
        val value: String = ""
    ) : AgentAction()

    @Serializable
    @SerialName("wait")
    data class Wait(
        val durationMs: Long = 1000L
    ) : AgentAction()

    @Serializable
    @SerialName("wait_for_screen")
    data class WaitForScreen(
        val expectedText: String? = null,
        val expectedPackage: String? = null,
        val timeoutMs: Long = 6000L
    ) : AgentAction()

    @Serializable
    @SerialName("copy_clipboard")
    data class CopyClipboard(
        val text: String
    ) : AgentAction()

    @Serializable
    @SerialName("confirm_user")
    data class ConfirmWithUser(
        val prompt: String
    ) : AgentAction()

    @Serializable
    @SerialName("complete")
    data class Complete(
        val summary: String
    ) : AgentAction()

    @Serializable
    @SerialName("fail")
    data class Fail(
        val reason: String
    ) : AgentAction()

    fun shortDescription(): String = when (this) {
        is OpenApp -> "Open app \"${packageName ?: appQuery}\""
        is TapNode -> {
            val target = listOfNotNull(
                nodeIndex?.let { "[$it]" },
                targetText?.takeIf { it.isNotBlank() }?.let { "\"$it\"" },
                contentDesc?.takeIf { it.isNotBlank() }?.let { "desc:$it" },
                viewId?.takeIf { it.isNotBlank() }?.let { "#$it" },
                if (x != null && y != null) "(${x.toInt()},${y.toInt()})" else null
            ).firstOrNull() ?: "target"
            "Tap $target"
        }
        is DoubleTap -> "Double-tap ${targetText ?: "(${x?.toInt()},${y?.toInt()})"}"
        is LongPress -> "Long-press ${targetText ?: "(${x?.toInt()},${y?.toInt()})"}"
        is InputText -> "Type \"${text.take(36)}\"${targetHint?.let { " into \"$it\"" } ?: ""}${if (submit) " + Enter" else ""}"
        is Swipe -> "Swipe ${direction.name.lowercase()}"
        is Drag -> "Drag (${startX.toInt()},${startY.toInt()}) → (${endX.toInt()},${endY.toInt()})"
        is ScrollToFind -> "Scroll ${direction.name.lowercase()} to find \"$targetText\""
        is GlobalNav -> "System ${nav.name.lowercase().replace('_', ' ')}"
        is SetSetting -> "Setting ${setting.name.lowercase().replace('_', ' ')}${if (value.isNotBlank()) " = $value" else ""}"
        is Wait -> "Wait ${durationMs}ms"
        is WaitForScreen -> "Wait for ${expectedText ?: expectedPackage ?: "screen change"}"
        is CopyClipboard -> "Copy \"${text.take(30)}\""
        is ConfirmWithUser -> "Confirm: $prompt"
        is Complete -> "Done: $summary"
        is Fail -> "Fail: $reason"
    }
}

@Serializable
enum class StepStatus {
    PENDING,
    RUNNING,
    WAITING_CONFIRMATION,
    SUCCEEDED,
    SKIPPED,
    FAILED
}

@Serializable
data class AgentStep(
    val id: String,
    val index: Int,
    val description: String,
    val action: AgentAction,
    val riskLevel: RiskLevel = RiskLevel.LOW,
    val rawClause: String = "",
    val status: StepStatus = StepStatus.PENDING,
    val resultMessage: String = "",
    val durationMs: Long = 0L
)

@Serializable
enum class PlannerMode {
    AUTO,
    GEMINI_REACT,
    GEMINI_PLAN,
    LOCAL_NLP
}

@Serializable
enum class AgentRunState {
    IDLE,
    PLANNING,
    EXECUTING,
    AWAITING_CONFIRMATION,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class AgentRuntimeState(
    val runState: AgentRunState = AgentRunState.IDLE,
    val currentGoal: String = "",
    val plannerUsed: String = "",
    val steps: List<AgentStep> = emptyList(),
    val activeStepIndex: Int = -1,
    val statusMessage: String = "Ready for commands",
    val pendingConfirmationStep: AgentStep? = null,
    val startedAtMs: Long = 0L,
    val finishedAtMs: Long = 0L,
    val errorDetail: String? = null
) {
    val isBusy: Boolean
        get() = runState in setOf(
            AgentRunState.PLANNING,
            AgentRunState.EXECUTING,
            AgentRunState.AWAITING_CONFIRMATION,
            AgentRunState.PAUSED
        )
}

@Serializable
enum class LogLevel {
    DEBUG,
    INFO,
    ACTION,
    WARN,
    ERROR
}

@Serializable
data class ExecutionLogEntry(
    val id: Long = 0L,
    val timestampMs: Long = System.currentTimeMillis(),
    val runId: String = "",
    val level: LogLevel = LogLevel.INFO,
    val tag: String = "Agent",
    val message: String,
    val packageName: String = ""
)

@Serializable
data class CommandHistoryRecord(
    val id: String,
    val goal: String,
    val plannerUsed: String,
    val status: String,
    val stepCount: Int,
    val succeededCount: Int,
    val durationMs: Long,
    val timestampMs: Long,
    val summary: String
)

@Serializable
data class SavedWorkflow(
    val id: String,
    val name: String,
    val description: String,
    val commandChain: String,
    val category: String = "General",
    val runCount: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class GestureVisualEvent(
    val id: Long,
    val x: Float,
    val y: Float,
    val endX: Float? = null,
    val endY: Float? = null,
    val label: String = ""
)

data class AgentSettings(
    val monitoringEnabled: Boolean = true,
    val plannerMode: PlannerMode = PlannerMode.AUTO,
    val geminiModel: String = DEFAULT_GEMINI_MODEL,
    val overlayEnabled: Boolean = true,
    val visualGestureFeedback: Boolean = true,
    val confirmSensitiveActions: Boolean = true,
    val privacyRedactionEnabled: Boolean = true,
    val eventDebounceMs: Long = 180L,
    val stepDelayMs: Long = 450L,
    val maxAutonomousSteps: Int = 12,
    val onboardingCompleted: Boolean = false,
    val offlineOnlyMode: Boolean = false,
    val autoSpeakVoice: Boolean = true,
    val blockedPackages: Set<String> = DEFAULT_BLOCKED_PACKAGES
) {
    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-helium"
        val SUPPORTED_MODELS = listOf(
            "gemini-helium",
            "gemini-3.5-flash-lite",
            "gemini-3.1-flash-lite"
        )
        val DEFAULT_BLOCKED_PACKAGES = setOf(
            "com.onepassword.android",
            "com.agilebits.onepassword",
            "com.x8bit.bitwarden",
            "com.lastpass.lpandroid",
            "keepass2android.keepass2android",
            "com.google.android.apps.authenticator2",
            "com.google.android.apps.walletnfcrel",
            "com.paypal.android.p2pmobile"
        )
    }
}

data class ActionExecutionResult(
    val success: Boolean,
    val message: String,
    val shouldReplan: Boolean = false
)

@Serializable
enum class ChatRole {
    USER,
    ASSISTANT
}

@Serializable
data class ChatThread(
    val id: String,
    val title: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val messageCount: Int = 0
)

@Serializable
data class ChatMessage(
    val id: String,
    val threadId: String,
    val role: ChatRole,
    val content: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val modelTag: String = "",
    val runId: String = "",
    val steps: List<AgentStep> = emptyList(),
    val attachedPackage: String = "",
    val isStreaming: Boolean = false,
    val isError: Boolean = false
)

