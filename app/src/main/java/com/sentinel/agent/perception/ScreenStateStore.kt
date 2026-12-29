package com.sentinel.agent.perception

import com.sentinel.agent.core.GestureVisualEvent
import com.sentinel.agent.core.ScreenSnapshot
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

/**
 * Reactive in-memory bus connecting SentinelAccessibilityService to the AgentOrchestrator,
 * OverlayController, and Jetpack Compose UI.
 */
object ScreenStateStore {

    private val _serviceConnected = MutableStateFlow(false)
    val serviceConnected: StateFlow<Boolean> = _serviceConnected.asStateFlow()

    private val _currentSnapshot = MutableStateFlow(ScreenSnapshot())
    val currentSnapshot: StateFlow<ScreenSnapshot> = _currentSnapshot.asStateFlow()

    private val _eventCount = MutableStateFlow(0L)
    val eventCount: StateFlow<Long> = _eventCount.asStateFlow()

    private val _lastNotificationText = MutableStateFlow("")
    val lastNotificationText: StateFlow<String> = _lastNotificationText.asStateFlow()

    private val _recentApps = MutableStateFlow<List<String>>(emptyList())
    val recentApps: StateFlow<List<String>> = _recentApps.asStateFlow()

    private val _gestureEvents = MutableSharedFlow<GestureVisualEvent>(extraBufferCapacity = 16)
    val gestureEvents: SharedFlow<GestureVisualEvent> = _gestureEvents.asSharedFlow()

    private val gestureId = AtomicLong(1L)

    fun setServiceConnected(connected: Boolean) {
        _serviceConnected.value = connected
    }

    fun updateSnapshot(snapshot: ScreenSnapshot) {
        val prev = _currentSnapshot.value
        _currentSnapshot.value = snapshot
        _eventCount.update { it + 1L }

        val pkg = snapshot.packageName
        if (pkg.isNotBlank() && pkg != prev.packageName) {
            _recentApps.update { list ->
                (listOf(pkg) + list.filterNot { it == pkg }).take(8)
            }
        }
    }

    fun updateNotificationText(text: String) {
        _lastNotificationText.value = text.take(240)
    }

    fun emitGestureVisual(
        x: Float,
        y: Float,
        endX: Float? = null,
        endY: Float? = null,
        label: String = ""
    ) {
        _gestureEvents.tryEmit(
            GestureVisualEvent(
                id = gestureId.getAndIncrement(),
                x = x,
                y = y,
                endX = endX,
                endY = endY,
                label = label
            )
        )
    }
}
