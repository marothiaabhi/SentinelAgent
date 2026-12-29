package com.sentinel.agent.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sentinel.agent.SentinelApplication
import com.sentinel.agent.control.SystemSettingsController
import com.sentinel.agent.core.AgentRuntimeState
import com.sentinel.agent.core.AgentSettings
import com.sentinel.agent.core.CommandHistoryRecord
import com.sentinel.agent.core.ExecutionLogEntry
import com.sentinel.agent.core.PlannerMode
import com.sentinel.agent.core.SavedWorkflow
import com.sentinel.agent.core.ScreenSnapshot
import com.sentinel.agent.perception.ScreenStateStore
import com.sentinel.agent.service.SentinelAccessibilityService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as SentinelApplication
    private val settingsRepo = app.settingsRepository
    private val database = app.database
    val systemController = app.systemController
    val orchestrator = app.orchestrator

    val settings: StateFlow<AgentSettings> = app.currentSettings
    val runtimeState: StateFlow<AgentRuntimeState> = orchestrator.runtimeState
    val screenSnapshot: StateFlow<ScreenSnapshot> = ScreenStateStore.currentSnapshot
    val serviceConnected: StateFlow<Boolean> = ScreenStateStore.serviceConnected
    val eventCount: StateFlow<Long> = ScreenStateStore.eventCount
    val lastNotification: StateFlow<String> = ScreenStateStore.lastNotificationText
    val recentApps: StateFlow<List<String>> = ScreenStateStore.recentApps

    val history: StateFlow<List<CommandHistoryRecord>> = database.history
    val logs: StateFlow<List<ExecutionLogEntry>> = database.logs
    val workflows: StateFlow<List<SavedWorkflow>> = database.workflows
    val apiKeyPresent: StateFlow<Boolean> = settingsRepo.apiKeyPresent

    private val _permissions = MutableStateFlow(systemController.getPermissionStatus())
    val permissions: StateFlow<SystemSettingsController.PermissionStatus> = _permissions.asStateFlow()

    private val _commandDraft = MutableStateFlow("")
    val commandDraft: StateFlow<String> = _commandDraft.asStateFlow()

    private val _apiTestStatus = MutableStateFlow<String?>(null)
    val apiTestStatus: StateFlow<String?> = _apiTestStatus.asStateFlow()

    private val _isTestingApi = MutableStateFlow(false)
    val isTestingApi: StateFlow<Boolean> = _isTestingApi.asStateFlow()

    fun refreshPermissions() {
        _permissions.value = systemController.getPermissionStatus()
    }

    fun updateCommandDraft(text: String) {
        _commandDraft.value = text
    }

    fun runCommand(goal: String = _commandDraft.value, workflowId: String? = null) {
        if (goal.isBlank()) return
        _commandDraft.value = goal
        orchestrator.executeCommand(goal, workflowId)
    }

    fun previewCommand(goal: String = _commandDraft.value) {
        if (goal.isBlank()) return
        orchestrator.previewPlan(goal)
    }

    fun pauseOrResume() = orchestrator.togglePause()

    fun stopAgent() = orchestrator.stop()

    fun respondConfirmation(approved: Boolean) = orchestrator.respondToConfirmation(approved)

    fun refreshScreenSnapshot() {
        SentinelAccessibilityService.instance?.captureAndPublishSnapshot("MANUAL_REFRESH")
    }

    fun copyPromptContext() {
        val text = screenSnapshot.value.toPromptSummary(90)
        systemController.copyToClipboard(text)
    }

    fun inspectorTapNode(index: Int, label: String?) {
        orchestrator.runQuickInspectorTap(index, label)
    }

    fun saveWorkflow(workflow: SavedWorkflow) {
        viewModelScope.launch { database.saveWorkflow(workflow) }
    }

    fun deleteWorkflow(id: String) {
        viewModelScope.launch { database.deleteWorkflow(id) }
    }

    fun deleteHistoryItem(id: String) {
        viewModelScope.launch { database.deleteHistory(id) }
    }

    fun clearHistory() {
        viewModelScope.launch { database.clearHistory() }
    }

    fun clearLogs() {
        viewModelScope.launch { database.clearLogs() }
    }

    fun getApiKey(): String = settingsRepo.getGeminiApiKey()

    fun saveApiKey(key: String) {
        settingsRepo.setGeminiApiKey(key)
        _apiTestStatus.value = if (key.isBlank()) "API key cleared (Local NLP active)" else "API key encrypted & saved"
    }

    fun testGeminiConnection(keyInput: String) {
        val key = keyInput.trim().ifBlank { settingsRepo.getGeminiApiKey() }
        if (key.isBlank()) {
            _apiTestStatus.value = "Enter a Gemini API key first"
            return
        }
        _isTestingApi.value = true
        _apiTestStatus.value = "Testing connection to ${settings.value.geminiModel}..."
        viewModelScope.launch {
            val result = orchestrator.testGeminiKey(key, settings.value.geminiModel)
            _apiTestStatus.value = result.fold(
                onSuccess = { reply -> "Connected! Model reply: $reply" },
                onFailure = { err -> "Failed: ${err.message}" }
            )
            _isTestingApi.value = false
        }
    }

    fun setMonitoringEnabled(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateMonitoringEnabled(enabled) }
    fun setPlannerMode(mode: PlannerMode) = viewModelScope.launch { settingsRepo.updatePlannerMode(mode) }
    fun setGeminiModel(model: String) = viewModelScope.launch { settingsRepo.updateGeminiModel(model) }
    fun setOverlayEnabled(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateOverlayEnabled(enabled) }
    fun setVisualGestureFeedback(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateVisualGestureFeedback(enabled) }
    fun setConfirmSensitive(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateConfirmSensitive(enabled) }
    fun setPrivacyRedaction(enabled: Boolean) = viewModelScope.launch { settingsRepo.updatePrivacyRedaction(enabled) }
    fun setEventDebounceMs(ms: Long) = viewModelScope.launch { settingsRepo.updateEventDebounceMs(ms) }
    fun setStepDelayMs(ms: Long) = viewModelScope.launch { settingsRepo.updateStepDelayMs(ms) }
    fun setMaxSteps(steps: Int) = viewModelScope.launch { settingsRepo.updateMaxSteps(steps) }
    fun addBlockedPackage(pkg: String) = viewModelScope.launch { settingsRepo.addBlockedPackage(pkg) }
    fun removeBlockedPackage(pkg: String) = viewModelScope.launch { settingsRepo.removeBlockedPackage(pkg) }
}
