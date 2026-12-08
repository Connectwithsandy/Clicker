package com.example.autoaccept.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.autoaccept.AutoAcceptApplication
import com.example.autoaccept.KeepAliveService
import com.example.autoaccept.data.AppSettings
import com.example.autoaccept.data.ClickLogEntry
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * ViewModel shared by the app screens.
 *
 * Exposes settings and logs as StateFlows and provides actions the UI can call.
 */
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AutoAcceptApplication
    private val settingsRepo = app.settingsRepository
    private val logRepo = app.logRepository

    /** Current settings (observed from DataStore). */
    val settings: StateFlow<AppSettings> = settingsRepo.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppSettings()
    )

    /** Recent auto-click logs (newest first). */
    val logs: StateFlow<List<ClickLogEntry>> = logRepo.logs

    init {
        // Load persisted logs into memory when the ViewModel is created.
        viewModelScope.launch {
            logRepo.load()
        }
    }

    /** Toggle the master ON/OFF switch and start/stop the keep-alive service. */
    fun setMasterEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setMasterEnabled(enabled)
        }
        // Start or stop the foreground keep-alive service to match the switch.
        val context = getApplication<Application>()
        if (enabled) {
            KeepAliveService.start(context)
        } else {
            KeepAliveService.stop(context)
        }
    }

    /** Save a new keyword list (one per line from the UI). */
    fun saveKeywords(raw: String) {
        val keywords = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
        viewModelScope.launch {
            settingsRepo.setKeywords(keywords)
        }
    }

    /** Save the cooldown in milliseconds. */
    fun saveCooldownMs(cooldownMs: Long) {
        viewModelScope.launch {
            settingsRepo.setCooldownMs(cooldownMs)
        }
    }

    /** Add a package to the whitelist. */
    fun addWhitelistPackage(packageName: String) {
        val trimmed = packageName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            settingsRepo.addWhitelistedPackage(trimmed)
        }
    }

    /** Remove a package from the whitelist. */
    fun removeWhitelistPackage(packageName: String) {
        viewModelScope.launch {
            settingsRepo.removeWhitelistedPackage(packageName)
        }
    }

    /** Clear the click log. */
    fun clearLogs() {
        viewModelScope.launch {
            logRepo.clear()
        }
    }
}
