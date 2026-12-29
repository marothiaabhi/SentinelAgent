package com.sentinel.agent.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import com.sentinel.agent.core.SwipeDirection
import com.sentinel.agent.perception.ScreenStateStore
import com.sentinel.agent.service.SentinelAccessibilityService
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Dispatches real touch gestures through AccessibilityService.dispatchGesture
 * with safe screen clamping, timeouts, and visual overlay feedback.
 */
class GestureController {

    suspend fun tap(
        service: SentinelAccessibilityService,
        rawX: Float,
        rawY: Float,
        durationMs: Long = 80L,
        emitVisual: Boolean = true
    ): Boolean {
        val (w, h) = service.getScreenSize()
        val x = rawX.coerceIn(1f, (w - 1).toFloat())
        val y = rawY.coerceIn(1f, (h - 1).toFloat())
        if (emitVisual) ScreenStateStore.emitGestureVisual(x, y, label = "Tap")

        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(40L, 400L))
        return dispatch(service, GestureDescription.Builder().addStroke(stroke).build(), durationMs + 1500L)
    }

    suspend fun doubleTap(
        service: SentinelAccessibilityService,
        rawX: Float,
        rawY: Float,
        emitVisual: Boolean = true
    ): Boolean {
        val first = tap(service, rawX, rawY, 60L, emitVisual)
        if (!first) return false
        delay(110L)
        return tap(service, rawX, rawY, 60L, false)
    }

    suspend fun longPress(
        service: SentinelAccessibilityService,
        rawX: Float,
        rawY: Float,
        durationMs: Long = 750L,
        emitVisual: Boolean = true
    ): Boolean {
        val (w, h) = service.getScreenSize()
        val x = rawX.coerceIn(1f, (w - 1).toFloat())
        val y = rawY.coerceIn(1f, (h - 1).toFloat())
        if (emitVisual) ScreenStateStore.emitGestureVisual(x, y, label = "Hold")

        val path = Path().apply { moveTo(x, y) }
        val safeDuration = durationMs.coerceIn(500L, 3000L)
        val stroke = GestureDescription.StrokeDescription(path, 0L, safeDuration)
        return dispatch(service, GestureDescription.Builder().addStroke(stroke).build(), safeDuration + 1500L)
    }

    /**
     * Scrolls content in [direction]:
     * - DOWN scrolls down the page (finger swipes upward)
     * - UP scrolls up the page (finger swipes downward)
     * - LEFT moves content left (finger swipes right -> left)
     * - RIGHT moves content right (finger swipes left -> right)
     */
    suspend fun swipe(
        service: SentinelAccessibilityService,
        direction: SwipeDirection,
        distanceRatio: Float = 0.52f,
        durationMs: Long = 360L,
        emitVisual: Boolean = true
    ): Boolean {
        val (w, h) = service.getScreenSize()
        val ratio = distanceRatio.coerceIn(0.2f, 0.8f)
        val cx = w * 0.5f
        val cy = h * 0.52f
        val dy = h * ratio * 0.5f
        val dx = w * ratio * 0.5f

        val (sx, sy, ex, ey) = when (direction) {
            SwipeDirection.DOWN -> listOf(cx, (cy + dy).coerceAtMost(h * 0.86f), cx, (cy - dy).coerceAtLeast(h * 0.16f))
            SwipeDirection.UP -> listOf(cx, (cy - dy).coerceAtLeast(h * 0.18f), cx, (cy + dy).coerceAtMost(h * 0.86f))
            SwipeDirection.LEFT -> listOf((cx + dx).coerceAtMost(w * 0.9f), cy, (cx - dx).coerceAtLeast(w * 0.1f), cy)
            SwipeDirection.RIGHT -> listOf((cx - dx).coerceAtLeast(w * 0.1f), cy, (cx + dx).coerceAtMost(w * 0.9f), cy)
        }
        return drag(service, sx, sy, ex, ey, durationMs, emitVisual, "Swipe ${direction.name.lowercase()}")
    }

    suspend fun drag(
        service: SentinelAccessibilityService,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long = 450L,
        emitVisual: Boolean = true,
        label: String = "Drag"
    ): Boolean {
        val (w, h) = service.getScreenSize()
        val sx = startX.coerceIn(1f, (w - 1).toFloat())
        val sy = startY.coerceIn(1f, (h - 1).toFloat())
        val ex = endX.coerceIn(1f, (w - 1).toFloat())
        val ey = endY.coerceIn(1f, (h - 1).toFloat())
        if (emitVisual) ScreenStateStore.emitGestureVisual(sx, sy, ex, ey, label = label)

        val path = Path().apply {
            moveTo(sx, sy)
            // Gentle midpoint interpolation gives smoother scrolling in RecyclerView/Compose lists.
            val mx = (sx + ex) / 2f
            val my = (sy + ey) / 2f
            quadTo(mx, my, ex, ey)
        }
        val safeDuration = durationMs.coerceIn(150L, 2500L)
        val stroke = GestureDescription.StrokeDescription(path, 0L, safeDuration)
        return dispatch(service, GestureDescription.Builder().addStroke(stroke).build(), safeDuration + 1500L)
    }

    private suspend fun dispatch(
        service: SentinelAccessibilityService,
        gesture: GestureDescription,
        timeoutMs: Long
    ): Boolean {
        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val dispatched = service.dispatchGesture(
                    gesture,
                    object : AccessibilityService.GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            if (cont.isActive) cont.resume(true)
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            if (cont.isActive) cont.resume(false)
                        }
                    },
                    null
                )
                if (!dispatched && cont.isActive) {
                    cont.resume(false)
                }
            }
        } ?: false
    }
}
