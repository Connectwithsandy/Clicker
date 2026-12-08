package com.example.autoaccept.data

/**
 * Immutable snapshot of all user-configurable settings.
 *
 * @property masterEnabled Master ON/OFF switch. When false, no auto-clicks happen.
 * @property keywords List of button labels to click (case-insensitive exact match).
 * @property whitelistedPackages Package names allowed for auto-click. Empty = allow all apps.
 * @property cooldownMs Minimum time between auto-clicks to prevent repeated taps.
 */
data class AppSettings(
    val masterEnabled: Boolean = false,
    val keywords: List<String> = listOf(DEFAULT_KEYWORD),
    val whitelistedPackages: Set<String> = emptySet(),
    val cooldownMs: Long = DEFAULT_COOLDOWN_MS
) {
    companion object {
        const val DEFAULT_KEYWORD = "Accept"
        const val DEFAULT_COOLDOWN_MS = 1000L
        const val MIN_COOLDOWN_MS = 0L
        const val MAX_COOLDOWN_MS = 10_000L

        /**
         * Words that must NEVER be clicked, even if they appear near a keyword.
         * Checked as a containment match (case-insensitive).
         */
        val BLOCKED_WORDS = listOf("reject", "decline", "cancel", "deny", "ignore")
    }
}
