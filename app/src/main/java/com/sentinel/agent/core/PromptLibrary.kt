package com.sentinel.agent.core

/**
 * Curated bilingual (English, Hindi & Hinglish) prompt and automation catalog
 * powering the Androbi Discover Studio.
 */
object PromptLibrary {

    data class PromptTemplate(
        val id: String,
        val category: String,
        val title: String,
        val description: String,
        val prompt: String,
        val language: String = "EN/HI"
    )

    val categories: List<String> = listOf(
        "All",
        "Phone Control",
        "Screen AI",
        "Writing",
        "Coding",
        "Daily Routines"
    )

    val templates: List<PromptTemplate> = listOf(
        PromptTemplate(
            id = "p-night",
            category = "Daily Routines",
            title = "Night Wind-Down",
            description = "Dim screen to 15%, enable DND, and turn off flashlight",
            prompt = "set brightness to 15%, then enable do not disturb, then turn off flashlight"
        ),
        PromptTemplate(
            id = "p-focus",
            category = "Daily Routines",
            title = "Study Focus Mode",
            description = "Silence ringer, lower brightness, and return home",
            prompt = "set ringer to silent, then set brightness to 30%, then go home"
        ),
        PromptTemplate(
            id = "p-morning",
            category = "Daily Routines",
            title = "Morning Boost",
            description = "Brighten screen to 75%, media volume 60%, open Chrome",
            prompt = "set brightness to 75%, then set media volume to 60%, then open Chrome"
        ),
        PromptTemplate(
            id = "p-settings-display",
            category = "Phone Control",
            title = "Open Display Options",
            description = "Hinglish chain opening Settings → Display",
            prompt = "Settings kholo, phir neeche scroll karo, phir Display tap karo",
            language = "Hinglish"
        ),
        PromptTemplate(
            id = "p-torch",
            category = "Phone Control",
            title = "Quick Flashlight On",
            description = "Turn on rear camera flashlight instantly",
            prompt = "torch jalao",
            language = "Hinglish"
        ),
        PromptTemplate(
            id = "p-battery",
            category = "Phone Control",
            title = "Battery Saver Chain",
            description = "Dim screen to 20% and open Battery Saver settings",
            prompt = "set brightness to 20%, then open battery saver settings"
        ),
        PromptTemplate(
            id = "p-wifi",
            category = "Phone Control",
            title = "Wi-Fi Panel Check",
            description = "Open native Android Wi-Fi quick panel",
            prompt = "open wifi settings"
        ),
        PromptTemplate(
            id = "p-screen-hi",
            category = "Screen AI",
            title = "Screen Summary (Hindi)",
            description = "Read the active app screen and summarize in Hindi",
            prompt = "screen pe kya dikh raha hai?",
            language = "Hindi"
        ),
        PromptTemplate(
            id = "p-screen-en",
            category = "Screen AI",
            title = "Analyze Active Screen",
            description = "Extract visible buttons, text, and next actions",
            prompt = "What's on my screen?"
        ),
        PromptTemplate(
            id = "p-reply-wa",
            category = "Writing",
            title = "Polite WhatsApp Reply",
            description = "Draft a warm professional reply in Hinglish",
            prompt = "Write a polite, short WhatsApp reply in Hinglish saying I'm in a meeting and will call back in 30 minutes.",
            language = "Hinglish"
        ),
        PromptTemplate(
            id = "p-email",
            category = "Writing",
            title = "Leave Email Draft",
            description = "Clean one-day sick leave email template",
            prompt = "Write a crisp professional email requesting 1 day of sick leave tomorrow."
        ),
        PromptTemplate(
            id = "p-caption",
            category = "Writing",
            title = "Instagram Caption Ideas",
            description = "5 catchy bilingual captions with subtle emojis",
            prompt = "Give me 5 short, stylish Instagram captions mixing Hindi and English."
        ),
        PromptTemplate(
            id = "p-kotlin",
            category = "Coding",
            title = "Kotlin Coroutines Guide",
            description = "Quick explanation with practical code snippet",
            prompt = "Explain Kotlin Coroutines vs Threads in simple words with a short code example."
        ),
        PromptTemplate(
            id = "p-regex",
            category = "Coding",
            title = "Regex Helper",
            description = "Write and explain a phone/email validation regex",
            prompt = "Write a clean regex for Indian mobile numbers and explain each part."
        )
    )

    fun filter(category: String, query: String): List<PromptTemplate> {
        val q = query.trim().lowercase()
        return templates.filter { item ->
            val catMatch = category == "All" || item.category.equals(category, ignoreCase = true)
            val queryMatch = q.isEmpty() ||
                item.title.lowercase().contains(q) ||
                item.description.lowercase().contains(q) ||
                item.prompt.lowercase().contains(q)
            catMatch && queryMatch
        }
    }
}
