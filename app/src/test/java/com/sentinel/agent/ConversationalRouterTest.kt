package com.sentinel.agent

import com.sentinel.agent.core.AgentAction
import com.sentinel.agent.core.GlobalNavAction
import com.sentinel.agent.core.RectBounds
import com.sentinel.agent.core.ScreenSnapshot
import com.sentinel.agent.core.SystemSettingType
import com.sentinel.agent.core.UiNodeSnapshot
import com.sentinel.agent.nlp.ConversationalRouter
import com.sentinel.agent.nlp.GeminiCloudPlanner
import com.sentinel.agent.nlp.LocalCommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationalRouterTest {

    private val parser = LocalCommandParser()

    @Test
    fun classifiesChatScreenQaAndAutomation() {
        assertEquals(
            ConversationalRouter.IntentMode.CHAT,
            ConversationalRouter.classifyIntent("Namaste! Kaise ho?")
        )
        assertEquals(
            ConversationalRouter.IntentMode.CHAT,
            ConversationalRouter.classifyIntent("Explain quantum computing in simple Hindi")
        )
        assertEquals(
            ConversationalRouter.IntentMode.SCREEN_QA,
            ConversationalRouter.classifyIntent("What's on my screen?")
        )
        assertEquals(
            ConversationalRouter.IntentMode.SCREEN_QA,
            ConversationalRouter.classifyIntent("screen pe kya dikh raha hai")
        )
        assertEquals(
            ConversationalRouter.IntentMode.AUTOMATION,
            ConversationalRouter.classifyIntent("Settings kholo, phir torch jalao")
        )
    }

    @Test
    fun normalizesHinglishChainsIntoExecutableSteps() {
        val normalized = ConversationalRouter.normalizeHinglishCommand(
            "settings kholo, phir brightness 50 karo, phir screenshot lo"
        )
        val steps = parser.parseCommandChain(normalized)
        assertEquals(3, steps.size)
        assertTrue(steps[0].action is AgentAction.OpenApp)
        assertEquals(AgentAction.SetSetting(SystemSettingType.BRIGHTNESS, "50"), steps[1].action)
        assertEquals(AgentAction.GlobalNav(GlobalNavAction.TAKE_SCREENSHOT), steps[2].action)
    }

    @Test
    fun buildsOfflineHindiScreenSummary() {
        val snap = ScreenSnapshot(
            packageName = "com.android.settings",
            nodes = listOf(
                UiNodeSnapshot(0, "com.android.settings", text = "Display", isClickable = true, bounds = RectBounds(0, 0, 200, 80)),
                UiNodeSnapshot(1, "com.android.settings", text = "Battery", isClickable = true, bounds = RectBounds(0, 80, 200, 160))
            )
        )
        val summary = ConversationalRouter.buildOfflineScreenSummary(snap, preferHindi = true)
        assertTrue(summary.contains("settings"))
        assertTrue(summary.contains("Display"))
        assertTrue(summary.contains("Battery"))
    }

    @Test
    fun computesSimpleMathAndAndrobiBranding() {
        assertTrue(ConversationalRouter.buildOfflineChatReply("12 * 8").contains("96"))
        assertTrue(ConversationalRouter.buildOfflineChatReply("Namaste").contains("Androbi"))
    }

    @Test
    fun parsesGeminiChatTurnExecutePlan() {
        val json = """
            {
              "mode": "execute_plan",
              "reply_text": "Brightness 35% kar raha hoon.",
              "steps": [
                {
                  "action_type": "set_setting",
                  "description": "Set brightness to 35%",
                  "setting": "BRIGHTNESS",
                  "setting_value": "35"
                }
              ]
            }
        """.trimIndent()
        val turn = GeminiCloudPlanner.parseChatTurnJson(json)
        assertEquals("execute_plan", turn.mode)
        assertEquals("Brightness 35% kar raha hoon.", turn.replyText)
        assertEquals(1, turn.steps.size)
        assertEquals(AgentAction.SetSetting(SystemSettingType.BRIGHTNESS, "35"), turn.steps[0].action)
    }
}
