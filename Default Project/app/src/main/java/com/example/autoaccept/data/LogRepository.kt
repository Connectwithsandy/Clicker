package com.example.autoaccept.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persists the last [MAX_ENTRIES] auto-click events to a small JSON file.
 *
 * This is intentionally simple (no Room dependency). The file lives in app
 * internal storage and is private to the app.
 */
class LogRepository(private val context: Context) {

    private val mutex = Mutex()
    private val logFile: File get() = File(context.filesDir, FILE_NAME)

    private val _logs = MutableStateFlow<List<ClickLogEntry>>(emptyList())
    /** Observe the current log list (newest first). */
    val logs: StateFlow<List<ClickLogEntry>> = _logs.asStateFlow()

    /**
     * Load logs from disk into memory. Call once at startup (Application/UI init).
     */
    suspend fun load() {
        val loaded = withContext(Dispatchers.IO) { readFromDisk() }
        _logs.value = loaded
    }

    /**
     * Append a new log entry and persist. Keeps only the newest [MAX_ENTRIES].
     */
    suspend fun addLog(entry: ClickLogEntry) {
        mutex.withLock {
            val updated = (listOf(entry) + _logs.value).take(MAX_ENTRIES)
            _logs.value = updated
            withContext(Dispatchers.IO) { writeToDisk(updated) }
        }
    }

    /** Clear all logs. */
    suspend fun clear() {
        mutex.withLock {
            _logs.value = emptyList()
            withContext(Dispatchers.IO) {
                if (logFile.exists()) logFile.delete()
            }
        }
    }

    private fun readFromDisk(): List<ClickLogEntry> {
        if (!logFile.exists()) return emptyList()
        return try {
            val text = logFile.readText()
            val array = JSONArray(text)
            val result = mutableListOf<ClickLogEntry>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                result.add(
                    ClickLogEntry(
                        timestamp = obj.optLong("timestamp", 0L),
                        packageName = obj.optString("packageName", ""),
                        appName = obj.optString("appName", ""),
                        buttonText = obj.optString("buttonText", ""),
                        source = obj.optString("source", "accessibility")
                    )
                )
            }
            result.take(MAX_ENTRIES)
        } catch (_: Exception) {
            // Corrupt or unreadable file: start fresh rather than crashing.
            emptyList()
        }
    }

    private fun writeToDisk(entries: List<ClickLogEntry>) {
        try {
            val array = JSONArray()
            entries.forEach { entry ->
                val obj = JSONObject().apply {
                    put("timestamp", entry.timestamp)
                    put("packageName", entry.packageName)
                    put("appName", entry.appName)
                    put("buttonText", entry.buttonText)
                    put("source", entry.source)
                }
                array.put(obj)
            }
            logFile.writeText(array.toString())
        } catch (_: Exception) {
            // Best-effort persistence; ignore write failures.
        }
    }

    companion object {
        private const val FILE_NAME = "click_logs.json"
        const val MAX_ENTRIES = 50
    }
}
