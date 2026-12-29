package com.sentinel.agent.nlp

import com.sentinel.agent.core.AgentAction
import com.sentinel.agent.core.AgentStep
import com.sentinel.agent.core.GlobalNavAction
import com.sentinel.agent.core.RiskLevel
import com.sentinel.agent.core.SwipeDirection
import com.sentinel.agent.core.SystemSettingType
import com.sentinel.agent.perception.PrivacyRedactor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Deterministic, zero-latency on-device NLP parser and multi-step command chainer.
 * Splits compound user instructions into ordered, risk-tagged [AgentStep] actions
 * that work offline without requiring an API key.
 */
class LocalCommandParser {

    fun parseCommandChain(
        rawInput: String,
        installedApps: List<AppCatalog.InstalledApp> = emptyList(),
        clipboardText: String = ""
    ): List<AgentStep> {
        val substituted = applyPlaceholders(rawInput.trim(), clipboardText)
        if (substituted.isBlank()) return emptyList()

        val clauses = splitIntoClauses(substituted)
        val steps = mutableListOf<AgentStep>()

        clauses.forEachIndexed { idx, clause ->
            val actions = parseClause(clause, installedApps)
            actions.forEach { action ->
                val stepIndex = steps.size
                val targetText = when (action) {
                    is AgentAction.TapNode -> action.targetText
                    is AgentAction.InputText -> action.text
                    is AgentAction.ScrollToFind -> action.targetText
                    is AgentAction.OpenApp -> action.appQuery
                    else -> null
                }
                val risk = maxOf(
                    PrivacyRedactor.assessRisk(clause, targetText),
                    intrinsicRisk(action)
                )
                steps.add(
                    AgentStep(
                        id = "step-${UUID.randomUUID().toString().take(8)}",
                        index = stepIndex,
                        description = action.shortDescription(),
                        action = action,
                        riskLevel = risk,
                        rawClause = clause
                    )
                )
            }
        }
        return steps
    }

    /**
     * Splits compound instructions on sequence connectors while protecting quoted strings.
     */
    fun splitIntoClauses(input: String): List<String> {
        // Normalize numbered lists ("1. open settings 2. tap display")
        val normalized = input
            .replace(Regex("""(?m)^\s*\d+[\).]\s*"""), "")
            .replace(Regex("""\s*\n+\s*"""), " ; ")
            .replace("->", " ; ")
            .replace("→", " ; ")

        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inSingleQuote = false
        var inDoubleQuote = false

        var i = 0
        while (i < normalized.length) {
            val ch = normalized[i]
            if (ch == '"' && !inSingleQuote) {
                inDoubleQuote = !inDoubleQuote
                current.append(ch)
                i++
                continue
            }
            if (ch == '\'' && !inDoubleQuote) {
                inSingleQuote = !inSingleQuote
                current.append(ch)
                i++
                continue
            }

            if (!inSingleQuote && !inDoubleQuote) {
                if (ch == ';') {
                    flushClause(current, result)
                    i++
                    continue
                }
                val matchedDelimiter = sequenceDelimiters.firstOrNull { delim ->
                    normalized.regionMatches(i, delim, 0, delim.length, ignoreCase = true)
                }
                if (matchedDelimiter != null) {
                    flushClause(current, result)
                    i += matchedDelimiter.length
                    continue
                }
            }
            current.append(ch)
            i++
        }
        flushClause(current, result)
        return result.filter { it.isNotBlank() }
    }

    private fun flushClause(buffer: StringBuilder, out: MutableList<String>) {
        val cleaned = buffer.toString()
            .trim()
            .trim(',', '.', ' ')
            .replace(Regex("""^(?:and\s+then|then|next|also|after\s+that|finally)\s+""", RegexOption.IGNORE_CASE), "")
            .trim()
        if (cleaned.isNotBlank()) {
            out.add(cleaned)
        }
        buffer.setLength(0)
    }

    private fun parseClause(
        clause: String,
        installedApps: List<AppCatalog.InstalledApp>
    ): List<AgentAction> {
        val lower = clause.lowercase().trim()

        // 1. Wait / pause / sleep
        waitRegex.find(lower)?.let { m ->
            val value = m.groupValues[1].toLongOrNull() ?: 1L
            val unit = m.groupValues[2]
            val ms = when {
                unit.startsWith("ms") || unit.startsWith("milli") -> value
                unit.startsWith("min") -> value * 60_000L
                else -> value * 1000L
            }.coerceIn(100L, 60_000L)
            return listOf(AgentAction.Wait(ms))
        }

        // 2. Wait until text appears
        waitForTextRegex.find(clause)?.let { m ->
            val target = cleanQuoted(m.groupValues[1])
            return listOf(AgentAction.WaitForScreen(expectedText = target, timeoutMs = 8000L))
        }

        // 3. Global system navigation
        when {
            lower.matches(Regex("""^(?:go\s+|press\s+|navigate\s+)?home(?:\s+screen)?$""")) ->
                return listOf(AgentAction.GlobalNav(GlobalNavAction.HOME))
            lower.matches(Regex("""^(?:go\s+|press\s+|navigate\s+)?back$""")) ->
                return listOf(AgentAction.GlobalNav(GlobalNavAction.BACK))
            lower.matches(Regex("""^(?:open\s+|show\s+|go\s+to\s+)?(?:recents|recent\s+apps|app\s+switcher|overview)$""")) ->
                return listOf(AgentAction.GlobalNav(GlobalNavAction.RECENTS))
            lower.matches(Regex("""^(?:open\s+|show\s+|pull\s+down\s+|expand\s+)?(?:notifications?|notification\s+shade)$""")) ->
                return listOf(AgentAction.GlobalNav(GlobalNavAction.NOTIFICATIONS))
            lower.matches(Regex("""^(?:open\s+|show\s+|pull\s+down\s+)?quick\s+settings$""")) ->
                return listOf(AgentAction.GlobalNav(GlobalNavAction.QUICK_SETTINGS))
            lower.matches(Regex("""^(?:take\s+(?:a\s+)?screenshot|capture\s+screen|screenshot)$""")) ->
                return listOf(AgentAction.GlobalNav(GlobalNavAction.TAKE_SCREENSHOT))
            lower.matches(Regex("""^(?:lock\s+(?:the\s+)?(?:screen|phone|device))$""")) ->
                return listOf(AgentAction.GlobalNav(GlobalNavAction.LOCK_SCREEN))
            lower.matches(Regex("""^(?:open\s+|show\s+)?power\s+(?:menu|dialog)$""")) ->
                return listOf(AgentAction.GlobalNav(GlobalNavAction.POWER_DIALOG))
        }

        // 4. Scroll to find & optionally tap (must run before settings keyword scan)
        scrollToFindRegex.find(clause)?.let { m ->
            val target = cleanQuoted(m.groupValues[1])
            val dir = if (lower.contains(" up")) SwipeDirection.UP else SwipeDirection.DOWN
            val tapIt = lower.contains("and tap") || lower.contains("and click") || lower.contains("and open")
            return listOf(AgentAction.ScrollToFind(targetText = target, direction = dir, maxScrolls = 6, tapWhenFound = tapIt))
        }

        // 5. Directional swipe / scroll
        swipeRegex.find(lower)?.let { m ->
            val semanticDir = when (m.groupValues[1]) {
                "down" -> SwipeDirection.DOWN
                "up" -> SwipeDirection.UP
                "left" -> SwipeDirection.LEFT
                "right" -> SwipeDirection.RIGHT
                else -> SwipeDirection.DOWN
            }
            return listOf(AgentAction.Swipe(direction = semanticDir))
        }

        // 6. Device settings controls (skip when user explicitly asks to tap/click/type/search/copy UI)
        val isExplicitUiAction = lower.startsWith("tap ") || lower.startsWith("click ") ||
            lower.startsWith("press ") || lower.startsWith("long press ") ||
            lower.startsWith("double tap ") || lower.startsWith("type ") ||
            lower.startsWith("enter ") || lower.startsWith("write ") ||
            lower.startsWith("search ") || lower.startsWith("copy ")
        if (!isExplicitUiAction) {
            parseSettingClause(lower)?.let { return listOf(it) }
        }

        // 7. Copy to clipboard
        copyRegex.find(clause)?.let { m ->
            return listOf(AgentAction.CopyClipboard(cleanQuoted(m.groupValues[1])))
        }

        // 8. Search for X (optionally tap search bar first via targetHint)
        searchRegex.find(clause)?.let { m ->
            val query = cleanQuoted(m.groupValues[1])
            return listOf(
                AgentAction.InputText(
                    text = query,
                    targetHint = "search",
                    clearFirst = true,
                    submit = true
                )
            )
        }

        // 9. Type/enter text into target field
        typeIntoRegex.find(clause)?.let { m ->
            val text = cleanQuoted(m.groupValues[1])
            val targetHint = cleanQuoted(m.groupValues[2])
            val submit = lower.contains("and submit") || lower.contains("and enter") || lower.contains("and search")
            return listOf(
                AgentAction.InputText(
                    text = text,
                    targetHint = targetHint,
                    clearFirst = true,
                    submit = submit
                )
            )
        }

        // 10. Type/enter text into currently focused / editable field
        typeRegex.find(clause)?.let { m ->
            val text = cleanQuoted(m.groupValues[1])
            val submit = lower.contains("and submit") || lower.contains("and enter")
            return listOf(
                AgentAction.InputText(
                    text = text,
                    targetHint = null,
                    clearFirst = lower.startsWith("replace") || lower.startsWith("clear and"),
                    submit = submit
                )
            )
        }

        // 11. Long press / hold
        longPressRegex.find(clause)?.let { m ->
            val target = cleanQuoted(m.groupValues[1])
            return listOf(AgentAction.LongPress(targetText = target))
        }

        // 12. Double tap
        doubleTapRegex.find(clause)?.let { m ->
            val target = cleanQuoted(m.groupValues[1])
            return listOf(AgentAction.DoubleTap(targetText = target))
        }

        // 13. Open app vs tap UI element
        openAppRegex.find(clause)?.let { m ->
            val target = cleanQuoted(m.groupValues[1])
            val resolvedPkg = AppCatalog.resolvePackage(target, installedApps)
            if (resolvedPkg != null) {
                return listOf(AgentAction.OpenApp(appQuery = target, packageName = resolvedPkg))
            }
            // If explicitly says "open <name> app", treat as OpenApp; otherwise tap on screen.
            if (lower.endsWith(" app") || lower.startsWith("launch ") || lower.startsWith("start ")) {
                return listOf(AgentAction.OpenApp(appQuery = target.removeSuffix(" app").trim(), packageName = null))
            }
            return listOf(AgentAction.TapNode(targetText = target))
        }

        // 14. Coordinate tap ("tap at 540, 1200")
        tapCoordRegex.find(lower)?.let { m ->
            val x = m.groupValues[1].toFloatOrNull()
            val y = m.groupValues[2].toFloatOrNull()
            if (x != null && y != null) {
                return listOf(AgentAction.TapNode(x = x, y = y))
            }
        }

        // 15. Tap node by index ("tap [4]" or "click node 4")
        tapIndexRegex.find(lower)?.let { m ->
            val idx = m.groupValues[1].toIntOrNull()
            if (idx != null) {
                return listOf(AgentAction.TapNode(nodeIndex = idx))
            }
        }

        // 16. Generic tap / click / press / select
        tapRegex.find(clause)?.let { m ->
            val target = cleanQuoted(m.groupValues[1])
            return listOf(AgentAction.TapNode(targetText = target))
        }

        // Fallback: treat short imperative phrases as tapping a matching label on screen.
        return listOf(AgentAction.TapNode(targetText = cleanQuoted(clause)))
    }

    private fun parseSettingClause(lower: String): AgentAction.SetSetting? {
        // Flashlight / torch
        if (lower.contains("flashlight") || lower.contains("torch")) {
            val value = when {
                lower.contains("off") || lower.contains("disable") -> "off"
                lower.contains("on") || lower.contains("enable") -> "on"
                else -> "toggle"
            }
            return AgentAction.SetSetting(SystemSettingType.FLASHLIGHT, value)
        }

        // Brightness
        if (lower.contains("brightness")) {
            val percent = Regex("""(\d{1,3})\s*%?""").find(lower)?.groupValues?.get(1)?.toIntOrNull()
            val value = when {
                lower.contains("auto") -> return AgentAction.SetSetting(SystemSettingType.BRIGHTNESS_MODE, "auto")
                lower.contains("manual") -> return AgentAction.SetSetting(SystemSettingType.BRIGHTNESS_MODE, "manual")
                percent != null -> percent.coerceIn(0, 100).toString()
                lower.contains("max") || lower.contains("full") -> "100"
                lower.contains("min") || lower.contains("lowest") -> "5"
                lower.contains("up") || lower.contains("increase") || lower.contains("higher") -> "+20"
                lower.contains("down") || lower.contains("decrease") || lower.contains("lower") || lower.contains("dim") -> "-20"
                else -> "50"
            }
            return AgentAction.SetSetting(SystemSettingType.BRIGHTNESS, value)
        }

        // Ringer mode
        if (lower.contains("ringer") || lower.contains("silent mode") || lower.contains("vibrate mode") ||
            Regex("""\b(?:mute|silence)\s+(?:phone|ringer|device)\b""").containsMatchIn(lower)
        ) {
            val value = when {
                lower.contains("vibrate") -> "vibrate"
                lower.contains("normal") || lower.contains("unmute") || lower.contains("sound on") -> "normal"
                else -> "silent"
            }
            return AgentAction.SetSetting(SystemSettingType.RINGER_MODE, value)
        }

        // Do Not Disturb
        if (lower.contains("do not disturb") || Regex("""\bdnd\b""").containsMatchIn(lower)) {
            val value = if (lower.contains("off") || lower.contains("disable")) "off" else "on"
            return AgentAction.SetSetting(SystemSettingType.DND, value)
        }

        // Auto-rotate
        if (lower.contains("auto rotate") || lower.contains("auto-rotate") || lower.contains("screen rotation")) {
            val value = when {
                lower.contains("off") || lower.contains("lock") || lower.contains("disable") -> "off"
                lower.contains("on") || lower.contains("enable") -> "on"
                else -> "toggle"
            }
            return AgentAction.SetSetting(SystemSettingType.AUTO_ROTATE, value)
        }

        // Volume
        if (lower.contains("volume") || lower == "mute" || lower == "unmute") {
            val type = when {
                lower.contains("alarm") -> SystemSettingType.VOLUME_ALARM
                lower.contains("ring") -> SystemSettingType.VOLUME_RING
                lower.contains("notif") -> SystemSettingType.VOLUME_NOTIFICATION
                else -> SystemSettingType.VOLUME_MEDIA
            }
            val percent = Regex("""(\d{1,3})\s*%?""").find(lower)?.groupValues?.get(1)?.toIntOrNull()
            val value = when {
                lower.contains("mute") && !lower.contains("unmute") -> "0"
                percent != null -> percent.coerceIn(0, 100).toString()
                lower.contains("max") || lower.contains("full") -> "100"
                lower.contains("up") || lower.contains("increase") || lower.contains("louder") -> "+15"
                lower.contains("down") || lower.contains("decrease") || lower.contains("quieter") -> "-15"
                else -> "50"
            }
            return AgentAction.SetSetting(type, value)
        }

        // Settings panels / screens
        if (lower.contains("wifi") || lower.contains("wi-fi")) {
            return AgentAction.SetSetting(SystemSettingType.WIFI_PANEL, lower)
        }
        if (lower.contains("internet panel") || lower.contains("mobile data settings")) {
            return AgentAction.SetSetting(SystemSettingType.INTERNET_PANEL, lower)
        }
        if (lower.contains("bluetooth")) {
            return AgentAction.SetSetting(SystemSettingType.BLUETOOTH_SETTINGS, lower)
        }
        if (lower.contains("airplane")) {
            return AgentAction.SetSetting(SystemSettingType.AIRPLANE_SETTINGS, lower)
        }
        if (lower.contains("battery saver")) {
            return AgentAction.SetSetting(SystemSettingType.BATTERY_SAVER_SETTINGS, lower)
        }
        if (lower.contains("battery settings")) {
            return AgentAction.SetSetting(SystemSettingType.BATTERY_SETTINGS, lower)
        }
        if (lower.contains("display settings")) {
            return AgentAction.SetSetting(SystemSettingType.DISPLAY_SETTINGS, lower)
        }
        if (lower.contains("sound settings")) {
            return AgentAction.SetSetting(SystemSettingType.SOUND_SETTINGS, lower)
        }
        if (lower.contains("location settings")) {
            return AgentAction.SetSetting(SystemSettingType.LOCATION_SETTINGS, lower)
        }
        if (lower.contains("accessibility settings")) {
            return AgentAction.SetSetting(SystemSettingType.ACCESSIBILITY_SETTINGS, lower)
        }
        return null
    }

    private fun intrinsicRisk(action: AgentAction): RiskLevel = when (action) {
        is AgentAction.GlobalNav -> when (action.nav) {
            GlobalNavAction.LOCK_SCREEN, GlobalNavAction.POWER_DIALOG -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }
        is AgentAction.ConfirmWithUser -> RiskLevel.HIGH
        else -> RiskLevel.LOW
    }

    private fun applyPlaceholders(input: String, clipboardText: String): String {
        val now = Date()
        val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(now)
        return input
            .replace("{{clipboard}}", clipboardText, ignoreCase = true)
            .replace("{{time}}", timeStr, ignoreCase = true)
            .replace("{{date}}", dateStr, ignoreCase = true)
    }

    private fun cleanQuoted(value: String): String =
        value.trim()
            .removeSurrounding("\"")
            .removeSurrounding("'")
            .trim()

    companion object {
        private val sequenceDelimiters = listOf(
            ", and then ",
            ", then ",
            " and then ",
            " after that ",
            ", next ",
            ", finally ",
            " then ",
            " next "
        )

        private val waitRegex = Regex("""^(?:wait|pause|sleep|delay)\s+(?:for\s+)?(\d+)\s*(ms|milliseconds?|s|sec|seconds?|m|min|minutes?)?""")
        private val waitForTextRegex = Regex("""^wait\s+(?:until|for)\s+["']?(.+?)["']?(?:\s+appears|\s+shows|\s+loads)?$""", RegexOption.IGNORE_CASE)
        private val scrollToFindRegex = Regex("""^scroll\s+(?:down|up)?\s*(?:to\s+find|until\s+you\s+see|for)\s+["']?(.+?)["']?(?:\s+and\s+(?:tap|click|open)(?:\s+it)?)?$""", RegexOption.IGNORE_CASE)
        private val swipeRegex = Regex("""^(?:swipe|scroll)\s+(up|down|left|right)\b""")
        private val copyRegex = Regex("""^copy\s+["']?(.+?)["']?(?:\s+to\s+clipboard)?$""", RegexOption.IGNORE_CASE)
        private val searchRegex = Regex("""^(?:search\s+(?:for\s+)?|look\s+up\s+|find\s+)["']?(.+?)["']?$""", RegexOption.IGNORE_CASE)
        private val typeIntoRegex = Regex("""^(?:type|enter|write|input|fill)\s+["']?(.+?)["']?\s+(?:into|in|inside|on)\s+["']?(.+?)["']?(?:\s+and\s+(?:submit|enter|search))?$""", RegexOption.IGNORE_CASE)
        private val typeRegex = Regex("""^(?:clear\s+and\s+)?(?:type|enter|write|input|replace\s+with)\s+["']?(.+?)["']?(?:\s+and\s+(?:submit|enter))?$""", RegexOption.IGNORE_CASE)
        private val longPressRegex = Regex("""^(?:long[\s-]?press|hold|press\s+and\s+hold)\s+(?:on\s+)?["']?(.+?)["']?$""", RegexOption.IGNORE_CASE)
        private val doubleTapRegex = Regex("""^double[\s-]?(?:tap|click)\s+(?:on\s+)?["']?(.+?)["']?$""", RegexOption.IGNORE_CASE)
        private val openAppRegex = Regex("""^(?:open|launch|start|switch\s+to|go\s+to)\s+["']?(.+?)["']?$""", RegexOption.IGNORE_CASE)
        private val tapCoordRegex = Regex("""^(?:tap|click|touch)\s+(?:at\s+)?\(?\s*(\d{1,4})\s*[,x\s]\s*(\d{1,4})\s*\)?$""")
        private val tapIndexRegex = Regex("""^(?:tap|click)\s+(?:node\s+|#|\[\s*)(\d+)\s*\]?$""")
        private val tapRegex = Regex("""^(?:tap|click|press|select|choose|hit)\s+(?:on\s+)?["']?(.+?)["']?$""", RegexOption.IGNORE_CASE)
    }
}
