package com.sentinel.agent.control

import android.content.Context
import com.sentinel.agent.core.AgentAction
import com.sentinel.agent.core.AgentRunState
import com.sentinel.agent.core.AgentRuntimeState
import com.sentinel.agent.core.AgentSettings
import com.sentinel.agent.core.AgentStep
import com.sentinel.agent.core.ChatMessage
import com.sentinel.agent.core.CommandHistoryRecord
import com.sentinel.agent.core.ExecutionLogEntry
import com.sentinel.agent.core.LogLevel
import com.sentinel.agent.core.PlannerMode
import com.sentinel.agent.core.RiskLevel
import com.sentinel.agent.core.StepStatus
import com.sentinel.agent.data.AgentDatabaseHelper
import com.sentinel.agent.data.SettingsRepository
import com.sentinel.agent.nlp.ConversationalRouter
import com.sentinel.agent.nlp.GeminiCloudPlanner
import com.sentinel.agent.nlp.LocalCommandParser
import com.sentinel.agent.perception.ScreenStateStore
import com.sentinel.agent.service.AgentForegroundService
import com.sentinel.agent.service.SentinelAccessibilityService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Autonomous execution engine managing planning, closed-loop Gemini ReAct execution,
 * step confirmation guardrails, pause/resume/cancel lifecycle, and SQLite auditing.
 */
class AgentOrchestrator(
    private val context: Context,
    private val settingsRepo: SettingsRepository,
    private val database: AgentDatabaseHelper,
    private val settingsState: StateFlow<AgentSettings>,
    val systemController: SystemSettingsController,
    val gestureController: GestureController
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val localParser = LocalCommandParser()
    private val geminiPlanner = GeminiCloudPlanner()
    private val actionExecutor = UiActionExecutor(gestureController, systemController)

    private val _runtimeState = MutableStateFlow(AgentRuntimeState())
    val runtimeState: StateFlow<AgentRuntimeState> = _runtimeState.asStateFlow()

    private var activeJob: Job? = null
    private var activeRunId: String = ""
    private var pauseGate = MutableStateFlow(false)
    private var confirmationDeferred: CompletableDeferred<Boolean>? = null

    fun previewPlan(goal: String) {
        if (goal.isBlank()) return
        activeJob?.cancel()
        activeJob = scope.launch {
            val settings = settingsState.value
            val apiKey = settingsRepo.getGeminiApiKey()
            _runtimeState.value = AgentRuntimeState(
                runState = AgentRunState.PLANNING,
                currentGoal = goal,
                statusMessage = "Parsing command chain...",
                startedAtMs = System.currentTimeMillis()
            )
            val (steps, plannerName) = buildPlan(goal, settings, apiKey)
            _runtimeState.value = AgentRuntimeState(
                runState = AgentRunState.IDLE,
                currentGoal = goal,
                plannerUsed = plannerName,
                steps = steps,
                statusMessage = "Preview ready: ${steps.size} step(s) via $plannerName"
            )
        }
    }

    suspend fun askChatOrAct(
        userMessage: String,
        conversationHistory: List<ChatMessage>,
        includeScreenContext: Boolean
    ): Result<GeminiCloudPlanner.ChatTurnResponse> {
        val settings = settingsState.value
        val apiKey = settingsRepo.getGeminiApiKey()
        if (apiKey.isBlank()) {
            return Result.failure(IllegalStateException("NO_API_KEY"))
        }
        val installed = systemController.listInstalledLauncherApps()
        val snapshot = if (includeScreenContext) {
            SentinelAccessibilityService.instance?.captureAndPublishSnapshot("CHAT_CONTEXT")
                ?: ScreenStateStore.currentSnapshot.value
        } else {
            null
        }
        return geminiPlanner.chatOrAct(
            apiKey = apiKey,
            model = settings.geminiModel,
            userMessage = userMessage,
            conversationHistory = conversationHistory,
            snapshot = snapshot,
            installedApps = installed
        )
    }

    fun executePreplannedSteps(
        goal: String,
        plannerName: String,
        steps: List<AgentStep>
    ): String {
        stop("Replacing active run")
        val runId = "run-${UUID.randomUUID().toString().take(8)}"
        activeRunId = runId
        pauseGate.value = false
        AgentForegroundService.start(context, "Running: ${goal.take(40)}")
        activeJob = scope.launch {
            runPlannedSequence(goal, plannerName, steps, settingsState.value, System.currentTimeMillis())
        }
        return runId
    }

    fun executeReactGoal(goal: String): String {
        stop("Replacing active run")
        val runId = "run-${UUID.randomUUID().toString().take(8)}"
        activeRunId = runId
        pauseGate.value = false
        AgentForegroundService.start(context, "Agent: ${goal.take(40)}")
        activeJob = scope.launch {
            runGeminiReactLoop(goal, settingsState.value, settingsRepo.getGeminiApiKey(), System.currentTimeMillis())
        }
        return runId
    }

    fun parseLocalSteps(rawGoal: String): List<AgentStep> {
        val normalized = ConversationalRouter.normalizeHinglishCommand(rawGoal)
        val installed = systemController.listInstalledLauncherApps()
        val clipboard = systemController.readClipboard()
        return localParser.parseCommandChain(normalized, installed, clipboard)
    }

    fun executeCommand(goal: String, workflowId: String? = null) {
        val trimmed = goal.trim()
        if (trimmed.isBlank()) return
        stop("Replacing active run")

        activeRunId = "run-${UUID.randomUUID().toString().take(8)}"
        pauseGate.value = false

        AgentForegroundService.start(context, "Planning: ${trimmed.take(40)}")

        activeJob = scope.launch {
            if (workflowId != null) {
                database.incrementWorkflowRunCount(workflowId)
            }
            val startedAt = System.currentTimeMillis()
            val settings = settingsState.value
            val apiKey = settingsRepo.getGeminiApiKey()

            val useReact = (settings.plannerMode == PlannerMode.GEMINI_REACT || settings.plannerMode == PlannerMode.AUTO) &&
                apiKey.isNotBlank() &&
                requiresAdaptiveReact(trimmed, settings.plannerMode)

            log(LogLevel.INFO, "Orchestrator", "Started goal: \"$trimmed\" (mode=${settings.plannerMode})")

            if (useReact) {
                runGeminiReactLoop(trimmed, settings, apiKey, startedAt)
            } else {
                val (plan, plannerName) = buildPlan(trimmed, settings, apiKey)
                if (plan.isEmpty()) {
                    finishRun(trimmed, plannerName, AgentRunState.FAILED, emptyList(), startedAt, "No executable steps parsed")
                    return@launch
                }
                runPlannedSequence(trimmed, plannerName, plan, settings, startedAt)
            }
        }
    }

    private fun requiresAdaptiveReact(goal: String, mode: PlannerMode): Boolean {
        if (mode == PlannerMode.GEMINI_REACT) return true
        // Simple explicit multi-clause chains execute faster & deterministically via plan mode;
        // open-ended cross-app goals benefit from closed-loop ReAct perception!
        val lower = goal.lowercase()
        val hasExplicitDelimiters = lower.contains(" then ") || lower.contains(";") || lower.contains("->")
        return !hasExplicitDelimiters && goal.split(Regex("\\s+")).size >= 5
    }

    private suspend fun buildPlan(
        goal: String,
        settings: AgentSettings,
        apiKey: String
    ): Pair<List<AgentStep>, String> {
        val installed = systemController.listInstalledLauncherApps()
        val snapshot = SentinelAccessibilityService.instance?.captureAndPublishSnapshot("PLAN")
            ?: ScreenStateStore.currentSnapshot.value

        val shouldUseGemini = apiKey.isNotBlank() &&
            settings.plannerMode in setOf(PlannerMode.AUTO, PlannerMode.GEMINI_PLAN, PlannerMode.GEMINI_REACT)

        if (shouldUseGemini) {
            val result = geminiPlanner.generateMultiStepPlan(
                apiKey = apiKey,
                model = settings.geminiModel,
                goal = goal,
                snapshot = snapshot,
                installedApps = installed
            )
            result.getOrNull()?.takeIf { it.isNotEmpty() }?.let { steps ->
                log(LogLevel.INFO, "Planner", "Gemini (${settings.geminiModel}) planned ${steps.size} step(s)")
                return steps to "Gemini (${settings.geminiModel})"
            }
            result.exceptionOrNull()?.let { err ->
                log(LogLevel.WARN, "Planner", "Gemini fallback to local NLP: ${err.message}")
            }
        }

        val clipboard = systemController.readClipboard()
        val normalizedGoal = ConversationalRouter.normalizeHinglishCommand(goal)
        val localSteps = localParser.parseCommandChain(normalizedGoal, installed, clipboard)
        log(LogLevel.INFO, "Planner", "Local NLP chained ${localSteps.size} step(s)")
        return localSteps to "Local NLP"
    }

    private suspend fun runPlannedSequence(
        goal: String,
        plannerName: String,
        initialSteps: List<AgentStep>,
        settings: AgentSettings,
        startedAt: Long
    ) {
        val steps = initialSteps.toMutableList()
        _runtimeState.value = AgentRuntimeState(
            runState = AgentRunState.EXECUTING,
            currentGoal = goal,
            plannerUsed = plannerName,
            steps = steps.toList(),
            activeStepIndex = 0,
            statusMessage = "Executing ${steps.size} step(s)...",
            startedAtMs = startedAt
        )

        var anyFailed = false
        var failMessage = ""

        for (i in steps.indices) {
            awaitIfPaused()
            val step = steps[i]
            if (settings.confirmSensitiveActions &&
                (step.riskLevel == RiskLevel.HIGH || step.riskLevel == RiskLevel.CRITICAL || step.action is AgentAction.ConfirmWithUser)
            ) {
                val approved = requestConfirmation(step)
                if (!approved) {
                    steps[i] = step.copy(status = StepStatus.SKIPPED, resultMessage = "Skipped by user")
                    _runtimeState.update { it.copy(steps = steps.toList(), pendingConfirmationStep = null) }
                    log(LogLevel.WARN, "Safety", "User declined step: ${step.description}")
                    continue
                }
            }

            steps[i] = step.copy(status = StepStatus.RUNNING)
            _runtimeState.update {
                it.copy(
                    runState = AgentRunState.EXECUTING,
                    steps = steps.toList(),
                    activeStepIndex = i,
                    statusMessage = "Step ${i + 1}/${steps.size}: ${step.description}",
                    pendingConfirmationStep = null
                )
            }
            AgentForegroundService.updateStatus(context, "Step ${i + 1}/${steps.size}: ${step.description}")

            val stepStart = System.currentTimeMillis()
            val result = actionExecutor.execute(step.action, settings.visualGestureFeedback)
            val elapsed = System.currentTimeMillis() - stepStart

            if (result.success) {
                steps[i] = steps[i].copy(
                    status = StepStatus.SUCCEEDED,
                    resultMessage = result.message,
                    durationMs = elapsed
                )
                log(LogLevel.ACTION, "Step ${i + 1}", "${step.description} → ${result.message}")
            } else {
                steps[i] = steps[i].copy(
                    status = StepStatus.FAILED,
                    resultMessage = result.message,
                    durationMs = elapsed
                )
                log(LogLevel.ERROR, "Step ${i + 1}", "${step.description} FAILED: ${result.message}")
                anyFailed = true
                failMessage = result.message
                break
            }

            _runtimeState.update { it.copy(steps = steps.toList()) }
            if (i < steps.lastIndex) {
                delay(settings.stepDelayMs)
                SentinelAccessibilityService.instance?.captureAndPublishSnapshot("STEP_SETTLE")
            }
        }

        val finalState = if (anyFailed) AgentRunState.FAILED else AgentRunState.COMPLETED
        val summary = if (anyFailed) {
            "Stopped: $failMessage"
        } else {
            "Completed ${steps.count { it.status == StepStatus.SUCCEEDED }}/${steps.size} steps"
        }
        finishRun(goal, plannerName, finalState, steps, startedAt, summary)
    }

    private suspend fun runGeminiReactLoop(
        goal: String,
        settings: AgentSettings,
        apiKey: String,
        startedAt: Long
    ) {
        val plannerLabel = "Gemini ReAct (${settings.geminiModel})"
        val steps = mutableListOf<AgentStep>()
        val actionHistory = mutableListOf<String>()
        val installed = systemController.listInstalledLauncherApps()

        _runtimeState.value = AgentRuntimeState(
            runState = AgentRunState.PLANNING,
            currentGoal = goal,
            plannerUsed = plannerLabel,
            statusMessage = "Observing screen with Gemini...",
            startedAtMs = startedAt
        )

        var finalState = AgentRunState.FAILED
        var finalSummary = "Reached max autonomous steps (${settings.maxAutonomousSteps})"

        for (stepIdx in 0 until settings.maxAutonomousSteps) {
            awaitIfPaused()
            val snapshot = SentinelAccessibilityService.instance?.captureAndPublishSnapshot("REACT_OBSERVE")
                ?: ScreenStateStore.currentSnapshot.value

            val decisionResult = geminiPlanner.decideNextStep(
                apiKey = apiKey,
                model = settings.geminiModel,
                goal = goal,
                snapshot = snapshot,
                history = actionHistory,
                installedApps = installed
            )

            val decision = decisionResult.getOrNull()
            if (decision == null) {
                val err = decisionResult.exceptionOrNull()
                log(LogLevel.WARN, "ReAct", "Gemini error (${err?.message}); falling back to Local NLP")
                val fallback = localParser.parseCommandChain(goal, installed, systemController.readClipboard())
                if (fallback.isNotEmpty()) {
                    runPlannedSequence(goal, "Local NLP (fallback)", fallback, settings, startedAt)
                    return
                }
                finalSummary = "Gemini error: ${err?.message ?: "unknown"}"
                break
            }

            if (decision.action is AgentAction.Complete) {
                finalState = AgentRunState.COMPLETED
                finalSummary = decision.action.summary
                log(LogLevel.INFO, "ReAct", "Goal completed: $finalSummary")
                break
            }

            if (decision.action is AgentAction.Fail) {
                finalState = AgentRunState.FAILED
                finalSummary = decision.action.reason
                log(LogLevel.ERROR, "ReAct", "Agent stopped: $finalSummary")
                break
            }

            val step = AgentStep(
                id = "react-${UUID.randomUUID().toString().take(8)}",
                index = stepIdx,
                description = decision.action.shortDescription(),
                action = decision.action,
                riskLevel = decision.riskLevel,
                rawClause = decision.thought,
                status = StepStatus.RUNNING
            )
            steps.add(step)

            if (settings.confirmSensitiveActions &&
                (step.riskLevel == RiskLevel.HIGH || step.riskLevel == RiskLevel.CRITICAL || step.action is AgentAction.ConfirmWithUser)
            ) {
                val approved = requestConfirmation(step)
                if (!approved) {
                    steps[stepIdx] = step.copy(status = StepStatus.SKIPPED, resultMessage = "Cancelled by user")
                    finalState = AgentRunState.CANCELLED
                    finalSummary = "Stopped after declining sensitive action"
                    break
                }
            }

            _runtimeState.update {
                it.copy(
                    runState = AgentRunState.EXECUTING,
                    steps = steps.toList(),
                    activeStepIndex = stepIdx,
                    statusMessage = decision.thought,
                    pendingConfirmationStep = null
                )
            }
            AgentForegroundService.updateStatus(context, "${stepIdx + 1}: ${step.description}")

            val t0 = System.currentTimeMillis()
            val result = actionExecutor.execute(step.action, settings.visualGestureFeedback)
            val elapsed = System.currentTimeMillis() - t0

            steps[stepIdx] = steps[stepIdx].copy(
                status = if (result.success) StepStatus.SUCCEEDED else StepStatus.FAILED,
                resultMessage = result.message,
                durationMs = elapsed
            )
            actionHistory.add("${step.description} -> ${if (result.success) "OK" else "ERR"}: ${result.message}")
            log(if (result.success) LogLevel.ACTION else LogLevel.WARN, "ReAct #${stepIdx + 1}", "${decision.thought} | ${result.message}")

            _runtimeState.update { it.copy(steps = steps.toList()) }
            delay(settings.stepDelayMs)
        }

        finishRun(goal, plannerLabel, finalState, steps, startedAt, finalSummary)
    }

    private suspend fun requestConfirmation(step: AgentStep): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        confirmationDeferred = deferred
        _runtimeState.update {
            it.copy(
                runState = AgentRunState.AWAITING_CONFIRMATION,
                pendingConfirmationStep = step,
                statusMessage = "Approval needed: ${step.description}"
            )
        }
        AgentForegroundService.updateStatus(context, "Approval required: ${step.description}")
        return deferred.await()
    }

    fun respondToConfirmation(approved: Boolean) {
        confirmationDeferred?.complete(approved)
        confirmationDeferred = null
    }

    fun togglePause() {
        val current = _runtimeState.value.runState
        if (current == AgentRunState.EXECUTING) {
            pauseGate.value = true
            _runtimeState.update { it.copy(runState = AgentRunState.PAUSED, statusMessage = "Paused") }
            AgentForegroundService.updateStatus(context, "Paused")
            scope.launch { log(LogLevel.INFO, "Orchestrator", "Execution paused by user") }
        } else if (current == AgentRunState.PAUSED) {
            pauseGate.value = false
            _runtimeState.update { it.copy(runState = AgentRunState.EXECUTING, statusMessage = "Resumed") }
            AgentForegroundService.updateStatus(context, "Resuming...")
            scope.launch { log(LogLevel.INFO, "Orchestrator", "Execution resumed") }
        }
    }

    fun stop(reason: String = "Stopped by user") {
        val wasBusy = _runtimeState.value.isBusy
        confirmationDeferred?.complete(false)
        confirmationDeferred = null
        pauseGate.value = false
        activeJob?.cancel()
        activeJob = null
        if (wasBusy) {
            _runtimeState.update {
                it.copy(
                    runState = AgentRunState.CANCELLED,
                    pendingConfirmationStep = null,
                    statusMessage = reason,
                    finishedAtMs = System.currentTimeMillis()
                )
            }
            scope.launch { log(LogLevel.WARN, "Orchestrator", reason) }
        }
        AgentForegroundService.stop(context)
    }

    suspend fun testGeminiKey(apiKey: String, model: String): Result<String> =
        geminiPlanner.testConnection(apiKey, model)

    fun runQuickInspectorTap(nodeIndex: Int, targetText: String?) {
        scope.launch {
            val res = actionExecutor.execute(
                AgentAction.TapNode(nodeIndex = nodeIndex, targetText = targetText),
                settingsState.value.visualGestureFeedback
            )
            log(
                if (res.success) LogLevel.ACTION else LogLevel.WARN,
                "Inspector",
                res.message
            )
        }
    }

    private suspend fun awaitIfPaused() {
        while (pauseGate.value) {
            delay(150L)
        }
    }

    private suspend fun finishRun(
        goal: String,
        plannerName: String,
        finalState: AgentRunState,
        steps: List<AgentStep>,
        startedAt: Long,
        summary: String
    ) {
        val finishedAt = System.currentTimeMillis()
        val duration = (finishedAt - startedAt).coerceAtLeast(0L)
        _runtimeState.update {
            it.copy(
                runState = finalState,
                plannerUsed = plannerName,
                steps = steps,
                activeStepIndex = -1,
                pendingConfirmationStep = null,
                statusMessage = summary,
                finishedAtMs = finishedAt,
                errorDetail = if (finalState == AgentRunState.FAILED) summary else null
            )
        }
        database.insertHistory(
            CommandHistoryRecord(
                id = activeRunId.ifBlank { "run-${UUID.randomUUID().toString().take(8)}" },
                goal = goal,
                plannerUsed = plannerName,
                status = finalState.name,
                stepCount = steps.size,
                succeededCount = steps.count { it.status == StepStatus.SUCCEEDED },
                durationMs = duration,
                timestampMs = finishedAt,
                summary = summary
            )
        )
        log(
            if (finalState == AgentRunState.COMPLETED) LogLevel.INFO else LogLevel.WARN,
            "Orchestrator",
            "$finalState: $summary (${duration}ms)"
        )
        AgentForegroundService.stop(context)
    }

    private suspend fun log(level: LogLevel, tag: String, message: String) {
        database.appendLog(
            ExecutionLogEntry(
                runId = activeRunId,
                level = level,
                tag = tag,
                message = message,
                packageName = ScreenStateStore.currentSnapshot.value.packageName
            )
        )
    }
}
