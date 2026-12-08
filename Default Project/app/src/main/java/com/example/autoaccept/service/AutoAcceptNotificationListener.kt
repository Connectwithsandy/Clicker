package com.example.autoaccept.service

import android.app.PendingIntent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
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
 * Notification listener that watches incoming notifications and triggers an
 * "Accept" action button if the notification exposes one.
 *
 * The user must grant Notification Access in system settings for this to work.
 *
 * Safety rules mirror the accessibility service:
 * - Master switch must be ON.
 * - Package must be whitelisted (or whitelist empty = allow all).
 * - Action title must exactly match a configured keyword (case-insensitive).
 * - Action title must NOT contain blocked words (Reject/Decline/Cancel/Deny/Ignore).
 * - Cooldown is enforced between triggers.
 */
class AutoAcceptNotificationListener : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var currentSettings: AppSettings = AppSettings()

    @Volatile
    private var lastClickTimeMs: Long = 0L

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.d(TAG, "Notification listener connected")

        val app = application as AutoAcceptApplication
        // Observe settings in real time.
        serviceScope.launch {
            app.settingsRepository.settingsFlow.collectLatest { settings ->
                currentSettings = settings
            }
        }
        // Ensure logs are loaded.
        serviceScope.launch {
            app.logRepository.load()
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return

        val settings = currentSettings

        // 1) Master switch must be ON.
        if (!settings.masterEnabled) return

        // 2) Cooldown check.
        val now = System.currentTimeMillis()
        if (now - lastClickTimeMs < settings.cooldownMs) return

        // 3) Whitelist check.
        val packageName = sbn.packageName.orEmpty()
        if (packageName.isEmpty()) return
        if (settings.whitelistedPackages.isNotEmpty() &&
            packageName !in settings.whitelistedPackages
        ) {
            return
        }

        // Ignore our own notifications.
        if (packageName == applicationContext.packageName) return

        // 4) Look for a notification action whose title matches a keyword.
        val actions = sbn.notification?.actions ?: return
        for (action in actions) {
            val title = action.title?.toString()?.trim().orEmpty()
            if (title.isEmpty()) continue

            if (!isAcceptAction(title, settings.keywords)) continue

            // Found a matching "Accept" action: trigger it.
            val triggered = triggerAction(action, sbn)
            if (triggered) {
                lastClickTimeMs = now
                logClick(packageName, title)
                Log.d(TAG, "Triggered notification action '$title' from $packageName")
            }
            // Only trigger one action per notification.
            return
        }
    }

    /**
     * Returns true if the action title exactly matches a keyword (case-insensitive)
     * and does not contain any blocked word.
     */
    private fun isAcceptAction(title: String, keywords: List<String>): Boolean {
        val lower = title.lowercase()

        // Never trigger blocked actions.
        if (AppSettings.BLOCKED_WORDS.any { blocked -> lower.contains(blocked) }) {
            return false
        }

        // Exact match against configured keywords.
        return keywords.any { keyword -> lower == keyword.trim().lowercase() }
    }

    /**
     * Send the notification action's PendingIntent to perform the action.
     */
    private fun triggerAction(action: android.app.Notification.Action, sbn: StatusBarNotification): Boolean {
        return try {
            action.actionIntent?.send()
            // Optionally dismiss the notification after accepting (best-effort).
            try {
                cancelNotification(sbn.key)
            } catch (_: Exception) {
                // Some notifications cannot be dismissed; ignore.
            }
            true
        } catch (e: PendingIntent.CanceledException) {
            Log.w(TAG, "Notification action PendingIntent was canceled", e)
            false
        } catch (e: Exception) {
            Log.w(TAG, "Failed to trigger notification action", e)
            false
        }
    }

    private fun logClick(packageName: String, buttonText: String) {
        val app = application as? AutoAcceptApplication ?: return
        val appName = resolveAppName(packageName)
        val entry = ClickLogEntry(
            timestamp = System.currentTimeMillis(),
            packageName = packageName,
            appName = appName,
            buttonText = buttonText,
            source = "notification"
        )
        serviceScope.launch {
            app.logRepository.addLog(entry)
        }
    }

    private fun resolveAppName(packageName: String): String {
        return try {
            val pm = applicationContext.packageManager
            val appInfo = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(appInfo).toString()
        } catch (_: Exception) {
            packageName
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        // Ask the system to rebind if the listener gets disconnected.
        try {
            requestRebind(android.content.ComponentName(this, AutoAcceptNotificationListener::class.java))
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        private const val TAG = "AutoAcceptNotif"
    }
}
