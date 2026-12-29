package com.sentinel.agent.control

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.sentinel.agent.core.ActionExecutionResult
import com.sentinel.agent.core.AgentAction
import com.sentinel.agent.core.GlobalNavAction
import com.sentinel.agent.core.SwipeDirection
import com.sentinel.agent.core.UiNodeSnapshot
import com.sentinel.agent.nlp.NodeMatcher
import com.sentinel.agent.service.SentinelAccessibilityService
import kotlinx.coroutines.delay

/**
 * Executes high-level [AgentAction]s against the live device UI via AccessibilityNodeInfo
 * actions, with smooth coordinate gesture fallback and scroll-to-find support.
 */
class UiActionExecutor(
    private val gestureController: GestureController,
    private val systemController: SystemSettingsController
) {

    suspend fun execute(
        action: AgentAction,
        visualFeedback: Boolean = true
    ): ActionExecutionResult {
        return when (action) {
            is AgentAction.OpenApp -> systemController.launchApp(action.appQuery, action.packageName)
            is AgentAction.SetSetting -> systemController.applySetting(action.setting, action.value)
            is AgentAction.CopyClipboard -> systemController.copyToClipboard(action.text)
            is AgentAction.Wait -> {
                delay(action.durationMs.coerceIn(100L, 60_000L))
                ActionExecutionResult(true, "Waited ${action.durationMs}ms")
            }
            is AgentAction.Complete -> ActionExecutionResult(true, action.summary)
            is AgentAction.Fail -> ActionExecutionResult(false, action.reason)
            is AgentAction.ConfirmWithUser -> ActionExecutionResult(true, "Confirmed: ${action.prompt}")
            else -> {
                val service = SentinelAccessibilityService.instance
                    ?: return ActionExecutionResult(
                        success = false,
                        message = "Sentinel Accessibility Service is not enabled. Enable it in Settings first."
                    )
                executeAccessibilityAction(service, action, visualFeedback)
            }
        }
    }

    private suspend fun executeAccessibilityAction(
        service: SentinelAccessibilityService,
        action: AgentAction,
        visualFeedback: Boolean
    ): ActionExecutionResult {
        return when (action) {
            is AgentAction.GlobalNav -> performGlobalNav(service, action.nav)
            is AgentAction.Swipe -> {
                val ok = gestureController.swipe(service, action.direction, action.distanceRatio, action.durationMs, visualFeedback)
                ActionExecutionResult(ok, if (ok) "Swiped ${action.direction.name.lowercase()}" else "Swipe gesture cancelled")
            }
            is AgentAction.Drag -> {
                val ok = gestureController.drag(service, action.startX, action.startY, action.endX, action.endY, action.durationMs, visualFeedback)
                ActionExecutionResult(ok, if (ok) "Drag completed" else "Drag gesture cancelled")
            }
            is AgentAction.DoubleTap -> {
                val target = resolveCoordinates(service, action.targetText, null, null, null, action.x, action.y)
                    ?: return ActionExecutionResult(false, "Could not locate \"${action.targetText}\" for double-tap", shouldReplan = true)
                val ok = gestureController.doubleTap(service, target.first, target.second, visualFeedback)
                ActionExecutionResult(ok, if (ok) "Double-tapped ${action.targetText ?: "coordinates"}" else "Double-tap failed")
            }
            is AgentAction.LongPress -> {
                val target = resolveCoordinates(service, action.targetText, null, null, null, action.x, action.y)
                    ?: return ActionExecutionResult(false, "Could not locate \"${action.targetText}\" for long-press", shouldReplan = true)
                val ok = gestureController.longPress(service, target.first, target.second, action.durationMs, visualFeedback)
                ActionExecutionResult(ok, if (ok) "Long-pressed ${action.targetText ?: "coordinates"}" else "Long-press failed")
            }
            is AgentAction.TapNode -> performTapNode(service, action, visualFeedback)
            is AgentAction.InputText -> performInputText(service, action, visualFeedback)
            is AgentAction.ScrollToFind -> performScrollToFind(service, action, visualFeedback)
            is AgentAction.WaitForScreen -> performWaitForScreen(service, action)
            else -> ActionExecutionResult(false, "Unhandled action type")
        }
    }

    private suspend fun performTapNode(
        service: SentinelAccessibilityService,
        action: AgentAction.TapNode,
        visualFeedback: Boolean
    ): ActionExecutionResult {
        if (action.x != null && action.y != null) {
            val ok = gestureController.tap(service, action.x, action.y, emitVisual = visualFeedback)
            return ActionExecutionResult(ok, if (ok) "Tapped (${action.x.toInt()}, ${action.y.toInt()})" else "Tap cancelled")
        }

        val snapshot = service.captureAndPublishSnapshot("PRE_TAP")
        if (snapshot.isBlockedPackage) {
            return ActionExecutionResult(false, "Blocked for privacy in ${snapshot.packageName}")
        }

        val match = NodeMatcher.findBestNode(
            nodes = snapshot.nodes,
            targetText = action.targetText,
            contentDesc = action.contentDesc,
            viewId = action.viewId,
            nodeIndex = action.nodeIndex
        ) ?: return ActionExecutionResult(
            success = false,
            message = "Element not found: ${action.targetText ?: action.contentDesc ?: action.viewId ?: action.nodeIndex}",
            shouldReplan = true
        )

        // Try native accessibility ACTION_CLICK first for reliability across dialogs and lists.
        val nativeClicked = tryNativeNodeClick(service.findBestRootNode(), match.node)
        if (nativeClicked) {
            return ActionExecutionResult(
                true,
                "Clicked [${match.node.index}] \"${match.node.displayLabel}\" (${match.reason})"
            )
        }

        // Fallback to center-point touch gesture for custom canvases / Compose / Flutter views.
        val ok = gestureController.tap(
            service,
            match.node.bounds.centerX.toFloat(),
            match.node.bounds.centerY.toFloat(),
            emitVisual = visualFeedback
        )
        return ActionExecutionResult(
            ok,
            if (ok) "Tapped [${match.node.index}] \"${match.node.displayLabel}\" via gesture"
            else "Failed to tap [${match.node.index}]",
            shouldReplan = !ok
        )
    }

    private suspend fun performInputText(
        service: SentinelAccessibilityService,
        action: AgentAction.InputText,
        visualFeedback: Boolean
    ): ActionExecutionResult {
        val snapshot = service.captureAndPublishSnapshot("PRE_INPUT")
        if (snapshot.isBlockedPackage) {
            return ActionExecutionResult(false, "Input blocked for privacy in ${snapshot.packageName}")
        }

        val match = NodeMatcher.findBestNode(
            nodes = snapshot.nodes,
            targetText = action.targetHint,
            nodeIndex = action.nodeIndex,
            requireEditable = true
        )

        // If user asked to search and the visible control is a Search icon/button rather than an EditText, tap it first!
        if (match != null && !match.node.isEditable && action.targetHint != null) {
            val tapped = tryNativeNodeClick(service.findBestRootNode(), match.node)
                || gestureController.tap(
                    service,
                    match.node.bounds.centerX.toFloat(),
                    match.node.bounds.centerY.toFloat(),
                    emitVisual = visualFeedback
                )
            if (tapped) {
                delay(450L)
            }
        }

        val freshRoot = service.findBestRootNode()
            ?: return ActionExecutionResult(false, "No active window available for text entry", shouldReplan = true)

        val targetNode = findLiveEditableNode(freshRoot, action.targetHint)
            ?: findFocusedNode(freshRoot)
            ?: return ActionExecutionResult(
                false,
                "Could not find an editable text field${action.targetHint?.let { " matching \"$it\"" } ?: ""}",
                shouldReplan = true
            )

        if (targetNode.isPassword) {
            return ActionExecutionResult(false, "Refusing to type into a password field for security")
        }

        targetNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        delay(120L)

        val newText = if (action.clearFirst) {
            action.text
        } else {
            val existing = targetNode.text?.toString().orEmpty()
            existing + action.text
        }

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
        }
        val setOk = targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

        if (setOk && action.submit && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            delay(150L)
            targetNode.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }

        return if (setOk) {
            ActionExecutionResult(true, "Entered \"${action.text.take(36)}\"${if (action.submit) " and submitted" else ""}")
        } else {
            ActionExecutionResult(false, "Field rejected ACTION_SET_TEXT", shouldReplan = true)
        }
    }

    private suspend fun performScrollToFind(
        service: SentinelAccessibilityService,
        action: AgentAction.ScrollToFind,
        visualFeedback: Boolean
    ): ActionExecutionResult {
        repeat(action.maxScrolls.coerceIn(1, 10) + 1) { attempt ->
            val snapshot = service.captureAndPublishSnapshot("SCROLL_SCAN")
            val match = NodeMatcher.findBestNode(snapshot.nodes, targetText = action.targetText)
            if (match != null && match.score >= 180) {
                if (action.tapWhenFound) {
                    val tapRes = performTapNode(
                        service,
                        AgentAction.TapNode(nodeIndex = match.node.index, targetText = action.targetText),
                        visualFeedback
                    )
                    return ActionExecutionResult(
                        tapRes.success,
                        "Found \"${match.node.displayLabel}\" after $attempt scroll(s); ${tapRes.message}"
                    )
                }
                return ActionExecutionResult(true, "Found \"${match.node.displayLabel}\" after $attempt scroll(s)")
            }

            if (attempt < action.maxScrolls) {
                gestureController.swipe(service, action.direction, 0.55f, 360L, visualFeedback)
                delay(420L)
            }
        }
        return ActionExecutionResult(
            false,
            "\"${action.targetText}\" not found after ${action.maxScrolls} scrolls",
            shouldReplan = true
        )
    }

    private suspend fun performWaitForScreen(
        service: SentinelAccessibilityService,
        action: AgentAction.WaitForScreen
    ): ActionExecutionResult {
        val deadline = System.currentTimeMillis() + action.timeoutMs.coerceIn(500L, 20_000L)
        while (System.currentTimeMillis() < deadline) {
            val snap = service.captureAndPublishSnapshot("WAIT_POLL")
            val pkgMatches = action.expectedPackage.isNullOrBlank() ||
                snap.packageName.contains(action.expectedPackage, ignoreCase = true)
            val textMatches = action.expectedText.isNullOrBlank() ||
                NodeMatcher.findBestNode(snap.nodes, targetText = action.expectedText)?.let { it.score >= 180 } == true
            if (pkgMatches && textMatches) {
                return ActionExecutionResult(true, "Screen condition satisfied (${snap.packageName})")
            }
            delay(350L)
        }
        return ActionExecutionResult(false, "Timed out waiting for ${action.expectedText ?: action.expectedPackage}", shouldReplan = true)
    }

    private fun performGlobalNav(service: SentinelAccessibilityService, nav: GlobalNavAction): ActionExecutionResult {
        val code = when (nav) {
            GlobalNavAction.HOME -> AccessibilityService.GLOBAL_ACTION_HOME
            GlobalNavAction.BACK -> AccessibilityService.GLOBAL_ACTION_BACK
            GlobalNavAction.RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS
            GlobalNavAction.NOTIFICATIONS -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            GlobalNavAction.QUICK_SETTINGS -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
            GlobalNavAction.POWER_DIALOG -> AccessibilityService.GLOBAL_ACTION_POWER_DIALOG
            GlobalNavAction.LOCK_SCREEN -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
                else return ActionExecutionResult(false, "Lock screen requires Android 9+")
            }
            GlobalNavAction.TAKE_SCREENSHOT -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT
                else return ActionExecutionResult(false, "Screenshot global action requires Android 9+")
            }
        }
        val ok = service.performGlobalAction(code)
        return ActionExecutionResult(ok, if (ok) "Performed ${nav.name.lowercase().replace('_', ' ')}" else "Global action failed")
    }

    private fun resolveCoordinates(
        service: SentinelAccessibilityService,
        targetText: String?,
        contentDesc: String?,
        viewId: String?,
        nodeIndex: Int?,
        x: Float?,
        y: Float?
    ): Pair<Float, Float>? {
        if (x != null && y != null) return x to y
        val snap = service.captureAndPublishSnapshot("RESOLVE_COORDS")
        val match = NodeMatcher.findBestNode(snap.nodes, targetText, contentDesc, viewId, nodeIndex) ?: return null
        return match.node.bounds.centerX.toFloat() to match.node.bounds.centerY.toFloat()
    }

    private fun tryNativeNodeClick(root: AccessibilityNodeInfo?, target: UiNodeSnapshot): Boolean {
        if (root == null) return false
        val rect = android.graphics.Rect()
        fun search(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
            if (depth > 36) return null
            node.getBoundsInScreen(rect)
            val boundsMatch = rect.left == target.bounds.left &&
                rect.top == target.bounds.top &&
                rect.right == target.bounds.right &&
                rect.bottom == target.bounds.bottom
            val idMatch = target.viewId.isBlank() || node.viewIdResourceName == target.viewId
            val textMatch = target.text.isBlank() || node.text?.toString()?.trim() == target.text
            if (boundsMatch && idMatch && (textMatch || target.contentDescription.isNotBlank())) {
                return node
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                val found = search(child, depth + 1)
                if (found != null) return found
            }
            return null
        }

        var cursor = search(root, 0) ?: return false
        // Walk upward to nearest clickable parent if the text label itself isn't clickable.
        var hops = 0
        while (hops < 4) {
            if (cursor.isClickable && cursor.isEnabled) {
                return cursor.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            cursor = cursor.parent ?: break
            hops++
        }
        return false
    }

    private fun findLiveEditableNode(root: AccessibilityNodeInfo, hint: String?): AccessibilityNodeInfo? {
        val editables = mutableListOf<AccessibilityNodeInfo>()
        fun collect(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 36) return
            if (node.isVisibleToUser && node.isEditable) {
                editables.add(node)
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                collect(child, depth + 1)
            }
        }
        collect(root, 0)
        if (editables.isEmpty()) return null
        if (hint.isNullOrBlank()) {
            return editables.firstOrNull { it.isFocused } ?: editables.first()
        }
        val lower = hint.lowercase()
        return editables.firstOrNull { node ->
            val h = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) node.hintText?.toString().orEmpty() else ""
            val d = node.contentDescription?.toString().orEmpty()
            val id = node.viewIdResourceName.orEmpty()
            "$h $d $id".lowercase().contains(lower)
        } ?: editables.firstOrNull { it.isFocused } ?: editables.first()
    }

    private fun findFocusedNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        return root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
    }
}
