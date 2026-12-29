package com.sentinel.agent.nlp

import com.sentinel.agent.core.UiNodeSnapshot

/**
 * Pure Kotlin semantic matcher that locates the best UI node for a natural-language
 * query, content description, view ID, or node index.
 */
object NodeMatcher {

    data class MatchResult(
        val node: UiNodeSnapshot,
        val score: Int,
        val reason: String
    )

    fun findBestNode(
        nodes: List<UiNodeSnapshot>,
        targetText: String? = null,
        contentDesc: String? = null,
        viewId: String? = null,
        nodeIndex: Int? = null,
        requireEditable: Boolean = false
    ): MatchResult? {
        if (nodes.isEmpty()) return null

        // 1. Direct index match
        if (nodeIndex != null) {
            nodes.firstOrNull { it.index == nodeIndex }?.let {
                return MatchResult(it, 1000, "exact index [$nodeIndex]")
            }
        }

        val candidates = if (requireEditable) {
            nodes.filter { it.isEditable }.ifEmpty { nodes }
        } else {
            nodes
        }

        val normalizedViewId = viewId?.trim()?.lowercase().orEmpty()
        val normalizedText = targetText?.trim()?.lowercase().orEmpty()
        val normalizedDesc = contentDesc?.trim()?.lowercase().orEmpty()

        var best: MatchResult? = null

        for (node in candidates) {
            if (!node.isEnabled && !requireEditable) continue
            var score = 0
            var reason = ""

            val nText = node.text.trim().lowercase()
            val nDesc = node.contentDescription.trim().lowercase()
            val nHint = node.hintText.trim().lowercase()
            val nId = node.viewId.lowercase()
            val nShortId = node.shortViewId.lowercase()

            if (normalizedViewId.isNotEmpty()) {
                when {
                    nId == normalizedViewId || nShortId == normalizedViewId -> {
                        score += 500
                        reason = "exact viewId"
                    }
                    nId.contains(normalizedViewId) -> {
                        score += 260
                        reason = "partial viewId"
                    }
                }
            }

            if (normalizedDesc.isNotEmpty()) {
                when {
                    nDesc == normalizedDesc -> {
                        score += 420
                        reason = "exact contentDesc"
                    }
                    nDesc.contains(normalizedDesc) -> {
                        score += 240
                        reason = "partial contentDesc"
                    }
                }
            }

            if (normalizedText.isNotEmpty()) {
                when {
                    nText == normalizedText -> {
                        score += 450
                        reason = "exact text"
                    }
                    nDesc == normalizedText -> {
                        score += 430
                        reason = "exact contentDesc"
                    }
                    nHint == normalizedText -> {
                        score += 360
                        reason = "exact hint"
                    }
                    nText.startsWith(normalizedText) -> {
                        score += 300
                        reason = "text prefix"
                    }
                    nDesc.startsWith(normalizedText) -> {
                        score += 280
                        reason = "desc prefix"
                    }
                    nText.contains(normalizedText) -> {
                        score += 220
                        reason = "text substring"
                    }
                    nDesc.contains(normalizedText) -> {
                        score += 200
                        reason = "desc substring"
                    }
                    nHint.contains(normalizedText) -> {
                        score += 180
                        reason = "hint substring"
                    }
                    nShortId.contains(normalizedText.replace(" ", "_")) -> {
                        score += 150
                        reason = "viewId token"
                    }
                    else -> {
                        val overlap = tokenOverlapScore(normalizedText, "$nText $nDesc $nHint $nShortId")
                        if (overlap >= 60) {
                            score += overlap
                            reason = "fuzzy token overlap ($overlap)"
                        }
                    }
                }
            }

            // Slight preference for interactive/actionable controls when scores tie.
            if (score > 0) {
                if (requireEditable && node.isEditable) score += 80
                if (!requireEditable && node.isClickable) score += 25
                if (!requireEditable && node.isCheckable) score += 15
                if (node.isFocused && requireEditable) score += 30

                // Shorter exact-ish matches usually beat huge paragraph containers.
                val labelLen = (node.text.length + node.contentDescription.length).coerceAtMost(200)
                score -= (labelLen / 20)

                if (best == null || score > best.score) {
                    best = MatchResult(node, score, reason)
                }
            }
        }

        // Fallback for editable targeting when no hint was given: return focused or first editable.
        if (best == null && requireEditable && normalizedText.isEmpty() && normalizedViewId.isEmpty()) {
            val editable = candidates.firstOrNull { it.isFocused && it.isEditable }
                ?: candidates.firstOrNull { it.isEditable }
            if (editable != null) {
                return MatchResult(editable, 100, "active editable fallback")
            }
        }

        return best
    }

    fun tokenOverlapScore(query: String, candidate: String): Int {
        val qTokens = query.split(Regex("[^a-z0-9]+")).filter { it.length >= 2 }.toSet()
        if (qTokens.isEmpty()) return 0
        val cTokens = candidate.split(Regex("[^a-z0-9]+")).filter { it.length >= 2 }.toSet()
        if (cTokens.isEmpty()) return 0

        val hits = qTokens.count { qt -> cTokens.any { ct -> ct == qt || ct.startsWith(qt) || qt.startsWith(ct) } }
        return ((hits.toFloat() / qTokens.size.toFloat()) * 160f).toInt()
    }
}
