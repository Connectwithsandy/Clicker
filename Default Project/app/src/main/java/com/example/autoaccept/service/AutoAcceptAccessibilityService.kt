package com.example.autoaccept.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.autoaccept.AutoAcceptApplication
import com.example.autoaccept.data.AppSettings
import com.example.autoaccept.data.ClickLogEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Accessibility service that watches the screen for buttons matching the
 * configured keywords (default: "Accept") and clicks them automatically.
 *
 * Safety rules:
 * - Only clicks when the master switch is ON.
 * - Only clicks in whitelisted apps (or all apps if whitelist is empty).
 * - Only clicks nodes whose text/contentDescription EXACTLY matches a keyword
 *   (case-insensitive, trimmed).
 * - NEVER clicks nodes whose text contains blocked words:
 *   Reject, Decline, Cancel, Deny, Ignore.
 * - Enforces a cooldown between clicks to prevent repeated/accidental taps.
 */
class AutoAcceptAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // Latest settings cached for fast access inside onAccessibilityEvent.
    @Volatile
    private var currentSettings: AppSettings = AppSettings()

    // Timestamp of the last successful auto-click (epoch millis).
    @Volatile
    private var lastClickTimeMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.d(TAG, "Accessibility service connected")

        // Configure the service dynamically as well (XML already declares this).
        serviceInfo = serviceInfo?.apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            notificationTimeout = 100
        }

        // Keep a live copy of settings so we don't read DataStore on every event.
        val app = application as AutoAcceptApplication
        serviceScope.launch {
            app.settingsRepository.settingsFlow.collectLatest { settings ->
                currentSettings = settings
            }
        }
        // Ensure logs are loaded (safe to call multiple times).
        serviceScope.launch {
            app.logRepository.load()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        // Only react to the event types we care about.
        val relevantType = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        if (!relevantType) return

        val settings = currentSettings

        // 1) Master switch must be ON.
        if (!settings.masterEnabled) return

        // 2) Enforce cooldown to avoid repeated/accidental taps.
        val now = System.currentTimeMillis()
        if (now - lastClickTimeMs < settings.cooldownMs) return

        // 3) Whitelist check: empty whitelist means "allow all apps".
        val packageName = event.packageName?.toString().orEmpty()
        if (packageName.isEmpty()) return
        if (settings.whitelistedPackages.isNotEmpty() &&
            packageName !in settings.whitelistedPackages
        ) {
            return
        }

        // 4) Scan the active window's node tree for an "Accept" (or configured keyword) button.
        val root = rootInActiveWindow ?: return
        try {
            val match = findMatchingNode(root, settings.keywords)
            if (match != null) {
                val clicked = performClickOnNode(match.node, match.matchedText)
                if (clicked) {
                    lastClickTimeMs = now
                    logClick(packageName, match.matchedText)
                    Log.d(TAG, "Auto-clicked '$match.matchedText' in $packageName")
                }
            }
        } catch (e: Exception) {
            // Never crash the accessibility service; just log and continue.
            Log.w(TAG, "Error while scanning window", e)
        } finally {
            // Recycle the root node to avoid leaking AccessibilityNodeInfo objects.
            try {
                root.recycle()
            } catch (_: Exception) {
                // Ignore recycle errors on newer platform versions.
            }
        }
    }

    override fun onInterrupt() {
        Log.d(TAG, "Accessibility service interrupted")
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
        Log.d(TAG, "Accessibility service destroyed")
    }

    /**
     * Result of a successful keyword match in the node tree.
     */
    private data class MatchResult(
        val node: AccessibilityNodeInfo,
        val matchedText: String
    )

    /**
     * Depth-first search for a node whose text or contentDescription exactly
     * matches any configured keyword (case-insensitive), and that does NOT
     * contain any blocked word.
     *
     * Returns the first match found, or null if none.
     */
    private fun findMatchingNode(
        root: AccessibilityNodeInfo,
        keywords: List<String>
    ): MatchResult? {
        // Check this node first.
        val nodeText = root.text?.toString()?.trim()
        val nodeDesc = root.contentDescription?.toString()?.trim()

        val matchedText = matchKeyword(nodeText, keywords) ?: matchKeyword(nodeDesc, keywords)
        if (matchedText != null) {
            return MatchResult(root, matchedText)
        }

        // Recurse into children.
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            val result = findMatchingNode(child, keywords)
            if (result != null) {
                // Do not recycle 'child' if it is (or contains) the matched node.
                // If the match was found deeper, 'child' is an ancestor of the match
                // but we returned the match node itself; recycle the child wrapper.
                if (result.node != child) {
                    try {
                        child.recycle()
                    } catch (_: Exception) {
                    }
                }
                return result
            } else {
                try {
                    child.recycle()
                } catch (_: Exception) {
                }
            }
        }

        return null
    }

    /**
     * Returns the original text if it exactly matches any keyword (case-insensitive)
     * AND does not contain any blocked word. Otherwise returns null.
     */
    private fun matchKeyword(text: String?, keywords: List<String>): String? {
        if (text.isNullOrBlank()) return null

        val lower = text.lowercase()

        // Safety guard: never match text that contains a blocked word.
        if (AppSettings.BLOCKED_WORDS.any { blocked -> lower.contains(blocked) }) {
            return null
        }

        // Exact (case-insensitive) match against any configured keyword.
        val matched = keywords.any { keyword -> lower == keyword.trim().lowercase() }
        return if (matched) text else null
    }

    /**
     * Walk up the node tree to find the nearest clickable parent (or the node
     * itself if clickable), then perform ACTION_CLICK.
     *
     * @return true if the click action was successfully performed.
     */
    private fun performClickOnNode(node: AccessibilityNodeInfo, matchedText: String): Boolean {
        // If the node itself is clickable, click it directly.
        if (node.isClickable) {
            return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }

        // Otherwise walk up to the nearest clickable parent.
        var parent = node.parent
        var safety = 0
        while (parent != null && safety < MAX_PARENT_DEPTH) {
            if (parent.isClickable) {
                val clicked = parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                try {
                    parent.recycle()
                } catch (_: Exception) {
                }
                return clicked
            }
            val next = parent.parent
            try {
                parent.recycle()
            } catch (_: Exception) {
            }
            parent = next
            safety++
        }

        // No clickable ancestor found. As a last resort, try clicking the node anyway.
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    /**
     * Record the auto-click in the log (async).
     */
    private fun logClick(packageName: String, buttonText: String) {
        val app = application as? AutoAcceptApplication ?: return
        val appName = resolveAppName(packageName)
        val entry = ClickLogEntry(
            timestamp = System.currentTimeMillis(),
            packageName = packageName,
            appName = appName,
            buttonText = buttonText,
            source = "accessibility"
        )
        serviceScope.launch {
            app.logRepository.addLog(entry)
        }
    }

    /**
     * Resolve a human-readable app label for a package name.
     */
    private fun resolveAppName(packageName: String): String {
        return try {
            val pm = applicationContext.packageManager
            val appInfo = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(appInfo).toString()
        } catch (_: Exception) {
            packageName
        }
    }

    companion object {
        private const val TAG = "AutoAcceptA11y"
        private const val MAX_PARENT_DEPTH = 10
    }
}
