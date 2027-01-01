package com.sentinel.agent.nlp

import com.sentinel.agent.core.ScreenSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Bilingual (English + Hindi/Hinglish) router that distinguishes conversational chat,
 * live screen Q&A, and autonomous device automation — just like ChatGPT + Agent mode.
 */
object ConversationalRouter {

    enum class IntentMode {
        CHAT,
        SCREEN_QA,
        AUTOMATION
    }

    private val automationStarts = listOf(
        "open ", "launch ", "start ", "switch to ", "go to ", "tap ", "click ", "press ",
        "long press ", "double tap ", "scroll ", "swipe ", "type ", "enter ", "write ",
        "fill ", "search ", "find ", "set ", "turn on", "turn off", "enable ", "disable ",
        "mute", "unmute", "silence ", "dim ", "increase ", "decrease ", "take a screenshot",
        "take screenshot", "capture screen", "screenshot", "lock screen", "lock phone",
        "go home", "go back", "show recents", "open notifications", "quick settings",
        "wait ", "pause ", "sleep ", "copy "
    )

    private val screenQaPhrases = listOf(
        "what is on my screen", "what's on my screen", "whats on my screen",
        "read my screen", "read the screen", "read screen", "describe my screen",
        "describe screen", "summarize screen", "summarize this screen", "summarize this page",
        "what app is open", "which app is open", "explain this screen", "explain screen",
        "screen pe kya", "screen par kya", "kya dikh raha", "is screen ko padho",
        "स्क्रीन पर क्या", "क्या दिख रहा", "स्क्रीन पढ़ो", "स्क्रीन बताओ"
    )

    private val hinglishRules: List<Pair<Regex, (MatchResult) -> String>> = listOf(
        Regex("""^(.+?)\s+(?:kholo|khol\s+do|open\s+karo|open\s+kar\s+do|chalu\s+karo|start\s+karo)$""") to
            { m -> "open ${m.groupValues[1].trim()}" },
        Regex("""^(?:flashlight|torch)\s+(?:jalao|jala\s+do|on\s+karo|chalu\s+karo)$""") to
            { _ -> "turn on flashlight" },
        Regex("""^(?:flashlight|torch)\s+(?:band\s+karo|bujhao|off\s+karo|band\s+kar\s+do)$""") to
            { _ -> "turn off flashlight" },
        Regex("""^brightness\s+(\d{1,3})\s*%?\s*(?:karo|kar\s+do|set\s+karo|rakho)$""") to
            { m -> "set brightness to ${m.groupValues[1]}%" },
        Regex("""^brightness\s+(?:kam|low|dheere|dim)\s*(?:karo|kar\s+do)?$""") to
            { _ -> "brightness down" },
        Regex("""^brightness\s+(?:badhao|jyada|zyada|high|full|max)\s*(?:karo|kar\s+do)?$""") to
            { _ -> "brightness up" },
        Regex("""^(?:media\s+)?volume\s+(\d{1,3})\s*%?\s*(?:karo|kar\s+do|set\s+karo)$""") to
            { m -> "set media volume to ${m.groupValues[1]}%" },
        Regex("""^(?:awaz|awaaz|sound|volume)\s+(?:badhao|tez|zyada|jyada|up)\s*(?:karo|kar\s+do)?$""") to
            { _ -> "volume up" },
        Regex("""^(?:awaz|awaaz|sound|volume)\s+(?:kam|dheere|low|down)\s*(?:karo|kar\s+do)?$""") to
            { _ -> "volume down" },
        Regex("""^(?:phone\s+)?silent\s*(?:karo|kar\s+do|pe\s+lagao|mode\s+on)$""") to
            { _ -> "set ringer to silent" },
        Regex("""^(?:phone\s+)?vibrate\s*(?:karo|kar\s+do|pe\s+lagao|mode\s+on)$""") to
            { _ -> "set ringer to vibrate" },
        Regex("""^(?:dnd|do\s+not\s+disturb)\s+(?:on\s+karo|chalu\s+karo|lagao)$""") to
            { _ -> "enable do not disturb" },
        Regex("""^(?:dnd|do\s+not\s+disturb)\s+(?:off\s+karo|band\s+karo|hatao)$""") to
            { _ -> "disable do not disturb" },
        Regex("""^(?:back|peeche|piche|wapas)\s+(?:jao|aao|chalo)$""") to
            { _ -> "go back" },
        Regex("""^home\s+(?:jao|screen\s+pe\s+jao|pe\s+jao|chalo)$""") to
            { _ -> "go home" },
        Regex("""^screenshot\s+(?:lo|le\s+lo|khicho|capture\s+karo)$""") to
            { _ -> "take a screenshot" },
        Regex("""^(?:neeche|niche)\s+scroll\s*(?:karo|kar\s+do)?$""") to
            { _ -> "scroll down" },
        Regex("""^(?:upar|oopar)\s+scroll\s*(?:karo|kar\s+do)?$""") to
            { _ -> "scroll up" },
        Regex("""^(.+?)\s+(?:par|pe)\s+(?:tap|click)\s*(?:karo|kar\s+do)$""") to
            { m -> "tap ${m.groupValues[1].trim()}" },
        Regex("""^(?:phone|screen)\s+lock\s*(?:karo|kar\s+do)$""") to
            { _ -> "lock screen" }
    )

    private val hindiConnectors = Regex("""\b(?:phir|fir|uske\s+baad|aur\s+phir|aur\s+fir|उसके\s+बाद|फिर)\b""", RegexOption.IGNORE_CASE)

    /**
     * Converts Hinglish/Hindi multi-step phrasing into canonical English clauses
     * so the deterministic offline command parser executes them accurately.
     */
    fun normalizeHinglishCommand(raw: String): String {
        val preSplit = raw
            .replace(hindiConnectors, " then ")
            .replace("खोलो", "kholo")
            .replace("बंद करो", "band karo")
            .replace("चालू करो", "chalu karo")
            .replace("जलाओ", "jalao")
            .replace("बढ़ाओ", "badhao")
            .replace("कम करो", "kam karo")
            .replace("वापस जाओ", "back jao")
            .replace("होम जाओ", "home jao")
            .replace("स्क्रीनशॉट लो", "screenshot lo")

        val parts = preSplit.split(Regex("""\s*(?:,|;|->|→|\bthen\b)\s*""", RegexOption.IGNORE_CASE))
        val normalized = parts.mapNotNull { part ->
            val trimmed = part.trim()
            if (trimmed.isBlank()) return@mapNotNull null
            val lower = trimmed.lowercase()
            for ((regex, transform) in hinglishRules) {
                val match = regex.find(lower)
                if (match != null) return@mapNotNull transform(match)
            }
            trimmed
        }
        return normalized.joinToString(", then ")
    }

    fun classifyIntent(rawInput: String): IntentMode {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) return IntentMode.CHAT
        val lower = trimmed.lowercase()

        if (screenQaPhrases.any { lower.contains(it) }) {
            return IntentMode.SCREEN_QA
        }

        val normalized = normalizeHinglishCommand(trimmed).lowercase()
        val hasChain = lower.contains(" then ") || lower.contains(";") || lower.contains("->") || lower.contains("phir")
        val looksLikeAutomation = hasChain || automationStarts.any { normalized.startsWith(it) || lower.startsWith(it) }
        val isQuestion = lower.endsWith("?") ||
            lower.startsWith("what ") || lower.startsWith("why ") ||
            lower.startsWith("how ") || lower.startsWith("who ") ||
            lower.startsWith("when ") || lower.startsWith("where ") ||
            lower.startsWith("can you explain") || lower.startsWith("explain ") ||
            lower.startsWith("tell me") || lower.startsWith("write a ") ||
            lower.startsWith("draft ") || lower.startsWith("kya ") ||
            lower.startsWith("kaise ") || lower.startsWith("kyu ") ||
            lower.startsWith("batao ")

        if (isQuestion && !hasChain) {
            return IntentMode.CHAT
        }
        if (looksLikeAutomation) {
            return IntentMode.AUTOMATION
        }
        return IntentMode.CHAT
    }

    fun buildOfflineScreenSummary(snapshot: ScreenSnapshot, preferHindi: Boolean): String {
        if (snapshot.isBlockedPackage) {
            return if (preferHindi) {
                "यह ऐप (`${snapshot.packageName}`) आपकी **Privacy Blocklist** में है, इसलिए सुरक्षा के लिए मैंने इसकी स्क्रीन नहीं पढ़ी।"
            } else {
                "This app (`${snapshot.packageName}`) is on your **Privacy Blocklist**, so I did not read its screen for your security."
            }
        }
        if (snapshot.packageName.isBlank() && snapshot.nodes.isEmpty()) {
            return if (preferHindi) {
                "अभी कोई active screen नहीं दिख रही है। कृपया **Settings → Accessibility → Androbi AI Agent** को ON करें (Android 13+ पर पहले App Info → ⋮ → Allow restricted settings करें)।"
            } else {
                "I don't see an active screen yet. Make sure **Androbi AI Agent** is enabled in **Accessibility Settings** (on Android 13+, tap App Info → ⋮ → Allow restricted settings first)."
            }
        }

        val appName = snapshot.packageName.substringAfterLast('.')
        val labels = snapshot.nodes
            .filter { !it.isRedacted && (it.text.isNotBlank() || it.contentDescription.isNotBlank()) }
            .map { (it.text.ifBlank { it.contentDescription }).take(42).replace("\n", " ") }
            .distinct()
            .take(12)

        return buildString {
            if (preferHindi) {
                appendLine("### 📱 Current Screen Summary")
                appendLine("- **App:** `$appName` (`${snapshot.packageName}`)")
                appendLine("- **Elements:** ${snapshot.nodes.size} total · ${snapshot.interactiveCount} interactive")
                if (labels.isNotEmpty()) {
                    appendLine("\n**स्क्रीन पर दिख रहा टेक्स्ट / बटन:**")
                    labels.forEach { appendLine("- $it") }
                }
            } else {
                appendLine("### 📱 Current Screen Summary")
                appendLine("- **App:** `$appName` (`${snapshot.packageName}`)")
                appendLine("- **Elements:** ${snapshot.nodes.size} total · ${snapshot.interactiveCount} interactive")
                if (labels.isNotEmpty()) {
                    appendLine("\n**Visible items:**")
                    labels.forEach { appendLine("- $it") }
                }
            }
        }.trim()
    }

    fun buildOfflineChatReply(rawInput: String): String {
        val trimmed = rawInput.trim()
        val lower = trimmed.lowercase()
        val isHindi = trimmed.any { it in '\u0900'..'\u097F' } ||
            listOf("kya", "kaise", "hai", "nahi", "karo", "mera", "mujhe", "batao", "namaste", "shukriya").any { lower.contains(it) }

        // Simple math helper ("12 * 8" or "what is 25 + 17")
        trySimpleMath(lower)?.let { ans ->
            return if (isHindi) "इसका जवाब है: **$ans**" else "The answer is **$ans**."
        }

        if (lower.matches(Regex("""^(?:hi|hello|hey|namaste|hii+|yo|good\s+(?:morning|afternoon|evening)|hola).*"""))) {
            return if (isHindi) {
                "नमस्ते! मैं **Androbi** हूँ — आपका AI assistant + autonomous Android agent.\n\nमैं आपके लिए ये कर सकता हूँ:\n- **Phone control:** `settings kholo`, `torch jalao`, `brightness 40 karo`, `silent kar do`\n- **Multi-step automation:** `Open Settings, then scroll down and tap Display`\n- **Live screen reading:** `screen pe kya hai?`\n- **Full ChatGPT-style AI chat:** **Drawer → Settings** में अपनी **Gemini API key** जोड़ें!"
            } else {
                "Hey! I'm **Androbi** — your AI assistant and autonomous Android controller.\n\nHere's what you can ask right now:\n- **Control your phone:** `open Settings, then set brightness to 40%`\n- **Hinglish / Hindi:** `torch jalao`, `volume badhao`, `screen pe kya hai?`\n- **Full AI chat & reasoning:** Add your **Gemini API key** in **Menu → Settings** for open-ended ChatGPT-grade answers, writing, coding, and smart multi-app ReAct control."
            }
        }

        if (lower.contains("time") || lower.contains("samay") || lower.contains("kitne baje")) {
            val t = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
            return if (isHindi) "अभी समय है: **$t**" else "The current time is **$t**."
        }

        if (lower.contains("date") || lower.contains("aaj ki tarikh") || lower.contains("today")) {
            val d = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date())
            return if (isHindi) "आज की तारीख है: **$d**" else "Today is **$d**."
        }

        if (lower.contains("who are you") || lower.contains("kaun ho") || lower.contains("help") || lower.contains("madad")) {
            return if (isHindi) {
                "मैं **Androbi v2.0** हूँ। मैं ChatGPT की तरह बात कर सकता हूँ और **Accessibility Service** के ज़रिए आपके Android फोन को चला भी सकता हूँ।\n\n**Tip:** Open-ended सवाल, coding, writing, translation, और smart multi-app tasks के लिए **Menu → Settings** में अपनी **Gemini API key** डालें।"
            } else {
                "I'm **Androbi v2.0** — a conversational AI assistant paired with an autonomous Android Accessibility agent.\n\n**Try:**\n- `Open Chrome, then search for weather`\n- `Set ringer to vibrate, then brightness to 30%`\n- `What's on my screen?`\n- Add a **Gemini API key** in **Menu → Settings** to unlock full ChatGPT-style Q&A, writing, coding, and closed-loop ReAct planning."
            }
        }

        return if (isHindi) {
            "मैं अभी **Offline Local Mode** में हूँ, इसलिए सामान्य बातचीत और open-ended AI सवालों के लिए मुझे **Gemini API key** चाहिए (Menu → Settings → Gemini API Key)।\n\nअभी आप मुझे phone commands सीधे दे सकते हैं, जैसे:\n- `settings kholo`\n- `brightness 50 karo`\n- `torch jalao`\n- `screen pe kya hai?`"
        } else {
            "I'm currently in **Offline Local Mode** (no Gemini API key configured yet). To unlock full ChatGPT-style answers, writing, coding, and intelligent reasoning, add your key in **Menu → Settings → Gemini API Key**.\n\nRight now I can still run commands directly:\n- `Open Settings, then scroll down and tap Display`\n- `Set brightness to 40%, then turn on flashlight`\n- `What's on my screen?`"
        }
    }

    private fun trySimpleMath(lower: String): String? {
        val m = Regex("""(?:what\s+is\s+|calculate\s+)?(-?\d+(?:\.\d+)?)\s*([+\-*/x])\s*(-?\d+(?:\.\d+)?)\s*\??$""").find(lower.trim())
            ?: return null
        val a = m.groupValues[1].toDoubleOrNull() ?: return null
        val op = m.groupValues[2]
        val b = m.groupValues[3].toDoubleOrNull() ?: return null
        val res = when (op) {
            "+" -> a + b
            "-" -> a - b
            "*", "x" -> a * b
            "/" -> if (b != 0.0) a / b else return "undefined (division by zero)"
            else -> return null
        }
        return if (res % 1.0 == 0.0) res.toLong().toString() else "%.4f".format(res).trimEnd('0').trimEnd('.')
    }
}
