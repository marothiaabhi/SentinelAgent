package com.sentinel.agent

import com.sentinel.agent.core.AgentAction
import com.sentinel.agent.core.GlobalNavAction
import com.sentinel.agent.core.RiskLevel
import com.sentinel.agent.core.SwipeDirection
import com.sentinel.agent.core.SystemSettingType
import com.sentinel.agent.nlp.AppCatalog
import com.sentinel.agent.nlp.LocalCommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalCommandParserTest {

    private val parser = LocalCommandParser()
    private val sampleApps = listOf(
        AppCatalog.InstalledApp("Settings", "com.android.settings"),
        AppCatalog.InstalledApp("Chrome", "com.android.chrome"),
        AppCatalog.InstalledApp("YouTube", "com.google.android.youtube"),
        AppCatalog.InstalledApp("My Custom Notes", "com.acme.notes")
    )

    @Test
    fun parsesMultiStepCrossAppChain() {
        val steps = parser.parseCommandChain(
            "Open Settings, then scroll down, then tap Display, and then set brightness to 40%",
            sampleApps
        )
        assertEquals(4, steps.size)
        assertTrue(steps[0].action is AgentAction.OpenApp)
        assertEquals("com.android.settings", (steps[0].action as AgentAction.OpenApp).packageName)
        assertEquals(AgentAction.Swipe(SwipeDirection.DOWN), steps[1].action)
        assertEquals("Display", (steps[2].action as AgentAction.TapNode).targetText)
        assertEquals(AgentAction.SetSetting(SystemSettingType.BRIGHTNESS, "40"), steps[3].action)
    }

    @Test
    fun preservesQuotedDelimiters() {
        val clauses = parser.splitIntoClauses("type \"hello then world\" into Message, then tap Send")
        assertEquals(2, clauses.size)
        assertEquals("type \"hello then world\" into Message", clauses[0])
        assertEquals("tap Send", clauses[1])
    }

    @Test
    fun parsesNumberedListChain() {
        val input = """
            1. open chrome
            2. search for android accessibility
            3. wait 2 seconds
            4. take a screenshot
        """.trimIndent()
        val steps = parser.parseCommandChain(input, sampleApps)
        assertEquals(4, steps.size)
        assertEquals("com.android.chrome", (steps[0].action as AgentAction.OpenApp).packageName)
        val search = steps[1].action as AgentAction.InputText
        assertEquals("android accessibility", search.text)
        assertTrue(search.submit)
        assertEquals(AgentAction.Wait(2000L), steps[2].action)
        assertEquals(AgentAction.GlobalNav(GlobalNavAction.TAKE_SCREENSHOT), steps[3].action)
    }

    @Test
    fun parsesDeviceSettingsCommands() {
        assertEquals(
            AgentAction.SetSetting(SystemSettingType.FLASHLIGHT, "on"),
            parser.parseCommandChain("turn on flashlight").single().action
        )
        assertEquals(
            AgentAction.SetSetting(SystemSettingType.RINGER_MODE, "silent"),
            parser.parseCommandChain("set ringer to silent").single().action
        )
        assertEquals(
            AgentAction.SetSetting(SystemSettingType.VOLUME_MEDIA, "65"),
            parser.parseCommandChain("set media volume to 65%").single().action
        )
        assertEquals(
            AgentAction.SetSetting(SystemSettingType.DND, "on"),
            parser.parseCommandChain("enable do not disturb").single().action
        )
        assertEquals(
            AgentAction.SetSetting(SystemSettingType.AUTO_ROTATE, "off"),
            parser.parseCommandChain("turn off auto rotate").single().action
        )
    }

    @Test
    fun parsesScrollToFindAndTap() {
        val step = parser.parseCommandChain("scroll down to find Battery Saver and tap it").single()
        val action = step.action as AgentAction.ScrollToFind
        assertEquals("Battery Saver", action.targetText)
        assertEquals(SwipeDirection.DOWN, action.direction)
        assertTrue(action.tapWhenFound)
    }

    @Test
    fun substitutesClipboardPlaceholder() {
        val step = parser.parseCommandChain("type \"{{clipboard}}\"", clipboardText = "Sentinel123").single()
        assertEquals("Sentinel123", (step.action as AgentAction.InputText).text)
    }

    @Test
    fun tagsHighAndMediumRiskActions() {
        val deleteStep = parser.parseCommandChain("tap Delete Account").single()
        assertEquals(RiskLevel.HIGH, deleteStep.riskLevel)

        val payStep = parser.parseCommandChain("tap Confirm Payment").single()
        assertEquals(RiskLevel.HIGH, payStep.riskLevel)

        val lockStep = parser.parseCommandChain("lock screen").single()
        assertEquals(RiskLevel.MEDIUM, lockStep.riskLevel)

        val safeStep = parser.parseCommandChain("go home").single()
        assertEquals(RiskLevel.LOW, safeStep.riskLevel)
    }

    @Test
    fun resolvesCustomInstalledAppByFuzzyMatch() {
        val step = parser.parseCommandChain("launch Custom Notes", sampleApps).single()
        val open = step.action as AgentAction.OpenApp
        assertEquals("com.acme.notes", open.packageName)
    }

    @Test
    fun parsesCoordinateAndIndexTaps() {
        val coord = parser.parseCommandChain("tap at 540, 1280").single().action as AgentAction.TapNode
        assertEquals(540f, coord.x)
        assertEquals(1280f, coord.y)

        val idx = parser.parseCommandChain("tap [7]").single().action as AgentAction.TapNode
        assertEquals(7, idx.nodeIndex)
    }
}
