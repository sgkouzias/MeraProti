package com.dayone.app

import android.app.Application
import android.util.Log
import com.dayone.app.di.AppContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application entry point initializing the manual dependency injection [AppContainer].
 */
class DayOneApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            runCatching {
                val settings = container.backupSettingsStore.getSettings()
                container.backupScheduler.ensureScheduled(settings)
            }.fold(
                onSuccess = {},
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    Log.w(TAG, "Failed to ensure automatic backup schedule on startup", error)
                },
            )
        }
    }

    private companion object {
        private const val TAG = "DayOneApplication"
    }
}
