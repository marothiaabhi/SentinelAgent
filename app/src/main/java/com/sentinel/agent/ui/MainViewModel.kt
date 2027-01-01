package com.sentinel.agent.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sentinel.agent.SentinelApplication
import com.sentinel.agent.control.SystemSettingsController
import com.sentinel.agent.control.VoiceAssistantController
import com.sentinel.agent.core.AgentRuntimeState
import com.sentinel.agent.core.AgentSettings
import com.sentinel.agent.core.ChatMessage
import com.sentinel.agent.core.ChatRole
import com.sentinel.agent.core.ChatThread
import com.sentinel.agent.core.CommandHistoryRecord
import com.sentinel.agent.core.ExecutionLogEntry
import com.sentinel.agent.core.PlannerMode
import com.sentinel.agent.core.SavedWorkflow
import com.sentinel.agent.core.ScreenSnapshot
import com.sentinel.agent.nlp.ConversationalRouter
import com.sentinel.agent.perception.ScreenStateStore
import com.sentinel.agent.service.SentinelAccessibilityService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as SentinelApplication
    private val settingsRepo = app.settingsRepository
    private val database = app.database
    val systemController = app.systemController
    val orchestrator = app.orchestrator
    val voiceController = VoiceAssistantController(application)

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
    val chatThreads: StateFlow<List<ChatThread>> = database.chatThreads

    val isListening: StateFlow<Boolean> = voiceController.isListening
    val voicePartialText: StateFlow<String> = voiceController.partialText
    val voiceError: StateFlow<String?> = voiceController.voiceError
    val speakingMessageId: StateFlow<String?> = voiceController.speakingMessageId

    private val _permissions = MutableStateFlow(systemController.getPermissionStatus())
    val permissions: StateFlow<SystemSettingsController.PermissionStatus> = _permissions.asStateFlow()

    private val _commandDraft = MutableStateFlow("")
    val commandDraft: StateFlow<String> = _commandDraft.asStateFlow()

    private val _activeThreadId = MutableStateFlow<String?>(null)
    val activeThreadId: StateFlow<String?> = _activeThreadId.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _includeScreenContext = MutableStateFlow(true)
    val includeScreenContext: StateFlow<Boolean> = _includeScreenContext.asStateFlow()

    private val _isGeneratingChat = MutableStateFlow(false)
    val isGeneratingChat: StateFlow<Boolean> = _isGeneratingChat.asStateFlow()

    private val _apiTestStatus = MutableStateFlow<String?>(null)
    val apiTestStatus: StateFlow<String?> = _apiTestStatus.asStateFlow()

    private val _isTestingApi = MutableStateFlow(false)
    val isTestingApi: StateFlow<Boolean> = _isTestingApi.asStateFlow()

    private var activeChatRunMessageId: String? = null

    init {
        // Mirror live orchestrator step updates into the active assistant chat message bubble!
        viewModelScope.launch {
            orchestrator.runtimeState.collectLatest { state ->
                val targetId = activeChatRunMessageId ?: return@collectLatest
                if (state.steps.isNotEmpty()) {
                    _messages.update { list ->
                        list.map { msg ->
                            if (msg.id == targetId) {
                                msg.copy(
                                    steps = state.steps,
                                    isStreaming = state.isBusy
                                )
                            } else msg
                        }
                    }
                    if (!state.isBusy) {
                        val completed = _messages.value.firstOrNull { it.id == targetId }
                        if (completed != null) {
                            database.upsertChatMessage(completed.copy(isStreaming = false))
                        }
                        activeChatRunMessageId = null
                    }
                }
            }
        }

        // Load most recent chat thread automatically if one exists.
        viewModelScope.launch {
            database.refreshAll()
            val latest = database.chatThreads.value.firstOrNull()
            if (latest != null && _activeThreadId.value == null) {
                _activeThreadId.value = latest.id
                _messages.value = database.loadChatMessages(latest.id)
            }
        }
    }

    fun refreshPermissions() {
        _permissions.value = systemController.getPermissionStatus()
    }

    fun updateCommandDraft(text: String) {
        _commandDraft.value = text
    }

    fun toggleScreenContext() {
        _includeScreenContext.value = !_includeScreenContext.value
    }

    fun startNewChat() {
        voiceController.stopSpeaking()
        _activeThreadId.value = null
        _messages.value = emptyList()
        activeChatRunMessageId = null
    }

    fun selectChatThread(threadId: String) {
        voiceController.stopSpeaking()
        _activeThreadId.value = threadId
        activeChatRunMessageId = null
        viewModelScope.launch {
            _messages.value = database.loadChatMessages(threadId)
        }
    }

    fun deleteChatThread(threadId: String) {
        viewModelScope.launch {
            database.deleteChatThread(threadId)
            if (_activeThreadId.value == threadId) {
                _activeThreadId.value = null
                _messages.value = emptyList()
            }
        }
    }

    /**
     * Unified ChatGPT-style send flow:
     * - Creates a persistent thread if starting fresh
     * - If Gemini API key is set & planner != LOCAL_NLP: runs chatOrAct() with multi-turn memory + optional live screen context
     * - Otherwise (or on network fallback): routes cleanly between chat, live screen summary, and bilingual Hinglish/English automation!
     */
    fun sendChatMessage(rawInput: String = _commandDraft.value, workflowId: String? = null, speakAfterReply: Boolean = false) {
        val text = rawInput.trim()
        if (text.isBlank()) return
        _commandDraft.value = ""
        voiceController.stopSpeaking()

        viewModelScope.launch {
            val threadId = _activeThreadId.value ?: database.createChatThread(text.take(44)).id.also {
                _activeThreadId.value = it
            }

            if (workflowId != null) {
                database.incrementWorkflowRunCount(workflowId)
            }

            val currentPkg = if (_includeScreenContext.value) screenSnapshot.value.packageName else ""
            val userMsg = ChatMessage(
                id = "u-${UUID.randomUUID().toString().take(8)}",
                threadId = threadId,
                role = ChatRole.USER,
                content = text,
                attachedPackage = currentPkg
            )
            _messages.update { it + userMsg }
            database.upsertChatMessage(userMsg)

            val historyBefore = _messages.value.dropLast(1)
            val placeholderId = "a-${UUID.randomUUID().toString().take(8)}"
            val thinkingMsg = ChatMessage(
                id = placeholderId,
                threadId = threadId,
                role = ChatRole.ASSISTANT,
                content = "",
                isStreaming = true,
                modelTag = if (apiKeyPresent.value && settings.value.plannerMode != PlannerMode.LOCAL_NLP) {
                    settings.value.geminiModel
                } else {
                    "Local AI"
                }
            )
            _messages.update { it + thinkingMsg }
            _isGeneratingChat.value = true

            val useCloud = !settings.value.offlineOnlyMode &&
                apiKeyPresent.value &&
                settings.value.plannerMode != PlannerMode.LOCAL_NLP
            if (useCloud) {
                val res = orchestrator.askChatOrAct(
                    userMessage = text,
                    conversationHistory = historyBefore,
                    includeScreenContext = _includeScreenContext.value
                )
                val turn = res.getOrNull()
                if (turn != null) {
                    when {
                        turn.mode == "execute_plan" && turn.steps.isNotEmpty() -> {
                            val updated = thinkingMsg.copy(
                                content = turn.replyText,
                                steps = turn.steps,
                                isStreaming = true
                            )
                            updateAssistantMessage(updated)
                            activeChatRunMessageId = placeholderId
                            orchestrator.executePreplannedSteps(text, settings.value.geminiModel, turn.steps)
                        }
                        turn.mode == "react" -> {
                            val updated = thinkingMsg.copy(
                                content = turn.replyText,
                                isStreaming = true
                            )
                            updateAssistantMessage(updated)
                            activeChatRunMessageId = placeholderId
                            orchestrator.executeReactGoal(text)
                        }
                        else -> {
                            val finalMsg = thinkingMsg.copy(
                                content = turn.replyText,
                                isStreaming = false
                            )
                            updateAssistantMessage(finalMsg, persist = true)
                            if (speakAfterReply && settings.value.autoSpeakVoice) {
                                voiceController.speak(finalMsg.id, finalMsg.content)
                            }
                        }
                    }
                    _isGeneratingChat.value = false
                    return@launch
                }
            }

            // Smart Offline / Fallback Bilingual Router (English + Hindi/Hinglish)
            val mode = ConversationalRouter.classifyIntent(text)
            val preferHindi = text.any { it in '\u0900'..'\u097F' } ||
                listOf("kya", "kaise", "hai", "kholo", "karo", "jalao", "badhao", "batao", "namaste").any {
                    text.lowercase().contains(it)
                }

            when (mode) {
                ConversationalRouter.IntentMode.SCREEN_QA -> {
                    val snap = SentinelAccessibilityService.instance?.captureAndPublishSnapshot("SCREEN_QA")
                        ?: screenSnapshot.value
                    val reply = ConversationalRouter.buildOfflineScreenSummary(snap, preferHindi)
                    val msg = thinkingMsg.copy(content = reply, modelTag = "Screen Reader", isStreaming = false)
                    updateAssistantMessage(msg, persist = true)
                    if (speakAfterReply && settings.value.autoSpeakVoice) voiceController.speak(msg.id, msg.content)
                }
                ConversationalRouter.IntentMode.AUTOMATION -> {
                    val steps = orchestrator.parseLocalSteps(text)
                    if (steps.isEmpty()) {
                        val reply = ConversationalRouter.buildOfflineChatReply(text)
                        val msg = thinkingMsg.copy(content = reply, isStreaming = false)
                        updateAssistantMessage(msg, persist = true)
                        if (speakAfterReply && settings.value.autoSpeakVoice) voiceController.speak(msg.id, msg.content)
                    } else {
                        val intro = if (preferHindi) {
                            "ठीक है, मैं **${steps.size} step(s)** execute कर रहा हूँ:"
                        } else {
                            "On it — executing **${steps.size} step(s)** now:"
                        }
                        updateAssistantMessage(
                            thinkingMsg.copy(content = intro, steps = steps, modelTag = "Local Agent", isStreaming = true)
                        )
                        activeChatRunMessageId = placeholderId
                        orchestrator.executePreplannedSteps(text, "Local NLP", steps)
                    }
                }
                ConversationalRouter.IntentMode.CHAT -> {
                    val reply = ConversationalRouter.buildOfflineChatReply(text)
                    val msg = thinkingMsg.copy(content = reply, modelTag = "Local AI", isStreaming = false)
                    updateAssistantMessage(msg, persist = true)
                    if (speakAfterReply && settings.value.autoSpeakVoice) voiceController.speak(msg.id, msg.content)
                }
            }
            _isGeneratingChat.value = false
        }
    }

    private suspend fun updateAssistantMessage(updated: ChatMessage, persist: Boolean = false) {
        _messages.update { list -> list.map { if (it.id == updated.id) updated else it } }
        if (persist) {
            database.upsertChatMessage(updated)
        }
    }

    fun startVoiceInput() {
        voiceController.startListening { transcript ->
            _commandDraft.value = transcript
            sendChatMessage(transcript, speakAfterReply = true)
        }
    }

    fun stopVoiceInput() = voiceController.stopListening()

    fun toggleSpeakMessage(message: ChatMessage) {
        voiceController.speak(message.id, message.content)
    }

    fun copyText(text: String) {
        systemController.copyToClipboard(text)
    }

    fun runCommand(goal: String = _commandDraft.value, workflowId: String? = null) {
        sendChatMessage(goal, workflowId)
    }

    fun pauseOrResume() = orchestrator.togglePause()

    fun stopAgent() {
        orchestrator.stop()
        _isGeneratingChat.value = false
    }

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
        _apiTestStatus.value = if (key.isBlank()) "API key cleared (Local AI active)" else "API key encrypted & saved"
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
    fun setOnboardingCompleted(completed: Boolean) = viewModelScope.launch { settingsRepo.updateOnboardingCompleted(completed) }
    fun setOfflineOnlyMode(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateOfflineOnlyMode(enabled) }
    fun setAutoSpeakVoice(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateAutoSpeakVoice(enabled) }
    fun addBlockedPackage(pkg: String) = viewModelScope.launch { settingsRepo.addBlockedPackage(pkg) }
    fun removeBlockedPackage(pkg: String) = viewModelScope.launch { settingsRepo.removeBlockedPackage(pkg) }

    override fun onCleared() {
        voiceController.release()
        super.onCleared()
    }
}
