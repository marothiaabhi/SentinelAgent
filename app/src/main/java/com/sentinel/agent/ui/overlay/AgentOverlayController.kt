package com.sentinel.agent.ui.overlay

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.sentinel.agent.SentinelApplication
import com.sentinel.agent.core.AgentRunState
import com.sentinel.agent.core.AgentRuntimeState
import com.sentinel.agent.core.GestureVisualEvent
import com.sentinel.agent.perception.ScreenStateStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Displays a compact floating TYPE_ACCESSIBILITY_OVERLAY status pill during active tasks
 * and optional transient visual ripple indicators for synthesized taps/swipes.
 * Requires no extra SYSTEM_ALERT_WINDOW permission because it runs inside AccessibilityService.
 */
class AgentOverlayController(private val service: AccessibilityService) {

    private val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var pillView: LinearLayout? = null
    private var statusText: TextView? = null
    private var stateJob: Job? = null
    private var gestureJob: Job? = null
    private var attached = false

    fun attach(runtimeState: StateFlow<AgentRuntimeState>, showGestureFeedback: Boolean) {
        if (attached) {
            gestureJob?.cancel()
            if (showGestureFeedback) subscribeGestureFeedback()
            return
        }
        attached = true
        stateJob = scope.launch {
            runtimeState.collectLatest { state ->
                if (state.isBusy) {
                    showOrUpdatePill(state)
                } else {
                    hidePill()
                }
            }
        }
        if (showGestureFeedback) subscribeGestureFeedback()
    }

    private fun subscribeGestureFeedback() {
        gestureJob?.cancel()
        gestureJob = scope.launch {
            ScreenStateStore.gestureEvents.collect { evt ->
                showGesturePulse(evt)
            }
        }
    }

    fun detach() {
        attached = false
        stateJob?.cancel()
        gestureJob?.cancel()
        hidePill()
    }

    private fun showOrUpdatePill(state: AgentRuntimeState) {
        mainHandler.post {
            if (pillView == null) {
                val dp = service.resources.displayMetrics.density
                val bg = GradientDrawable().apply {
                    setColor(Color.parseColor("#E6101824"))
                    cornerRadius = 24f * dp
                    setStroke((1f * dp).toInt(), Color.parseColor("#8838BDF8"))
                }
                val tv = TextView(service).apply {
                    setTextColor(Color.parseColor("#F1F5F9"))
                    textSize = 12f
                    maxLines = 1
                    setPadding((10 * dp).toInt(), (6 * dp).toInt(), (8 * dp).toInt(), (6 * dp).toInt())
                }
                val stopBtn = TextView(service).apply {
                    text = "STOP"
                    setTextColor(Color.parseColor("#FFFFFF"))
                    textSize = 11f
                    setPadding((10 * dp).toInt(), (5 * dp).toInt(), (10 * dp).toInt(), (5 * dp).toInt())
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#DC2626"))
                        cornerRadius = 16f * dp
                    }
                    setOnClickListener {
                        (service.application as? SentinelApplication)?.orchestrator?.stop("Stopped from overlay")
                    }
                }
                val container = LinearLayout(service).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = bg
                    setPadding((8 * dp).toInt(), (4 * dp).toInt(), (6 * dp).toInt(), (4 * dp).toInt())
                    addView(tv)
                    addView(stopBtn)
                }
                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    y = (48 * dp).toInt()
                }
                runCatching {
                    wm.addView(container, params)
                    pillView = container
                    statusText = tv
                }
            }
            val dot = when (state.runState) {
                AgentRunState.AWAITING_CONFIRMATION -> "⚠ "
                AgentRunState.PAUSED -> "❚❚ "
                else -> "● "
            }
            statusText?.text = "$dot${state.statusMessage.take(36)}"
        }
    }

    private fun hidePill() {
        mainHandler.post {
            pillView?.let { v ->
                runCatching { wm.removeView(v) }
            }
            pillView = null
            statusText = null
        }
    }

    private fun showGesturePulse(event: GestureVisualEvent) {
        mainHandler.post {
            val view = GestureRippleView(service, event)
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            )
            runCatching {
                wm.addView(view, params)
                mainHandler.postDelayed({
                    runCatching { wm.removeView(view) }
                }, 460L)
            }
        }
    }

    private class GestureRippleView(
        context: Context,
        private val event: GestureVisualEvent
    ) : View(context) {
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CC38BDF8")
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4438BDF8")
            style = Paint.Style.FILL
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.drawCircle(event.x, event.y, 42f, fillPaint)
            canvas.drawCircle(event.x, event.y, 42f, ringPaint)
            if (event.endX != null && event.endY != null) {
                canvas.drawLine(event.x, event.y, event.endX, event.endY, ringPaint)
                canvas.drawCircle(event.endX, event.endY, 18f, fillPaint)
            }
        }
    }
}
