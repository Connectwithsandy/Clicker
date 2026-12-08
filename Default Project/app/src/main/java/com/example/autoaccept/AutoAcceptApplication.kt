package com.example.autoaccept

import android.app.Application
import com.example.autoaccept.data.LogRepository
import com.example.autoaccept.data.SettingsRepository

/**
 * Application entry point.
 *
 * Holds singleton repositories so the UI, AccessibilityService, and
 * NotificationListenerService can all share the same settings and log data.
 */
class AutoAcceptApplication : Application() {

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var logRepository: LogRepository
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        settingsRepository = SettingsRepository(applicationContext)
        logRepository = LogRepository(applicationContext)
    }

    companion object {
        /** Global application instance for easy access from services. */
        lateinit var instance: AutoAcceptApplication
            private set
    }
}
