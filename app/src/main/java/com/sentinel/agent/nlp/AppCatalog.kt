package com.sentinel.agent.nlp

/**
 * Resolves human app names and aliases to likely Android package names.
 * Combined at runtime with installed launcher apps from PackageManager.
 */
object AppCatalog {

    data class InstalledApp(
        val label: String,
        val packageName: String
    )

    val builtInAliases: Map<String, List<String>> = mapOf(
        "settings" to listOf("com.android.settings"),
        "chrome" to listOf("com.android.chrome", "org.chromium.chrome"),
        "browser" to listOf("com.android.chrome", "org.mozilla.firefox", "com.sec.android.app.sbrowser"),
        "youtube" to listOf("com.google.android.youtube"),
        "maps" to listOf("com.google.android.apps.maps"),
        "google maps" to listOf("com.google.android.apps.maps"),
        "gmail" to listOf("com.google.android.gm"),
        "mail" to listOf("com.google.android.gm", "com.microsoft.office.outlook"),
        "email" to listOf("com.google.android.gm"),
        "messages" to listOf("com.google.android.apps.messaging", "com.samsung.android.messaging"),
        "sms" to listOf("com.google.android.apps.messaging"),
        "phone" to listOf("com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer"),
        "dialer" to listOf("com.google.android.dialer", "com.android.dialer"),
        "contacts" to listOf("com.google.android.contacts", "com.android.contacts"),
        "camera" to listOf("com.google.android.GoogleCamera", "com.android.camera", "com.android.camera2", "com.sec.android.app.camera"),
        "photos" to listOf("com.google.android.apps.photos", "com.sec.android.gallery3d"),
        "gallery" to listOf("com.google.android.apps.photos", "com.sec.android.gallery3d"),
        "clock" to listOf("com.google.android.deskclock", "com.android.deskclock", "com.sec.android.app.clockpackage"),
        "alarm" to listOf("com.google.android.deskclock", "com.android.deskclock"),
        "timer" to listOf("com.google.android.deskclock", "com.android.deskclock"),
        "calendar" to listOf("com.google.android.calendar", "com.android.calendar"),
        "calculator" to listOf("com.google.android.calculator", "com.android.calculator2"),
        "files" to listOf("com.google.android.apps.nbu.files", "com.google.android.documentsui", "com.android.documentsui"),
        "play store" to listOf("com.android.vending"),
        "whatsapp" to listOf("com.whatsapp"),
        "telegram" to listOf("org.telegram.messenger"),
        "signal" to listOf("org.thoughtcrime.securesms"),
        "slack" to listOf("com.Slack"),
        "spotify" to listOf("com.spotify.music"),
        "instagram" to listOf("com.instagram.android"),
        "notes" to listOf("com.google.android.keep", "com.samsung.android.app.notes"),
        "keep" to listOf("com.google.android.keep"),
        "drive" to listOf("com.google.android.apps.docs"),
        "docs" to listOf("com.google.android.apps.docs.editors.docs"),
        "sheets" to listOf("com.google.android.apps.docs.editors.sheets"),
        "meet" to listOf("com.google.android.apps.tachyon"),
        "youtube music" to listOf("com.google.android.apps.youtube.music"),
        "x" to listOf("com.twitter.android"),
        "twitter" to listOf("com.twitter.android"),
        "reddit" to listOf("com.reddit.frontpage"),
        "uber" to listOf("com.ubercab"),
        "netflix" to listOf("com.netflix.mediaclient"),
        "amazon" to listOf("com.amazon.mShop.android.shopping")
    )

    fun resolvePackage(
        query: String,
        installedApps: List<InstalledApp> = emptyList()
    ): String? {
        val cleaned = query.trim()
            .removeSurrounding("\"")
            .removeSurrounding("'")
            .lowercase()
        if (cleaned.isBlank()) return null

        // Already a package name?
        if (cleaned.contains('.') && !cleaned.contains(' ')) {
            return cleaned
        }

        // 1. Exact installed app label match
        installedApps.firstOrNull { it.label.lowercase() == cleaned }?.let { return it.packageName }

        // 2. Alias lookup checked against installed apps
        val aliasCandidates = builtInAliases[cleaned].orEmpty()
        if (installedApps.isNotEmpty() && aliasCandidates.isNotEmpty()) {
            val installedSet = installedApps.map { it.packageName }.toSet()
            aliasCandidates.firstOrNull { it in installedSet }?.let { return it }
        }

        // 3. Partial installed app label match
        installedApps.firstOrNull { it.label.lowercase().startsWith(cleaned) }?.let { return it.packageName }
        installedApps.firstOrNull { it.label.lowercase().contains(cleaned) }?.let { return it.packageName }

        // 4. Token overlap against installed apps
        val bestInstalled = installedApps
            .map { app -> app to NodeMatcher.tokenOverlapScore(cleaned, app.label.lowercase()) }
            .filter { it.second >= 100 }
            .maxByOrNull { it.second }
        if (bestInstalled != null) return bestInstalled.first.packageName

        // 5. Fallback to first built-in alias candidate
        return aliasCandidates.firstOrNull()
    }
}
