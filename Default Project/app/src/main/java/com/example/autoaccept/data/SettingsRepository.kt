package com.example.autoaccept.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// Single DataStore instance bound to the application context.
private val Context.settingsDataStore by preferencesDataStore(name = "autoaccept_settings")

/**
 * Persists and exposes app settings using Jetpack DataStore (Preferences).
 *
 * All reads are exposed as a Flow so the UI and services can observe changes.
 */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val MASTER_ENABLED = booleanPreferencesKey("master_enabled")
        val KEYWORDS = stringPreferencesKey("keywords") // stored as newline-separated values
        val WHITELIST = stringSetPreferencesKey("whitelisted_packages")
        val COOLDOWN_MS = longPreferencesKey("cooldown_ms")
    }

    /** Observe the current settings. Emits whenever any setting changes. */
    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        val keywordsRaw = prefs[Keys.KEYWORDS] ?: AppSettings.DEFAULT_KEYWORD
        val keywords = keywordsRaw
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf(AppSettings.DEFAULT_KEYWORD) }

        AppSettings(
            masterEnabled = prefs[Keys.MASTER_ENABLED] ?: false,
            keywords = keywords,
            whitelistedPackages = prefs[Keys.WHITELIST] ?: emptySet(),
            cooldownMs = prefs[Keys.COOLDOWN_MS] ?: AppSettings.DEFAULT_COOLDOWN_MS
        )
    }

    /** Enable or disable the master switch. */
    suspend fun setMasterEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.MASTER_ENABLED] = enabled }
    }

    /** Save the keyword list (one keyword per line in storage). */
    suspend fun setKeywords(keywords: List<String>) {
        val cleaned = keywords.map { it.trim() }.filter { it.isNotEmpty() }
        val value = cleaned.ifEmpty { listOf(AppSettings.DEFAULT_KEYWORD) }.joinToString("\n")
        context.settingsDataStore.edit { it[Keys.KEYWORDS] = value }
    }

    /** Replace the full whitelist of allowed package names. */
    suspend fun setWhitelistedPackages(packages: Set<String>) {
        context.settingsDataStore.edit { it[Keys.WHITELIST] = packages }
    }

    /** Add a single package to the whitelist. */
    suspend fun addWhitelistedPackage(packageName: String) {
        context.settingsDataStore.edit { prefs ->
            val current = prefs[Keys.WHITELIST] ?: emptySet()
            prefs[Keys.WHITELIST] = current + packageName
        }
    }

    /** Remove a single package from the whitelist. */
    suspend fun removeWhitelistedPackage(packageName: String) {
        context.settingsDataStore.edit { prefs ->
            val current = prefs[Keys.WHITELIST] ?: emptySet()
            prefs[Keys.WHITELIST] = current - packageName
        }
    }

    /** Save the cooldown in milliseconds (clamped to a safe range). */
    suspend fun setCooldownMs(cooldownMs: Long) {
        val clamped = cooldownMs.coerceIn(AppSettings.MIN_COOLDOWN_MS, AppSettings.MAX_COOLDOWN_MS)
        context.settingsDataStore.edit { it[Keys.COOLDOWN_MS] = clamped }
    }
}
