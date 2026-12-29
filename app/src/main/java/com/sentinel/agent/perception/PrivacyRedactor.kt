package com.sentinel.agent.perception

import com.sentinel.agent.core.AgentSettings
import com.sentinel.agent.core.RiskLevel

/**
 * Pure Kotlin privacy and safety policy evaluator for screen content and agent actions.
 */
object PrivacyRedactor {

    private val sensitiveFieldKeywords = listOf(
        "password", "passwd", "passcode", "pin", "cvv", "cvc",
        "otp", "one-time", "verification code", "secret", "seed phrase",
        "recovery phrase", "private key", "routing number", "ssn", "social security",
        "card number", "credit card", "debit card", "bank account"
    )

    private val highRiskActionKeywords = listOf(
        "delete", "remove permanently", "uninstall", "factory reset", "erase",
        "wipe", "format", "transfer", "pay", "checkout", "purchase", "buy now",
        "send money", "confirm payment", "wire", "deactivate account", "close account"
    )

    private val mediumRiskActionKeywords = listOf(
        "send", "submit", "post", "publish", "call", "dial", "reply",
        "lock screen", "power off", "restart", "airplane", "sign out", "log out"
    )

    private val blockedPackageHeuristics = listOf(
        "bank", "wallet", "vault", "authenticator", "password", "keychain", "pay"
    )

    fun isPackageBlocked(packageName: String, userBlockedPackages: Set<String>): Boolean {
        if (packageName.isBlank()) return false
        val lower = packageName.lowercase()
        if (userBlockedPackages.any { lower == it.lowercase() || lower.startsWith("${it.lowercase()}.") }) {
            return true
        }
        return false
    }

    fun isLikelyFinancialOrVaultPackage(packageName: String): Boolean {
        val lower = packageName.lowercase()
        return blockedPackageHeuristics.any { lower.contains(it) }
    }

    fun shouldRedactField(
        isPassword: Boolean,
        viewId: String,
        hintText: String,
        contentDescription: String,
        redactionEnabled: Boolean
    ): Boolean {
        if (!redactionEnabled) return false
        if (isPassword) return true
        val combined = "$viewId $hintText $contentDescription".lowercase()
        return sensitiveFieldKeywords.any { combined.contains(it) }
    }

    fun redactText(value: String): String =
        if (value.isBlank()) "" else "[REDACTED:${value.length}c]"

    fun assessRisk(clause: String, targetText: String? = null): RiskLevel {
        val combined = "$clause ${targetText.orEmpty()}".lowercase()
        if (highRiskActionKeywords.any { combined.contains(it) }) {
            return RiskLevel.HIGH
        }
        if (mediumRiskActionKeywords.any { combined.contains(it) }) {
            return RiskLevel.MEDIUM
        }
        return RiskLevel.LOW
    }

    fun isCriticalPackage(packageName: String, blockedPackages: Set<String> = AgentSettings.DEFAULT_BLOCKED_PACKAGES): Boolean {
        return isPackageBlocked(packageName, blockedPackages)
    }
}
