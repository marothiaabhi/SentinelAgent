package com.sentinel.agent.nlp

import com.sentinel.agent.core.AgentAction
import com.sentinel.agent.core.AgentStep
import com.sentinel.agent.core.ChatMessage
import com.sentinel.agent.core.ChatRole
import com.sentinel.agent.core.GlobalNavAction
import com.sentinel.agent.core.RiskLevel
import com.sentinel.agent.core.ScreenSnapshot
import com.sentinel.agent.core.SwipeDirection
import com.sentinel.agent.core.SystemSettingType
import com.sentinel.agent.perception.PrivacyRedactor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Cloud LLM planner powered by the Gemini Interactions API (`POST /v1/interactions`).
 * Uses `store = false` for screen privacy and structured JSON output schemas.
 */
class GeminiCloudPlanner(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()
) {

    data class ReactDecision(
        val thought: String,
        val action: AgentAction,
        val riskLevel: RiskLevel
    )

    data class ChatTurnResponse(
        val mode: String, // "reply" or "execute_plan" or "react"
        val replyText: String,
        val steps: List<AgentStep> = emptyList()
    )

    /**
     * Unified ChatGPT-style turn: reads multi-turn chat history plus optional live sanitized
     * Android screen context, and decides whether to reply conversationally (in Hindi/Hinglish/English)
     * or execute a multi-step device action plan.
     */
    suspend fun chatOrAct(
        apiKey: String,
        model: String,
        userMessage: String,
        conversationHistory: List<ChatMessage>,
        snapshot: ScreenSnapshot?,
        installedApps: List<AppCatalog.InstalledApp>
    ): Result<ChatTurnResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val appSample = installedApps.take(40).joinToString(", ") { "${it.label} (${it.packageName})" }
            val systemInstruction = """
                You are Androbi, a helpful, sharp, ChatGPT-class AI assistant AND autonomous Android phone agent.
                Always reply in the same language/style the user uses (English, Hindi, or Hinglish).
                Format replies cleanly with Markdown (headings, bullets, bold, code blocks when helpful).

                Decide the response "mode":
                - "reply": For general questions, chatting, writing, coding, explanations, translations, or summarizing/reading the current screen. Put your full helpful response in "reply_text" and leave "steps" empty.
                - "execute_plan": When the user wants you to PERFORM actions on their Android phone (open apps, tap UI, type, scroll, change brightness/volume/ringer/DND/flashlight/settings, screenshot, multi-step chains). Provide a concise confirmation in "reply_text" and concrete executable steps in "steps".
                - "react": For open-ended multi-app goals where you need to observe screens step by step after each action. Put a brief starting message in "reply_text" and leave "steps" empty.

                Allowed action_type values in steps:
                open_app, tap_node, long_press, double_tap, input_text, swipe, scroll_to_find,
                global_nav, set_setting, wait, wait_for_screen, copy_clipboard, confirm_user, complete.
                For global_nav.nav: HOME, BACK, RECENTS, NOTIFICATIONS, QUICK_SETTINGS, POWER_DIALOG, LOCK_SCREEN, TAKE_SCREENSHOT.
                For set_setting.setting: BRIGHTNESS, BRIGHTNESS_MODE, VOLUME_MEDIA, VOLUME_RING, VOLUME_ALARM,
                VOLUME_NOTIFICATION, RINGER_MODE, DND, FLASHLIGHT, AUTO_ROTATE, WIFI_PANEL, INTERNET_PANEL,
                BLUETOOTH_SETTINGS, AIRPLANE_SETTINGS, DISPLAY_SETTINGS, SOUND_SETTINGS, BATTERY_SETTINGS,
                BATTERY_SAVER_SETTINGS, LOCATION_SETTINGS, ACCESSIBILITY_SETTINGS, APP_SETTINGS, SYSTEM_SETTINGS.
                For swipe.direction: UP, DOWN, LEFT, RIGHT (DOWN scrolls down the page).
                Mark destructive, payment, or message-sending steps with risk_level="HIGH".
            """.trimIndent()

            val prompt = buildString {
                if (conversationHistory.isNotEmpty()) {
                    appendLine("CONVERSATION HISTORY:")
                    conversationHistory.takeLast(12).forEach { msg ->
                        val speaker = if (msg.role == ChatRole.USER) "User" else "Assistant"
                        appendLine("$speaker: ${msg.content.take(500)}")
                    }
                    appendLine()
                }
                if (snapshot != null && (snapshot.packageName.isNotBlank() || snapshot.nodes.isNotEmpty())) {
                    appendLine("LIVE PHONE SCREEN CONTEXT (optional — use if relevant to user's message):")
                    appendLine(snapshot.toPromptSummary(70))
                    appendLine()
                }
                if (appSample.isNotBlank()) {
                    appendLine("INSTALLED APPS: $appSample")
                    appendLine()
                }
                appendLine("CURRENT USER MESSAGE:")
                appendLine(userMessage)
            }

            val schema = JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("mode", JSONObject().put("type", "string"))
                    put("reply_text", JSONObject().put("type", "string"))
                    put("steps", JSONObject().apply {
                        put("type", "array")
                        put("items", stepSchemaObject())
                    })
                })
                put("required", JSONArray().put("mode").put("reply_text"))
            }

            val payload = JSONObject().apply {
                put("model", model)
                put("store", false)
                put("system_instruction", systemInstruction)
                put("input", prompt)
                put("response_format", JSONObject().apply {
                    put("type", "text")
                    put("mime_type", "application/json")
                    put("schema", schema)
                })
            }

            val rawJson = executeInteraction(apiKey, payload)
            parseChatTurnJson(rawJson)
        }
    }

    suspend fun testConnection(apiKey: String, model: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().apply {
                    put("model", model)
                    put("store", false)
                    put("input", "Reply with exactly: ANDROBI_OK")
                }
                val text = executeInteraction(apiKey, payload)
                text.trim().ifBlank { "Connected (empty reply)" }
            }
        }

    suspend fun generateMultiStepPlan(
        apiKey: String,
        model: String,
        goal: String,
        snapshot: ScreenSnapshot,
        installedApps: List<AppCatalog.InstalledApp>
    ): Result<List<AgentStep>> = withContext(Dispatchers.IO) {
        runCatching {
            val appList = installedApps.take(45).joinToString(", ") { "${it.label} (${it.packageName})" }
            val systemInstruction = """
                You are Androbi, an autonomous Android UI agent planner.
                Decompose the user's goal into an ordered sequence of concrete executable steps.
                Use ONLY these action types:
                open_app, tap_node, long_press, double_tap, input_text, swipe, scroll_to_find,
                global_nav, set_setting, wait, wait_for_screen, copy_clipboard, confirm_user, complete.
                For global_nav.nav use: HOME, BACK, RECENTS, NOTIFICATIONS, QUICK_SETTINGS, POWER_DIALOG, LOCK_SCREEN, TAKE_SCREENSHOT.
                For set_setting.setting use: BRIGHTNESS, BRIGHTNESS_MODE, VOLUME_MEDIA, VOLUME_RING, VOLUME_ALARM,
                VOLUME_NOTIFICATION, RINGER_MODE, DND, FLASHLIGHT, AUTO_ROTATE, WIFI_PANEL, INTERNET_PANEL,
                BLUETOOTH_SETTINGS, AIRPLANE_SETTINGS, DISPLAY_SETTINGS, SOUND_SETTINGS, BATTERY_SETTINGS,
                BATTERY_SAVER_SETTINGS, LOCATION_SETTINGS, ACCESSIBILITY_SETTINGS, APP_SETTINGS, SYSTEM_SETTINGS.
                For swipe.direction use: UP, DOWN, LEFT, RIGHT (DOWN scrolls down the page).
                Mark destructive, financial, or message-sending steps with risk_level="HIGH".
                Never read or ask for passwords or secrets. Return valid JSON matching the schema.
            """.trimIndent()

            val userPrompt = buildString {
                appendLine("USER GOAL: $goal")
                appendLine()
                appendLine("CURRENT SCREEN:")
                appendLine(snapshot.toPromptSummary(70))
                if (appList.isNotBlank()) {
                    appendLine()
                    appendLine("INSTALLED APPS SAMPLE: $appList")
                }
            }

            val schema = JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("steps", JSONObject().apply {
                        put("type", "array")
                        put("items", stepSchemaObject())
                    })
                })
                put("required", JSONArray().put("steps"))
            }

            val payload = JSONObject().apply {
                put("model", model)
                put("store", false)
                put("system_instruction", systemInstruction)
                put("input", userPrompt)
                put("response_format", JSONObject().apply {
                    put("type", "text")
                    put("mime_type", "application/json")
                    put("schema", schema)
                })
            }

            val rawJson = executeInteraction(apiKey, payload)
            parsePlanJson(rawJson)
        }
    }

    suspend fun decideNextStep(
        apiKey: String,
        model: String,
        goal: String,
        snapshot: ScreenSnapshot,
        history: List<String>,
        installedApps: List<AppCatalog.InstalledApp>
    ): Result<ReactDecision> = withContext(Dispatchers.IO) {
        runCatching {
            val appList = installedApps.take(35).joinToString(", ") { "${it.label}=${it.packageName}" }
            val systemInstruction = """
                You are Androbi, a closed-loop Android autonomous UI agent.
                Examine the current screen hierarchy, the user goal, and prior executed steps.
                Decide the SINGLE best next action to advance the goal, or return "complete" if the goal is satisfied,
                or "fail" if impossible. Prefer node_index or exact visible text from the current screen snapshot.
                If the screen is blocked for privacy or shows sensitive payment/deletion confirmation, use "confirm_user".
                Keep "thought" concise (one sentence).
            """.trimIndent()

            val prompt = buildString {
                appendLine("GOAL: $goal")
                appendLine()
                appendLine("PRIOR ACTIONS (${history.size}):")
                if (history.isEmpty()) {
                    appendLine("(none yet)")
                } else {
                    history.takeLast(10).forEachIndexed { i, h -> appendLine("${i + 1}. $h") }
                }
                appendLine()
                appendLine("LIVE SCREEN:")
                appendLine(snapshot.toPromptSummary(90))
                if (appList.isNotBlank()) {
                    appendLine()
                    appendLine("KNOWN APPS: $appList")
                }
            }

            val schema = JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("thought", JSONObject().put("type", "string"))
                    put("step", stepSchemaObject())
                })
                put("required", JSONArray().put("thought").put("step"))
            }

            val payload = JSONObject().apply {
                put("model", model)
                put("store", false)
                put("system_instruction", systemInstruction)
                put("input", prompt)
                put("response_format", JSONObject().apply {
                    put("type", "text")
                    put("mime_type", "application/json")
                    put("schema", schema)
                })
            }

            val rawJson = executeInteraction(apiKey, payload)
            parseDecisionJson(rawJson)
        }
    }

    private fun executeInteraction(apiKey: String, payload: JSONObject): String {
        val request = Request.Builder()
            .url(INTERACTIONS_ENDPOINT)
            .addHeader("x-goog-api-key", apiKey.trim())
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val errMsg = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message")
                }.getOrNull().orEmpty().ifBlank { body.take(220) }
                throw IllegalStateException("Gemini API HTTP ${response.code}: $errMsg")
            }
            return extractOutputText(body)
        }
    }

    private fun stepSchemaObject(): JSONObject = JSONObject().apply {
        put("type", "object")
        put("properties", JSONObject().apply {
            put("description", JSONObject().put("type", "string"))
            put("action_type", JSONObject().put("type", "string"))
            put("target_text", JSONObject().put("type", "string"))
            put("package_name", JSONObject().put("type", "string"))
            put("view_id", JSONObject().put("type", "string"))
            put("node_index", JSONObject().put("type", "integer"))
            put("input_text", JSONObject().put("type", "string"))
            put("submit", JSONObject().put("type", "boolean"))
            put("direction", JSONObject().put("type", "string"))
            put("setting", JSONObject().put("type", "string"))
            put("setting_value", JSONObject().put("type", "string"))
            put("nav", JSONObject().put("type", "string"))
            put("duration_ms", JSONObject().put("type", "integer"))
            put("risk_level", JSONObject().put("type", "string"))
        })
        put("required", JSONArray().put("action_type").put("description"))
    }

    companion object {
        const val INTERACTIONS_ENDPOINT = "https://generativelanguage.googleapis.com/v1/interactions"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        /**
         * Extracts concatenated text from the trailing `model_output` step(s) in an
         * Interactions API REST JSON response.
         */
        fun extractOutputText(rawResponse: String): String {
            val root = JSONObject(rawResponse)
            val steps = root.optJSONArray("steps") ?: return root.optString("output_text", "")
            val trailingTexts = mutableListOf<String>()
            for (i in steps.length() - 1 downTo 0) {
                val step = steps.optJSONObject(i) ?: continue
                if (step.optString("type") == "model_output") {
                    val content = step.optJSONArray("content") ?: continue
                    val chunk = buildString {
                        for (j in 0 until content.length()) {
                            val item = content.optJSONObject(j) ?: continue
                            if (item.optString("type") == "text") {
                                append(item.optString("text", ""))
                            }
                        }
                    }
                    if (chunk.isNotEmpty()) {
                        trailingTexts.add(0, chunk)
                    }
                } else if (trailingTexts.isNotEmpty()) {
                    break
                }
            }
            return trailingTexts.joinToString("")
        }

        fun parsePlanJson(rawJson: String): List<AgentStep> {
            val cleaned = stripMarkdownFences(rawJson)
            val obj = JSONObject(cleaned)
            val arr = obj.optJSONArray("steps") ?: return emptyList()
            val out = mutableListOf<AgentStep>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val (action, risk) = parseActionObject(item)
                val desc = item.optString("description").ifBlank { action.shortDescription() }
                out.add(
                    AgentStep(
                        id = "gem-${UUID.randomUUID().toString().take(8)}",
                        index = out.size,
                        description = desc,
                        action = action,
                        riskLevel = maxOf(risk, PrivacyRedactor.assessRisk(desc)),
                        rawClause = desc
                    )
                )
            }
            return out
        }

        fun parseChatTurnJson(rawJson: String): ChatTurnResponse {
            val cleaned = stripMarkdownFences(rawJson)
            val obj = JSONObject(cleaned)
            val mode = obj.optString("mode", "reply").lowercase().trim()
            val reply = obj.optString("reply_text", "").trim()
            val arr = obj.optJSONArray("steps")
            val steps = mutableListOf<AgentStep>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val (action, risk) = parseActionObject(item)
                    val desc = item.optString("description").ifBlank { action.shortDescription() }
                    steps.add(
                        AgentStep(
                            id = "gem-${UUID.randomUUID().toString().take(8)}",
                            index = steps.size,
                            description = desc,
                            action = action,
                            riskLevel = maxOf(risk, PrivacyRedactor.assessRisk(desc)),
                            rawClause = desc
                        )
                    )
                }
            }
            return ChatTurnResponse(
                mode = mode,
                replyText = reply.ifBlank { if (steps.isNotEmpty()) "Executing ${steps.size} step(s)..." else "Done." },
                steps = steps
            )
        }

        fun parseDecisionJson(rawJson: String): ReactDecision {
            val cleaned = stripMarkdownFences(rawJson)
            val obj = JSONObject(cleaned)
            val thought = obj.optString("thought", "Executing next action")
            val stepObj = obj.optJSONObject("step") ?: obj
            val (action, risk) = parseActionObject(stepObj)
            return ReactDecision(thought = thought, action = action, riskLevel = risk)
        }

        private fun parseActionObject(item: JSONObject): Pair<AgentAction, RiskLevel> {
            val type = item.optString("action_type").lowercase().trim()
            val targetText = item.optString("target_text").takeIf { it.isNotBlank() }
            val packageName = item.optString("package_name").takeIf { it.isNotBlank() }
            val viewId = item.optString("view_id").takeIf { it.isNotBlank() }
            val nodeIndex = if (item.has("node_index") && !item.isNull("node_index")) item.optInt("node_index") else null
            val inputText = item.optString("input_text", "")
            val submit = item.optBoolean("submit", false)
            val durationMs = item.optLong("duration_ms", 1000L).coerceIn(100L, 30_000L)
            val dir = runCatching { SwipeDirection.valueOf(item.optString("direction", "DOWN").uppercase()) }
                .getOrDefault(SwipeDirection.DOWN)
            val risk = runCatching { RiskLevel.valueOf(item.optString("risk_level", "LOW").uppercase()) }
                .getOrDefault(RiskLevel.LOW)

            val action = when (type) {
                "open_app" -> AgentAction.OpenApp(
                    appQuery = targetText ?: packageName.orEmpty(),
                    packageName = packageName
                )
                "tap_node", "tap", "click" -> AgentAction.TapNode(
                    targetText = targetText,
                    viewId = viewId,
                    nodeIndex = nodeIndex
                )
                "double_tap" -> AgentAction.DoubleTap(targetText = targetText)
                "long_press" -> AgentAction.LongPress(targetText = targetText, durationMs = durationMs.coerceAtLeast(600L))
                "input_text", "type" -> AgentAction.InputText(
                    text = inputText.ifBlank { targetText.orEmpty() },
                    targetHint = if (inputText.isNotBlank()) targetText else null,
                    nodeIndex = nodeIndex,
                    clearFirst = true,
                    submit = submit
                )
                "swipe", "scroll" -> AgentAction.Swipe(direction = dir)
                "scroll_to_find" -> AgentAction.ScrollToFind(
                    targetText = targetText.orEmpty(),
                    direction = dir,
                    maxScrolls = 5,
                    tapWhenFound = true
                )
                "global_nav" -> {
                    val nav = runCatching {
                        GlobalNavAction.valueOf(item.optString("nav", "HOME").uppercase())
                    }.getOrDefault(GlobalNavAction.HOME)
                    AgentAction.GlobalNav(nav)
                }
                "set_setting" -> {
                    val setting = runCatching {
                        SystemSettingType.valueOf(item.optString("setting", "SYSTEM_SETTINGS").uppercase())
                    }.getOrDefault(SystemSettingType.SYSTEM_SETTINGS)
                    AgentAction.SetSetting(setting, item.optString("setting_value", ""))
                }
                "wait" -> AgentAction.Wait(durationMs)
                "wait_for_screen" -> AgentAction.WaitForScreen(expectedText = targetText, expectedPackage = packageName)
                "copy_clipboard" -> AgentAction.CopyClipboard(inputText.ifBlank { targetText.orEmpty() })
                "confirm_user" -> AgentAction.ConfirmWithUser(item.optString("description", "Confirm sensitive action"))
                "complete", "done" -> AgentAction.Complete(item.optString("description", "Goal completed"))
                "fail" -> AgentAction.Fail(item.optString("description", "Unable to complete goal"))
                else -> AgentAction.Fail("Unsupported action_type: $type")
            }
            return action to risk
        }

        private fun stripMarkdownFences(raw: String): String {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("```")) return trimmed
            return trimmed
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        }
    }
}
