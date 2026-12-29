package com.sentinel.agent.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.sentinel.agent.SentinelApplication
import com.sentinel.agent.core.LogLevel
import com.sentinel.agent.core.ScreenSnapshot
import com.sentinel.agent.perception.ScreenStateStore
import com.sentinel.agent.perception.UiTreeParser
import com.sentinel.agent.ui.overlay.AgentOverlayController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch

/**
 * Core AccessibilityService providing continuous background screen monitoring,
 * semantic UI tree parsing, gesture dispatching, node actions, and global navigation.
 */
class SentinelAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val eventSignal = MutableSharedFlow<String>(extraBufferCapacity = 32)

    private var monitorJob: Job? = null
    private var settingsJob: Job? = null
    private var overlayController: AgentOverlayController? = null

    @Volatile
    private var currentActivityName: String = ""

    @Volatile
    private var lastKnownPackage: String = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        ScreenStateStore.setServiceConnected(true)

        // Ensure runtime service info includes view IDs and interactive windows.
        serviceInfo = (serviceInfo ?: AccessibilityServiceInfo()).apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                AccessibilityEvent.TYPE_VIEW_CLICKED or
                AccessibilityEvent.TYPE_VIEW_FOCUSED or
                AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED or
                AccessibilityEvent.TYPE_VIEW_SCROLLED or
                AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = flags or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
            notificationTimeout = 80L
        }

        val app = application as? SentinelApplication
        overlayController = AgentOverlayController(this)

        startMonitoringLoop(app)
        app?.logAsync(LogLevel.INFO, "Accessibility", "Sentinel Accessibility Service connected")

        // Capture initial screen immediately and retry briefly as windows settle.
        serviceScope.launch {
            captureAndPublishSnapshot("SERVICE_CONNECTED")
            delay(300L)
            if (ScreenStateStore.currentSnapshot.value.nodes.isEmpty()) {
                captureAndPublishSnapshot("SERVICE_CONNECTED_RETRY_1")
            }
            delay(700L)
            if (ScreenStateStore.currentSnapshot.value.nodes.isEmpty()) {
                captureAndPublishSnapshot("SERVICE_CONNECTED_RETRY_2")
            }
        }
    }

    @OptIn(FlowPreview::class)
    private fun startMonitoringLoop(app: SentinelApplication?) {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            eventSignal
                .debounce {
                    val settings = app?.currentSettings?.value
                    settings?.eventDebounceMs ?: 180L
                }
                .collectLatest { eventType ->
                    val settings = app?.currentSettings?.value
                    if (settings?.monitoringEnabled != false) {
                        captureAndPublishSnapshot(eventType)
                    }
                }
        }

        settingsJob?.cancel()
        if (app != null) {
            settingsJob = serviceScope.launch {
                app.currentSettings.collectLatest { settings ->
                    if (settings.overlayEnabled) {
                        overlayController?.attach(app.orchestrator.runtimeState, settings.visualGestureFeedback)
                    } else {
                        overlayController?.detach()
                    }
                }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isNotBlank()) {
            lastKnownPackage = pkg
        }

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val cls = event.className?.toString().orEmpty()
                if (cls.isNotBlank() && !cls.startsWith("android.widget.")) {
                    currentActivityName = cls
                }
                eventSignal.tryEmit("WINDOW_STATE")
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> eventSignal.tryEmit("CONTENT_CHANGED")
            AccessibilityEvent.TYPE_VIEW_CLICKED -> eventSignal.tryEmit("VIEW_CLICKED")
            AccessibilityEvent.TYPE_VIEW_FOCUSED -> eventSignal.tryEmit("VIEW_FOCUSED")
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> eventSignal.tryEmit("TEXT_CHANGED")
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> eventSignal.tryEmit("VIEW_SCROLLED")
            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED -> {
                val joined = event.text.joinToString(" ") { it?.toString().orEmpty() }.trim()
                if (joined.isNotBlank()) {
                    ScreenStateStore.updateNotificationText("[$pkg] $joined")
                }
            }
        }
    }

    override fun onInterrupt() {
        (application as? SentinelApplication)?.logAsync(
            LogLevel.WARN,
            "Accessibility",
            "Service interrupted by system"
        )
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        overlayController?.detach()
        overlayController = null
        monitorJob?.cancel()
        settingsJob?.cancel()
        serviceScope.cancel()
        ScreenStateStore.setServiceConnected(false)
        if (instance === this) {
            instance = null
        }
    }

    fun getScreenSize(): Pair<Int, Int> {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds: Rect = wm.currentWindowMetrics.bounds
            bounds.width().coerceAtLeast(1) to bounds.height().coerceAtLeast(1)
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels.coerceAtLeast(1) to dm.heightPixels.coerceAtLeast(1)
        }
    }

    fun findBestRootNode(): AccessibilityNodeInfo? {
        val active = try {
            rootInActiveWindow?.also { runCatching { it.refresh() } }
        } catch (_: Throwable) {
            null
        }
        if (active != null && active.childCount > 0) return active

        // Fallback across all interactive windows sorted by active/focused/application priority.
        val rankedRoots = try {
            windows.orEmpty()
                .sortedWith(
                    compareByDescending<android.view.accessibility.AccessibilityWindowInfo> { it.isActive }
                        .thenByDescending { it.isFocused }
                        .thenByDescending { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }
                        .thenByDescending { it.layer }
                )
                .mapNotNull { win ->
                    try {
                        win.root?.also { runCatching { it.refresh() } }
                    } catch (_: Throwable) {
                        null
                    }
                }
        } catch (_: Throwable) {
            emptyList()
        }

        return rankedRoots.firstOrNull { it.childCount > 0 }
            ?: active
            ?: rankedRoots.firstOrNull()
    }

    fun captureAndPublishSnapshot(eventType: String = "MANUAL"): ScreenSnapshot {
        val app = application as? SentinelApplication
        val settings = app?.currentSettings?.value
        val (w, h) = getScreenSize()
        val root = try {
            findBestRootNode()
        } catch (_: Throwable) {
            null
        }
        val pkg = root?.packageName?.toString().orEmpty().ifBlank { lastKnownPackage }
        val title = try {
            windows?.firstOrNull { it.isActive }?.title?.toString().orEmpty()
        } catch (_: Throwable) {
            ""
        }

        val snapshot = UiTreeParser.parse(
            root = root,
            packageName = pkg,
            windowTitle = title,
            activityName = currentActivityName,
            screenWidth = w,
            screenHeight = h,
            lastEventType = eventType,
            redactionEnabled = settings?.privacyRedactionEnabled ?: true,
            blockedPackages = settings?.blockedPackages ?: emptySet()
        )
        ScreenStateStore.updateSnapshot(snapshot)
        return snapshot
    }

    suspend fun awaitFreshSnapshot(delayMs: Long = 260L): ScreenSnapshot {
        delay(delayMs)
        return captureAndPublishSnapshot("POST_ACTION")
    }

    companion object {
        @Volatile
        var instance: SentinelAccessibilityService? = null
            private set

        val isConnected: Boolean
            get() = instance != null
    }
}
