package com.sentinel.agent

import com.sentinel.agent.core.RectBounds
import com.sentinel.agent.core.RiskLevel
import com.sentinel.agent.core.ScreenSnapshot
import com.sentinel.agent.core.UiNodeSnapshot
import com.sentinel.agent.nlp.GeminiCloudPlanner
import com.sentinel.agent.perception.PrivacyRedactor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyAndGeminiTest {

    @Test
    fun redactsPasswordAndOtpFields() {
        assertTrue(PrivacyRedactor.shouldRedactField(true, "input", "", "", true))
        assertTrue(PrivacyRedactor.shouldRedactField(false, "com.app:id/otp_code", "", "", true))
        assertTrue(PrivacyRedactor.shouldRedactField(false, "field", "Enter CVV", "", true))
        assertFalse(PrivacyRedactor.shouldRedactField(false, "com.app:id/search", "Search", "", true))
        assertFalse(PrivacyRedactor.shouldRedactField(true, "pwd", "", "", false))
    }

    @Test
    fun blocksConfiguredPackagesAndSubpackages() {
        val blocked = setOf("com.example.vault")
        assertTrue(PrivacyRedactor.isPackageBlocked("com.example.vault", blocked))
        assertTrue(PrivacyRedactor.isPackageBlocked("com.example.vault.pro", blocked))
        assertFalse(PrivacyRedactor.isPackageBlocked("com.android.settings", blocked))
    }

    @Test
    fun promptSummarySuppressesBlockedAppTree() {
        val snap = ScreenSnapshot(
            packageName = "com.example.bank",
            isBlockedPackage = true,
            nodes = listOf(
                UiNodeSnapshot(0, "com.example.bank", text = "Balance \$99999", bounds = RectBounds(0, 0, 100, 50))
            )
        )
        val summary = snap.toPromptSummary()
        assertTrue(summary.contains("PRIVACY BLOCKED"))
        assertFalse(summary.contains("99999"))
    }

    @Test
    fun extractsTextFromGeminiInteractionsSteps() {
        val apiResponse = """
            {
              "id": "int_123",
              "status": "completed",
              "steps": [
                { "type": "thought", "summary": "Planning" },
                {
                  "type": "model_output",
                  "content": [
                    { "type": "text", "text": "{\"steps\":[{\"action_type\":\"open_app\",\"description\":\"Open Settings\",\"target_text\":\"Settings\",\"package_name\":\"com.android.settings\"}]}" }
                  ]
                }
              ]
            }
        """.trimIndent()

        val text = GeminiCloudPlanner.extractOutputText(apiResponse)
        val plan = GeminiCloudPlanner.parsePlanJson(text)
        assertEquals(1, plan.size)
        assertEquals("Open Settings", plan[0].description)
        assertEquals(RiskLevel.LOW, plan[0].riskLevel)
    }

    @Test
    fun parsesReactDecisionWithHighRiskFlag() {
        val json = """
            ```json
            {
              "thought": "Need user approval before deleting data",
              "step": {
                "action_type": "confirm_user",
                "description": "Confirm permanent deletion",
                "risk_level": "HIGH"
              }
            }
            ```
        """.trimIndent()
        val decision = GeminiCloudPlanner.parseDecisionJson(json)
        assertEquals("Need user approval before deleting data", decision.thought)
        assertEquals(RiskLevel.HIGH, decision.riskLevel)
    }
}
