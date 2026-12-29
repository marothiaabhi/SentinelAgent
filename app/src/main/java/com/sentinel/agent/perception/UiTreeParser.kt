package com.sentinel.agent.perception

import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import com.sentinel.agent.core.RectBounds
import com.sentinel.agent.core.ScreenSnapshot
import com.sentinel.agent.core.UiNodeSnapshot
import java.security.MessageDigest

/**
 * Traverses an AccessibilityNodeInfo hierarchy into a bounded, privacy-redacted
 * [ScreenSnapshot] suitable for both live UI inspection and LLM reasoning.
 */
object UiTreeParser {

    const val MAX_DEPTH = 36
    const val MAX_NODES = 320

    fun parse(
        root: AccessibilityNodeInfo?,
        packageName: String,
        windowTitle: String = "",
        activityName: String = "",
        screenWidth: Int,
        screenHeight: Int,
        lastEventType: String = "",
        redactionEnabled: Boolean = true,
        blockedPackages: Set<String> = emptySet()
    ): ScreenSnapshot {
        val now = System.currentTimeMillis()
        if (PrivacyRedactor.isPackageBlocked(packageName, blockedPackages)) {
            return ScreenSnapshot(
                packageName = packageName,
                activityName = activityName,
                windowTitle = windowTitle,
                timestampMs = now,
                screenWidth = screenWidth,
                screenHeight = screenHeight,
                nodes = emptyList(),
                isBlockedPackage = true,
                structureHash = "blocked:$packageName",
                lastEventType = lastEventType
            )
        }

        if (root == null) {
            return ScreenSnapshot(
                packageName = packageName,
                activityName = activityName,
                windowTitle = windowTitle,
                timestampMs = now,
                screenWidth = screenWidth,
                screenHeight = screenHeight,
                nodes = emptyList(),
                isBlockedPackage = false,
                structureHash = "empty:$packageName",
                lastEventType = lastEventType
            )
        }

        val collected = mutableListOf<UiNodeSnapshot>()
        val hashBuilder = StringBuilder(packageName).append('|')
        val rect = Rect()

        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > MAX_DEPTH || collected.size >= MAX_NODES) return

            val visible = try {
                node.isVisibleToUser
            } catch (_: Throwable) {
                true
            }
            // Some OEM ROMs (ColorOS/MIUI/OxygenOS) and Compose wrappers report
            // isVisibleToUser=false on ancestor containers while children are visible.
            node.getBoundsInScreen(rect)
            val bounds = RectBounds(rect.left, rect.top, rect.right, rect.bottom)

            val rawText = node.text?.toString()?.trim().orEmpty()
            val rawDesc = node.contentDescription?.toString()?.trim().orEmpty()
            val rawHint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                node.hintText?.toString()?.trim().orEmpty()
            } else {
                ""
            }
            val viewId = node.viewIdResourceName.orEmpty()
            val className = node.className?.toString().orEmpty()
            val isPassword = node.isPassword

            val isInteractive = node.isClickable ||
                node.isLongClickable ||
                node.isEditable ||
                node.isScrollable ||
                node.isCheckable

            val hasSemanticContent = rawText.isNotEmpty() || rawDesc.isNotEmpty() || rawHint.isNotEmpty()

            if ((visible || depth == 0) && (isInteractive || hasSemanticContent || viewId.isNotBlank()) && (bounds.isValid || hasSemanticContent)) {
                val shouldRedact = PrivacyRedactor.shouldRedactField(
                    isPassword = isPassword,
                    viewId = viewId,
                    hintText = rawHint,
                    contentDescription = rawDesc,
                    redactionEnabled = redactionEnabled
                )
                val safeText = if (shouldRedact && rawText.isNotEmpty()) {
                    PrivacyRedactor.redactText(rawText)
                } else {
                    rawText
                }
                val safeDesc = if (shouldRedact && isPassword && rawDesc.isNotEmpty()) {
                    PrivacyRedactor.redactText(rawDesc)
                } else {
                    rawDesc
                }

                val snapshot = UiNodeSnapshot(
                    index = collected.size,
                    packageName = node.packageName?.toString() ?: packageName,
                    viewId = viewId,
                    className = className,
                    text = safeText,
                    contentDescription = safeDesc,
                    hintText = rawHint,
                    bounds = bounds,
                    depth = depth,
                    isClickable = node.isClickable,
                    isLongClickable = node.isLongClickable,
                    isEditable = node.isEditable,
                    isScrollable = node.isScrollable,
                    isCheckable = node.isCheckable,
                    isChecked = node.isChecked,
                    isFocused = node.isFocused,
                    isEnabled = node.isEnabled,
                    isPassword = isPassword,
                    isRedacted = shouldRedact
                )
                collected.add(snapshot)
                hashBuilder
                    .append(snapshot.shortClass)
                    .append(':')
                    .append(snapshot.shortViewId)
                    .append(':')
                    .append(snapshot.text.take(18))
                    .append(';')
            }

            val childCount = node.childCount
            for (i in 0 until childCount) {
                if (collected.size >= MAX_NODES) break
                val child = node.getChild(i) ?: continue
                try {
                    visit(child, depth + 1)
                } finally {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        @Suppress("DEPRECATION")
                        child.recycle()
                    }
                }
            }
        }

        visit(root, 0)

        return ScreenSnapshot(
            packageName = packageName,
            activityName = activityName,
            windowTitle = windowTitle,
            timestampMs = now,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            nodes = collected,
            isBlockedPackage = false,
            structureHash = computeShortHash(hashBuilder.toString()),
            lastEventType = lastEventType
        )
    }

    fun computeShortHash(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.take(6).joinToString("") { "%02x".format(it) }
    }
}
