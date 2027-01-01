package com.sentinel.agent

import com.sentinel.agent.core.AgentSettings
import com.sentinel.agent.core.PromptLibrary
import com.sentinel.agent.core.SecurityAuditEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AndrobiV3Test {

    @Test
    fun promptLibraryFiltersByCategoryAndQuery() {
        val all = PromptLibrary.filter("All", "")
        assertTrue(all.size >= 10)

        val coding = PromptLibrary.filter("Coding", "")
        assertTrue(coding.isNotEmpty())
        assertTrue(coding.all { it.category == "Coding" })

        val hinglish = PromptLibrary.filter("All", "torch")
        assertTrue(hinglish.any { it.prompt.contains("torch") })
    }

    @Test
    fun securityAuditScoresPerfectWhenAllGuardrailsEnabled() {
        val report = SecurityAuditEvaluator.evaluate(
            settings = AgentSettings(
                privacyRedactionEnabled = true,
                confirmSensitiveActions = true,
                offlineOnlyMode = true
            ),
            apiKeyPresent = false,
            accessibilityEnabled = true
        )
        assertEquals(100, report.scorePercent)
        assertEquals("A+", report.grade)
        assertTrue(report.checks.all { it.passed })
    }

    @Test
    fun securityAuditDropsScoreWhenRedactionAndConfirmDisabled() {
        val report = SecurityAuditEvaluator.evaluate(
            settings = AgentSettings(
                privacyRedactionEnabled = false,
                confirmSensitiveActions = false,
                blockedPackages = emptySet()
            ),
            apiKeyPresent = true,
            accessibilityEnabled = true
        )
        assertTrue(report.scorePercent <= 55)
        assertEquals("C", report.grade)
    }
}
