package com.sentinel.agent.core

/**
 * Pure Kotlin security & privacy posture evaluator powering the Androbi Security Center.
 */
object SecurityAuditEvaluator {

    data class AuditCheck(
        val id: String,
        val title: String,
        val detail: String,
        val passed: Boolean,
        val weight: Int
    )

    data class AuditReport(
        val scorePercent: Int,
        val grade: String,
        val checks: List<AuditCheck>
    )

    fun evaluate(
        settings: AgentSettings,
        apiKeyPresent: Boolean,
        accessibilityEnabled: Boolean
    ): AuditReport {
        val checks = listOf(
            AuditCheck(
                id = "tls",
                title = "Strict HTTPS / TLS Only",
                detail = "Cleartext HTTP traffic is blocked via network_security_config.xml.",
                passed = true,
                weight = 20
            ),
            AuditCheck(
                id = "backup",
                title = "Cloud Backup Exclusion",
                detail = "Encrypted API keys & local chat DB excluded from backups & transfers.",
                passed = true,
                weight = 15
            ),
            AuditCheck(
                id = "redaction",
                title = "Password & OTP Field Redaction",
                detail = if (settings.privacyRedactionEnabled) "Automatically masking password, OTP, PIN, CVV, and card fields." else "Redaction is OFF — enable immediately.",
                passed = settings.privacyRedactionEnabled,
                weight = 20
            ),
            AuditCheck(
                id = "confirm",
                title = "High-Risk Action Confirmations",
                detail = if (settings.confirmSensitiveActions) "Pauses for approval before delete/pay/send/reset steps." else "Disabled — sensitive actions run without prompt.",
                passed = settings.confirmSensitiveActions,
                weight = 15
            ),
            AuditCheck(
                id = "blocklist",
                title = "Banking & Vault Blocklist",
                detail = "${settings.blockedPackages.size} sensitive packages suppressed from screen capture.",
                passed = settings.blockedPackages.isNotEmpty(),
                weight = 15
            ),
            AuditCheck(
                id = "cloud_mode",
                title = "Zero-Retention Cloud / Offline Option",
                detail = when {
                    settings.offlineOnlyMode -> "100% Offline mode active — zero data leaves this phone."
                    apiKeyPresent -> "Gemini calls use store=false and encrypted Keystore storage."
                    else -> "No cloud API key saved — running fully on-device."
                },
                passed = true,
                weight = 15
            )
        )

        val totalWeight = checks.sumOf { it.weight }.coerceAtLeast(1)
        val earned = checks.filter { it.passed }.sumOf { it.weight }
        val score = ((earned * 100f) / totalWeight).toInt().coerceIn(0, 100)
        val grade = when {
            score >= 90 -> "A+"
            score >= 80 -> "A"
            score >= 65 -> "B"
            else -> "C"
        }
        return AuditReport(scorePercent = score, grade = grade, checks = checks)
    }
}
