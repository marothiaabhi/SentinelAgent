package com.sentinel.agent

import android.app.Application
import com.sentinel.agent.control.AgentOrchestrator
import com.sentinel.agent.control.GestureController
import com.sentinel.agent.control.SystemSettingsController
import com.sentinel.agent.core.AgentSettings
import com.sentinel.agent.core.ExecutionLogEntry
import com.sentinel.agent.core.LogLevel
import com.sentinel.agent.data.AgentDatabaseHelper
import com.sentinel.agent.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Application container owning long-lived repositories, controllers, and the autonomous orchestrator.
 */
class SentinelApplication : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var database: AgentDatabaseHelper
        private set

    lateinit var currentSettings: StateFlow<AgentSettings>
        private set

    lateinit var systemController: SystemSettingsController
        private set

    lateinit var gestureController: GestureController
        private set

    lateinit var orchestrator: AgentOrchestrator
        private set

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(this)
        database = AgentDatabaseHelper(this)
        currentSettings = settingsRepository.settingsFlow.stateIn(
            scope = appScope,
            started = SharingStarted.Eagerly,
            initialValue = AgentSettings()
        )
        systemController = SystemSettingsController(this)
        gestureController = GestureController()
        orchestrator = AgentOrchestrator(
            context = this,
            settingsRepo = settingsRepository,
            database = database,
            settingsState = currentSettings,
            systemController = systemController,
            gestureController = gestureController
        )

        appScope.launch {
            database.refreshAll()
            logAsync(LogLevel.INFO, "System", "Sentinel Agent initialized")
        }
    }

    fun logAsync(level: LogLevel, tag: String, message: String, packageName: String = "") {
        appScope.launch {
            database.appendLog(
                ExecutionLogEntry(
                    level = level,
                    tag = tag,
                    message = message,
                    packageName = packageName
                )
            )
        }
    }
}
