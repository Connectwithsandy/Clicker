package com.example.autoaccept.data

/**
 * One recorded auto-click event shown in the Log screen.
 *
 * @property timestamp Epoch millis when the click happened.
 * @property packageName Package name of the app where the click occurred.
 * @property appName Human-readable app label (falls back to package name).
 * @property buttonText The text/contentDescription that matched the keyword.
 * @property source "accessibility" or "notification" to indicate where the click came from.
 */
data class ClickLogEntry(
    val timestamp: Long,
    val packageName: String,
    val appName: String,
    val buttonText: String,
    val source: String
)
