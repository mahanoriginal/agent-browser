package com.mahanoriginal.agentbrowser.agent

import com.mahanoriginal.agentbrowser.browser.WebViewController
import com.mahanoriginal.agentbrowser.data.BrowserTab
import com.mahanoriginal.agentbrowser.data.InteractionSpeed
import com.mahanoriginal.agentbrowser.data.OracleRelayMode
import com.mahanoriginal.agentbrowser.data.ScreenshotMode
import com.mahanoriginal.agentbrowser.data.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.text.NumberFormat
import java.util.Locale
import kotlin.random.Random

interface AgentTabNavigator {
    fun getTabs(): List<BrowserTab>
    fun getActiveTabIndex(): Int
    fun getActiveTabId(): String
    fun getOracleTabId(): String?
    fun getOracleTabIndex(): Int?
    fun ensureOracleAttachedInBackground()
    fun navigateActiveTab(url: String)
    fun openNewTabAndSwitch(url: String): String
    fun switchToTab(index: Int): Boolean
    fun switchToTabById(tabId: String): Boolean
    fun closeActiveTab(): Boolean
    fun onAgentTaskCompleted(task: String, summary: String)
}

data class OracleRelayOutcome(
    val success: Boolean,
    val answer: String = "",
    val partial: Boolean = false,
    val error: String = ""
)

class AgentEngine(
    private val scope: CoroutineScope,
    private val geminiClient: GeminiClient,
    private val webViewController: WebViewController,
    private val settingsRepository: SettingsRepository,
    private val tabNavigator: AgentTabNavigator
) {
    private val _state = MutableStateFlow(AgentUiState())
    val state: StateFlow<AgentUiState> = _state.asStateFlow()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private var runJob: Job? = null
    private var manualOracleJob: Job? = null
    private var timerJob: Job? = null
    private var userReplyDeferred: CompletableDeferred<String>? = null
    private var submitConfirmDeferred: CompletableDeferred<Boolean>? = null
    private var budgetContinueDeferred: CompletableDeferred<Int>? = null

    fun startTask(task: String) {
        val trimmed = task.trim()
        if (trimmed.isBlank()) return
        stop()

        val settings = settingsRepository.settings.value
        val apiKey = settingsRepository.getApiKey()
        if (apiKey.isBlank()) {
            _state.value = AgentUiState(
                status = AgentRunStatus.ERROR,
                task = trimmed,
                stepBudget = settings.stepBudget,
                errorMessage = "No Gemini API key configured. Open Settings to enter your API key from Google AI Studio."
            )
            return
        }

        val startTimeMs = System.currentTimeMillis()
        _state.value = AgentUiState(
            status = AgentRunStatus.RUNNING,
            task = trimmed,
            stepBudget = settings.stepBudget,
            activeModel = settings.fastModel,
            streamingText = "Observing current page…"
        )

        timerJob = scope.launch {
            while (isActive) {
                val st = _state.value.status
                if (st == AgentRunStatus.RUNNING ||
                    st == AgentRunStatus.WAITING_FOR_USER ||
                    st == AgentRunStatus.CONFIRMING_SUBMIT
                ) {
                    _state.update { it.copy(elapsedMs = System.currentTimeMillis() - startTimeMs) }
                }
                delay(250L)
            }
        }

        runJob = scope.launch(Dispatchers.Default) {
            try {
                runLoop(trimmed, startTimeMs)
            } catch (_: CancellationException) {
                withContext(NonCancellable) {
                    runCatching { webViewController.clearHighlight(tabNavigator.getActiveTabId()) }
                }
                _state.update {
                    if (it.status == AgentRunStatus.RUNNING ||
                        it.status == AgentRunStatus.WAITING_FOR_USER ||
                        it.status == AgentRunStatus.CONFIRMING_SUBMIT
                    ) {
                        it.copy(
                            status = AgentRunStatus.IDLE,
                            currentActionLabel = "",
                            streamingText = "",
                            oracleRelayStatus = ""
                        )
                    } else it
                }
            } catch (e: Exception) {
                withContext(NonCancellable) {
                    runCatching { webViewController.clearHighlight(tabNavigator.getActiveTabId()) }
                }
                _state.update {
                    it.copy(
                        status = AgentRunStatus.ERROR,
                        currentActionLabel = "",
                        oracleRelayStatus = "",
                        errorMessage = e.message ?: "Unexpected agent error."
                    )
                }
            } finally {
                timerJob?.cancel()
            }
        }
    }

    /**
     * Manual "Ask Oracle" button in the Agent Panel: sends the user's typed text directly
     * to the marked Oracle tab (in the background by default when Background Oracle Relay is ON),
     * waits for completion, and shows the extracted answer in the panel without starting a full run.
     */
    fun askOracleDirectly(question: String) {
        val trimmed = question.trim()
        if (trimmed.isBlank()) return
        stop()

        val oracleTabId = tabNavigator.getOracleTabId()
        if (oracleTabId == null) {
            _state.update {
                it.copy(
                    isManualOracleRunning = false,
                    oracleError = "No Oracle tab is marked yet. Long-press your AI chat tab in the Tab Switcher or select one above."
                )
            }
            return
        }

        _state.update {
            it.copy(
                isManualOracleRunning = true,
                oracleRelayStatus = "Asking Oracle…",
                lastOracleQuestion = trimmed,
                lastOracleAnswer = "",
                oracleAnswerPartial = false,
                oracleError = null
            )
        }

        manualOracleJob = scope.launch(Dispatchers.Default) {
            try {
                val outcome = executeOracleRelay(question = trimmed, context = null, isAutonomousRun = false)
                if (outcome.success) {
                    _state.update {
                        it.copy(
                            isManualOracleRunning = false,
                            oracleRelayStatus = if (outcome.partial) {
                                "Partial answer (${formatCount(outcome.answer.length)} chars — timeout reached)"
                            } else {
                                "Got Oracle answer (${formatCount(outcome.answer.length)} chars)"
                            },
                            lastOracleAnswer = outcome.answer,
                            oracleAnswerPartial = outcome.partial,
                            oracleError = null
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            isManualOracleRunning = false,
                            oracleRelayStatus = "",
                            oracleError = outcome.error
                        )
                    }
                }
            } catch (_: CancellationException) {
                _state.update {
                    it.copy(
                        isManualOracleRunning = false,
                        oracleRelayStatus = "",
                        oracleError = null
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isManualOracleRunning = false,
                        oracleRelayStatus = "",
                        oracleError = e.message ?: "Oracle relay failed."
                    )
                }
            }
        }
    }

    fun clearManualOracleResult() {
        _state.update {
            it.copy(
                oracleRelayStatus = "",
                lastOracleQuestion = "",
                lastOracleAnswer = "",
                oracleAnswerPartial = false,
                oracleError = null
            )
        }
    }

    fun stop() {
        geminiClient.cancelInFlightCall()
        userReplyDeferred?.cancel()
        submitConfirmDeferred?.cancel()
        budgetContinueDeferred?.cancel()
        runJob?.cancel()
        manualOracleJob?.cancel()
        timerJob?.cancel()
        val tabId = runCatching { tabNavigator.getActiveTabId() }.getOrNull()
        if (tabId != null) scope.launch { runCatching { webViewController.clearHighlight(tabId) } }
        val oracleId = runCatching { tabNavigator.getOracleTabId() }.getOrNull()
        if (oracleId != null && oracleId != tabId) scope.launch { runCatching { webViewController.clearHighlight(oracleId) } }

        _state.update {
            val resetStatus = if (it.status == AgentRunStatus.RUNNING ||
                it.status == AgentRunStatus.WAITING_FOR_USER ||
                it.status == AgentRunStatus.CONFIRMING_SUBMIT ||
                it.status == AgentRunStatus.BUDGET_REACHED
            ) AgentRunStatus.IDLE else it.status
            it.copy(
                status = resetStatus,
                isManualOracleRunning = false,
                currentActionLabel = "",
                streamingText = "",
                oracleRelayStatus = "",
                pendingQuestion = null,
                pendingSubmitDescription = null
            )
        }
    }

    fun resetToIdle() {
        stop()
        _state.value = AgentUiState(stepBudget = settingsRepository.settings.value.stepBudget)
    }

    fun submitUserReply(reply: String) {
        val clean = reply.trim()
        if (clean.isNotEmpty()) userReplyDeferred?.complete(clean)
    }

    fun resolveSubmitConfirmation(approved: Boolean) {
        submitConfirmDeferred?.complete(approved)
    }

    fun continuePastBudget(extraSteps: Int = 20) {
        budgetContinueDeferred?.complete(extraSteps)
    }

    /**
     * Executes an Oracle relay call.
     * - When `backgroundOracleRelay` is ON (default) and the Oracle tab is not the active tab,
     *   operates directly on the hidden-but-attached Oracle WebView without switching tabs
     *   (target tab stays visible, `document.hidden === false`, no visibilitychange/blur).
     * - If background submission/verification fails or stalls with no activity during the grace
     *   period, automatically falls back to visible tab switching for that one call so reliability wins.
     * - When `backgroundOracleRelay` is OFF, uses the v1.1.0 visible tab-switch flow.
     */
    private suspend fun executeOracleRelay(
        question: String,
        context: String?,
        isAutonomousRun: Boolean
    ): OracleRelayOutcome {
        val oracleTabId = tabNavigator.getOracleTabId()
            ?: return OracleRelayOutcome(
                success = false,
                error = "No Oracle tab is marked. Mark an AI chat tab (DeepSeek, ChatGPT, Gemini, Claude) as Oracle first."
            )

        val settings = settingsRepository.settings.value
        val targetTabId = tabNavigator.getActiveTabId()
        val targetTabIndex = tabNavigator.getActiveTabIndex()
        val isOracleAlreadyActive = oracleTabId == targetTabId
        val useBackgroundFirst = settings.backgroundOracleRelay && !isOracleAlreadyActive

        val fullPrompt = if (!context.isNullOrBlank()) {
            "Context:\n${context.trim()}\n\nQuestion:\n${question.trim()}"
        } else {
            question.trim()
        }

        // Track whether WE visibly switched the user to the Oracle tab (for OFF mode or fallback).
        // Only when we visibly switched do we switch back on exit — never yank user if they switched manually.
        var weVisiblySwitched = false

        try {
            _state.update {
                it.copy(
                    currentActionLabel = "Asking Oracle…",
                    oracleRelayStatus = "Asking Oracle…",
                    lastOracleQuestion = question.trim(),
                    oracleError = null
                )
            }

            // 1. Ensure Oracle WebView exists FIRST (fixes v1.1.0 ordering bug on cold restart)
            val oracleTabObj = tabNavigator.getTabs().firstOrNull { it.id == oracleTabId }
            if (oracleTabObj != null) {
                withContext(Dispatchers.Main) {
                    webViewController.getOrCreateWebView(oracleTabObj)
                }
            }

            if (useBackgroundFirst) {
                // Keep user on target tab; ensure Oracle WebView is attached in background layer
                withContext(Dispatchers.Main) {
                    tabNavigator.ensureOracleAttachedInBackground()
                }
                delay(180L)
            } else if (!isOracleAlreadyActive) {
                // Visible switching mode (setting OFF)
                weVisiblySwitched = true
                withContext(Dispatchers.Main) {
                    tabNavigator.switchToTabById(oracleTabId)
                }
                delay(220L)
            }

            // Wait for actual page load & composer readiness (especially important for cold-restored Oracle tabs)
            webViewController.waitForOracleReady(oracleTabId, maxWaitMs = 15_000L)
            webViewController.ensureRuntimeInjected(oracleTabId)

            var baseline = webViewController.oracleSnapshot(oracleTabId)
            var submitResult = submitAndVerifyOracle(
                oracleTabId = oracleTabId,
                fullPrompt = fullPrompt,
                baseline = baseline,
                restoreFocusTabId = if (!weVisiblySwitched && targetTabId != oracleTabId) targetTabId else null
            )

            // Fallback: if background submission/verification failed, switch visibly for this one call and retry
            if (!submitResult.first && useBackgroundFirst && !weVisiblySwitched) {
                _state.update {
                    val msg = "Background relay failed, switching to Oracle tab…"
                    it.copy(currentActionLabel = msg, oracleRelayStatus = msg)
                }
                weVisiblySwitched = true
                withContext(Dispatchers.Main) {
                    tabNavigator.switchToTabById(oracleTabId)
                }
                delay(280L)
                webViewController.waitForOracleReady(oracleTabId, maxWaitMs = 10_000L)
                webViewController.ensureRuntimeInjected(oracleTabId)
                baseline = webViewController.oracleSnapshot(oracleTabId)
                submitResult = submitAndVerifyOracle(
                    oracleTabId = oracleTabId,
                    fullPrompt = fullPrompt,
                    baseline = baseline,
                    restoreFocusTabId = null
                )
            }

            if (!submitResult.first) {
                return OracleRelayOutcome(success = false, error = submitResult.second)
            }

            webViewController.clearHighlight(oracleTabId)

            // Poll until completion: unchanged text >= 2.5s AND no generating indicator AND elapsed >= 3s
            val timeoutSec = settingsRepository.settings.value.oracleTimeoutSec.coerceIn(30, 300)
            val timeoutMs = timeoutSec * 1000L
            val bgGraceMs = 30_000L
            val pollStartMs = System.currentTimeMillis()

            var lastSeenText = ""
            var lastChangeMs = pollStartMs
            var sawNewResponse = false
            var sawAnyActivity = false
            var lastSendRecheckMs = 0L
            var everPartial = false

            while (true) {
                currentCoroutineContext().ensureActive()
                val now = System.currentTimeMillis()
                val elapsedMs = now - pollStartMs
                val elapsedSec = (elapsedMs / 1000L).toInt()

                _state.update {
                    val statusMsg = "Waiting for Oracle answer… ${elapsedSec}s"
                    it.copy(
                        currentActionLabel = statusMsg,
                        oracleRelayStatus = statusMsg
                    )
                }

                val poll = webViewController.oraclePollState(oracleTabId, baseline)

                if (poll.clickedContinue) {
                    sawAnyActivity = true
                    lastChangeMs = System.currentTimeMillis()
                    _state.update {
                        val msg = "Clicked Continue generating… ${elapsedSec}s"
                        it.copy(currentActionLabel = msg, oracleRelayStatus = msg)
                    }
                }

                if (poll.isNewResponse && poll.lastAssistantText.isNotBlank()) {
                    sawNewResponse = true
                    sawAnyActivity = true
                    if (poll.lastAssistantText != lastSeenText) {
                        lastSeenText = poll.lastAssistantText
                        lastChangeMs = System.currentTimeMillis()
                    }
                }

                if (poll.isGenerating) {
                    sawAnyActivity = true
                    lastChangeMs = System.currentTimeMillis()
                }

                // Send re-check: if nothing is happening and the question is still
                // sitting in the composer, the send click missed. Re-check the send
                // button and tap it again (every 10s, background or visible).
                if (!sawAnyActivity && elapsedMs >= 10_000L && elapsedMs - lastSendRecheckMs >= 10_000L) {
                    lastSendRecheckMs = elapsedMs
                    val recheck = webViewController.oracleVerifySubmitted(oracleTabId, baseline)
                    if (!recheck.submitted && !recheck.composerCleared) {
                        val restoreId = if (!weVisiblySwitched && targetTabId != oracleTabId) targetTabId else null
                        val retryRes = webViewController.oracleSubmit(
                            tabId = oracleTabId,
                            text = fullPrompt,
                            method = "click_only",
                            restoreFocusTabId = restoreId
                        ) { btnDesc ->
                            val msg = "Re-tapping Oracle send: $btnDesc"
                            _state.update { it.copy(currentActionLabel = msg, oracleRelayStatus = msg) }
                        }
                        if (retryRes.debugButton.isNotBlank()) {
                            val msg = "Re-sent (${retryRes.methodUsed}): ${retryRes.debugButton}"
                            _state.update { it.copy(currentActionLabel = msg, oracleRelayStatus = msg) }
                        }
                    } else if (recheck.submitted) {
                        sawAnyActivity = true
                    }
                }

                // Background stall fallback: if 12s elapsed in background mode with zero generating
                // indicator and zero response text, bring Oracle tab to front to wake up any throttled site
                if (useBackgroundFirst && !weVisiblySwitched && !sawAnyActivity && elapsedMs >= bgGraceMs) {
                    _state.update {
                        val msg = "Background relay failed, switching to Oracle tab…"
                        it.copy(currentActionLabel = msg, oracleRelayStatus = msg)
                    }
                    weVisiblySwitched = true
                    withContext(Dispatchers.Main) {
                        tabNavigator.switchToTabById(oracleTabId)
                    }
                    delay(350L)
                    // Check if submission hadn't really triggered while hidden; if so, submit once visibly
                    val checkAfterWake = webViewController.oracleVerifySubmitted(oracleTabId, baseline)
                    if (!checkAfterWake.submitted) {
                        baseline = webViewController.oracleSnapshot(oracleTabId)
                        submitAndVerifyOracle(oracleTabId, fullPrompt, baseline, restoreFocusTabId = null)
                    }
                    lastChangeMs = System.currentTimeMillis()
                    continue
                }

                val stableForMs = System.currentTimeMillis() - lastChangeMs
                if (elapsedMs >= 3000L && sawNewResponse && lastSeenText.isNotBlank() && !poll.isGenerating && stableForMs >= 2500L) {
                    break
                }

                if (elapsedMs >= timeoutMs) {
                    everPartial = true
                    break
                }

                delay(650L)
            }

            if (lastSeenText.isBlank()) {
                return OracleRelayOutcome(
                    success = false,
                    error = if (everPartial) {
                        "Oracle timed out after ${timeoutSec}s with no detectable response."
                    } else {
                        "Oracle returned an empty answer. Make sure you are logged in and the chat is ready."
                    }
                )
            }

            val finalText = if (everPartial) {
                "$lastSeenText\n\n[Partial response — Oracle timeout (${timeoutSec}s) reached]"
            } else {
                lastSeenText
            }

            _state.update {
                val statusLabel = when {
                    weVisiblySwitched && isAutonomousRun ->
                        "Got answer (${formatCount(finalText.length)} chars), returning to tab #${targetTabIndex + 1}"
                    isAutonomousRun ->
                        "Got answer (${formatCount(finalText.length)} chars), filling…"
                    else ->
                        "Got Oracle answer (${formatCount(finalText.length)} chars)"
                }
                it.copy(
                    currentActionLabel = statusLabel,
                    oracleRelayStatus = statusLabel,
                    lastOracleAnswer = finalText,
                    oracleAnswerPartial = everPartial
                )
            }

            return OracleRelayOutcome(success = true, answer = finalText, partial = everPartial)
        } finally {
            withContext(NonCancellable) {
                runCatching { webViewController.clearHighlight(oracleTabId) }
                // Only switch back if WE visibly switched away AND user is still on the Oracle tab
                if (weVisiblySwitched && tabNavigator.getActiveTabId() == oracleTabId) {
                    withContext(Dispatchers.Main) {
                        tabNavigator.switchToTabById(targetTabId)
                    }
                    delay(180L)
                }
            }
        }
    }

    private suspend fun submitAndVerifyOracle(
        oracleTabId: String,
        fullPrompt: String,
        baseline: OracleBaseline,
        restoreFocusTabId: String? = null
    ): Pair<Boolean, String> {
        var lastDebugBtn = ""
        val firstSubmit = webViewController.oracleSubmit(
            tabId = oracleTabId,
            text = fullPrompt,
            method = "auto",
            restoreFocusTabId = restoreFocusTabId
        ) { btnDesc ->
            lastDebugBtn = btnDesc
            val msg = "Oracle send: $btnDesc"
            _state.update { it.copy(currentActionLabel = msg, oracleRelayStatus = msg) }
        }
        if (firstSubmit.debugButton.isNotBlank()) lastDebugBtn = firstSubmit.debugButton
        if (!firstSubmit.ok) {
            return false to firstSubmit.message
        }
        if (lastDebugBtn.isNotBlank()) {
            val sentMsg = "Oracle (${firstSubmit.methodUsed}): $lastDebugBtn"
            _state.update { it.copy(currentActionLabel = sentMsg, oracleRelayStatus = sentMsg) }
        }

        delay(520L)
        var verified = webViewController.oracleVerifySubmitted(oracleTabId, baseline)
        if (!verified.submitted && verified.composerCleared) {
            // Composer emptied: question almost certainly submitted, verification just
            // couldn't see evidence (virtualized list / icon-only stop button).
            // Poll for the answer instead of re-typing (which would double-send).
            return true to "Submitted (unverified, polling)"
        }
        if (!verified.submitted) {
            // Ordered fallbacks: if native_touch didn't verify, try JS click then Enter; otherwise try native click then Enter.
            val fallbacks = when (firstSubmit.methodUsed) {
                "native_touch" -> listOf("js_click", "enter")
                "enter", "native_enter" -> listOf("click_only", "js_click")
                else -> listOf("click_only", "enter")
            }
            for (altMethod in fallbacks) {
                val retryLabel = if (lastDebugBtn.isNotBlank()) {
                    "Retrying Oracle ($altMethod): $lastDebugBtn"
                } else {
                    "Retrying Oracle submit ($altMethod)…"
                }
                _state.update { it.copy(currentActionLabel = retryLabel, oracleRelayStatus = retryLabel) }
                val retrySubmit = webViewController.oracleSubmit(
                    tabId = oracleTabId,
                    text = fullPrompt,
                    method = altMethod,
                    restoreFocusTabId = restoreFocusTabId
                ) { btnDesc ->
                    lastDebugBtn = btnDesc
                }
                if (retrySubmit.debugButton.isNotBlank()) lastDebugBtn = retrySubmit.debugButton
                delay(520L)
                verified = webViewController.oracleVerifySubmitted(oracleTabId, baseline)
                if (verified.submitted || verified.composerCleared) {
                    return true to "Submitted via $altMethod"
                }
            }
            val btnSuffix = if (lastDebugBtn.isNotBlank()) " [btn: $lastDebugBtn]" else ""
            return false to "Could not verify message submission on the Oracle tab.$btnSuffix"
        }
        return true to "Submitted"
    }

    private suspend fun runLoop(task: String, startTimeMs: Long) {
        val memoryNotes = mutableListOf<String>()
        val steps = mutableListOf<AgentStepRecord>()
        var olderStepsSummary = ""
        val loopCounts = mutableMapOf<String, Int>()

        var stepNumber = 0
        var stepBudget = settingsRepository.settings.value.stepBudget
        var forceScreenshotNext = false
        var forceEscalateNext = false
        var consecutiveStepFailures = 0
        var loopWarning: String? = null
        var lastUserReply: String? = null
        var lastOracleObservation: String? = null
        var fastModelExhausted = false
        var smartModelExhausted = false
        var lastObservedUrl = ""

        while (true) {
            if (stepNumber >= stepBudget) {
                val progressSummary = buildProgressReport(steps, memoryNotes)
                val deferred = CompletableDeferred<Int>()
                budgetContinueDeferred = deferred
                _state.update {
                    it.copy(status = AgentRunStatus.BUDGET_REACHED, currentActionLabel = "", summary = progressSummary)
                }
                val added = deferred.await()
                stepBudget += added
                _state.update {
                    it.copy(status = AgentRunStatus.RUNNING, stepBudget = stepBudget, streamingText = "Continuing task…")
                }
            }

            stepNumber++
            val stepStartMs = System.currentTimeMillis()
            val settings = settingsRepository.settings.value
            val apiKey = settingsRepository.getApiKey()
            val activeTabId = tabNavigator.getActiveTabId()
            val hasOracleTab = tabNavigator.getOracleTabId() != null

            _state.update { it.copy(stepCount = stepNumber, stepBudget = stepBudget, currentActionLabel = "Observing page…") }
            val snapshot = webViewController.observePage(activeTabId)

            val isNewPage = snapshot.url.isNotBlank() && snapshot.url != lastObservedUrl
            lastObservedUrl = snapshot.url

            val shouldAttachScreenshot = when (settings.screenshotMode) {
                ScreenshotMode.ALWAYS -> true
                ScreenshotMode.NEVER -> false
                ScreenshotMode.AUTO -> forceScreenshotNext ||
                    snapshot.isCanvasHeavy ||
                    snapshot.isSparseDom ||
                    consecutiveStepFailures >= 2
            }
            forceScreenshotNext = false

            val screenshotB64 = if (shouldAttachScreenshot) {
                _state.update { it.copy(currentActionLabel = "Capturing visual snapshot…") }
                webViewController.captureCompressedScreenshotBase64(activeTabId)
            } else null

            if (steps.size > 6) {
                val older = steps.dropLast(5)
                olderStepsSummary = older.joinToString(" -> ") { s ->
                    "S${s.stepNumber}:${s.actionTypes.joinToString("+")}(${if (s.success) "ok" else "err"})"
                }.take(650)
            }

            val systemPrompt = AgentPromptBuilder.buildSystemPrompt(
                oracleRelayMode = settings.oracleRelayMode,
                hasOracleTab = hasOracleTab
            )

            val userPrompt = AgentPromptBuilder.buildStepPrompt(
                task = task,
                stepNumber = stepNumber,
                stepBudget = stepBudget,
                tabs = tabNavigator.getTabs(),
                activeTabIndex = tabNavigator.getActiveTabIndex(),
                snapshot = snapshot,
                recentSteps = steps,
                olderStepsSummary = olderStepsSummary,
                memoryNotes = memoryNotes,
                loopWarning = loopWarning,
                lastUserReply = lastUserReply,
                lastOracleObservation = lastOracleObservation
            )
            loopWarning = null
            lastUserReply = null
            lastOracleObservation = null

            val wantEscalation = forceEscalateNext ||
                consecutiveStepFailures >= 2 ||
                (snapshot.isSparseDom && snapshot.isCanvasHeavy)
            forceEscalateNext = false

            val primaryModel = when {
                wantEscalation && !smartModelExhausted -> settings.smartModel
                !fastModelExhausted -> settings.fastModel
                !smartModelExhausted -> settings.smartModel
                else -> settings.fastModel
            }
            val fallbackModel = if (primaryModel == settings.fastModel) settings.smartModel else settings.fastModel

            var modelUsed = primaryModel
            var isEscalatedStep = modelUsed == settings.smartModel
            _state.update {
                it.copy(
                    activeModel = modelUsed,
                    escalated = isEscalatedStep,
                    currentActionLabel = if (isEscalatedStep) "Thinking (Smart model)…" else "Thinking…",
                    streamingText = ""
                )
            }

            val callResult = try {
                geminiClient.decideNextStep(
                    apiKey = apiKey,
                    model = primaryModel,
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    screenshotBase64 = screenshotB64,
                    onStreamingStatus = { live -> _state.update { it.copy(streamingText = live) } }
                )
            } catch (_: QuotaExceededException) {
                if (primaryModel == settings.fastModel) fastModelExhausted = true else smartModelExhausted = true
                val resetIn = settingsRepository.hoursMinutesUntilPacificMidnight()

                if (fallbackModel != primaryModel &&
                    ((fallbackModel == settings.smartModel && !smartModelExhausted) ||
                        (fallbackModel == settings.fastModel && !fastModelExhausted))
                ) {
                    modelUsed = fallbackModel
                    isEscalatedStep = modelUsed == settings.smartModel
                    val notice = "$primaryModel hit rate/quota limit. Auto-switched to $fallbackModel (resets midnight Pacific, in $resetIn)."
                    _state.update {
                        it.copy(
                            activeModel = modelUsed,
                            escalated = isEscalatedStep,
                            quotaNotice = notice,
                            streamingText = "Switching to $fallbackModel…"
                        )
                    }
                    try {
                        geminiClient.decideNextStep(
                            apiKey = apiKey,
                            model = fallbackModel,
                            systemPrompt = systemPrompt,
                            userPrompt = userPrompt,
                            screenshotBase64 = screenshotB64,
                            onStreamingStatus = { live -> _state.update { it.copy(streamingText = live) } }
                        )
                    } catch (_: QuotaExceededException) {
                        _state.update {
                            it.copy(
                                status = AgentRunStatus.ERROR,
                                currentActionLabel = "",
                                errorMessage = "Both $primaryModel and $fallbackModel hit their Gemini API quota limits (HTTP 429). Free-tier daily quotas reset at midnight Pacific Time (in $resetIn)."
                            )
                        }
                        return
                    }
                } else {
                    _state.update {
                        it.copy(
                            status = AgentRunStatus.ERROR,
                            currentActionLabel = "",
                            errorMessage = "$primaryModel hit its Gemini API quota limit (HTTP 429). Free-tier daily quotas reset at midnight Pacific Time (in $resetIn)."
                        )
                    }
                    return
                }
            }

            settingsRepository.recordApiUsage(modelUsed, callResult.totalTokens)
            _state.update {
                it.copy(
                    requestsThisRun = it.requestsThisRun + 1,
                    tokensThisRun = it.tokensThisRun + callResult.totalTokens,
                    streamingText = callResult.decision.status.ifBlank { it.streamingText }
                )
            }

            val decision = callResult.decision
            if (decision.needsEscalation) forceEscalateNext = true
            if (!decision.memoryNote.isNullOrBlank()) memoryNotes.add(decision.memoryNote.trim().take(400))

            val actions = decision.actions
            if (actions.isEmpty()) {
                consecutiveStepFailures++
                steps.add(
                    AgentStepRecord(
                        stepNumber, modelUsed, decision.status.ifBlank { "No actions returned" },
                        emptyList(), listOf("No action decided"),
                        "Model returned empty action list; re-observing.", false,
                        System.currentTimeMillis() - stepStartMs
                    )
                )
                _state.update { it.copy(steps = steps.toList()) }
                continue
            }

            val batchSig = "${snapshot.url.substringBefore('#')}|${actions.joinToString(",") { it.signature() }}"
            val repeatCount = (loopCounts[batchSig] ?: 0) + 1
            loopCounts[batchSig] = repeatCount
            if (repeatCount >= 3) {
                loopWarning = "You repeated the exact same action (${actions.first().humanLabel()}) 3 times on ${snapshot.url} without progress. Try a completely different element, scroll, URL, or approach."
                forceEscalateNext = true
                loopCounts[batchSig] = 0
            }

            // Natural Interaction: brief proportional reading pause when landing on a brand-new page
            val liveSettings = settingsRepository.settings.value
            val naturalOn = liveSettings.naturalInteraction
            val speed = liveSettings.interactionSpeed
            val firstActionType = actions.first().type.lowercase().trim()
            if (naturalOn && isNewPage && firstActionType !in setOf("done", "ask_oracle", "ask_user", "screenshot", "extract")) {
                val readPause = computeReadingPauseMs(snapshot.text.length, speed)
                if (readPause > 0L) {
                    _state.update { it.copy(currentActionLabel = "Reading page…") }
                    delay(readPause)
                }
            }

            val executedDescriptions = mutableListOf<String>()
            val executedTypes = mutableListOf<String>()
            val outcomeParts = mutableListOf<String>()
            var batchAllSucceeded = true
            var shouldWaitSettle = false

            for ((actionIdx, action) in actions.withIndex()) {
                currentCoroutineContext().ensureActive()
                val type = action.type.lowercase().trim()
                val label = action.humanLabel()
                executedTypes.add(type)
                executedDescriptions.add(label)

                // Natural Interaction: randomized think-pause between batched actions
                if (naturalOn && actionIdx > 0 && type !in setOf("done", "extract", "screenshot")) {
                    val pauseMs = computeInterActionPauseMs(type, speed)
                    delay(pauseMs)
                }

                _state.update { it.copy(currentActionLabel = label) }

                when (type) {
                    "done" -> {
                        val finalSummary = action.summary?.takeIf { it.isNotBlank() }
                            ?: decision.status.ifBlank { "Task completed." }
                        steps.add(
                            AgentStepRecord(
                                stepNumber, modelUsed, decision.status.ifBlank { "Completed" },
                                executedTypes, executedDescriptions, "Done", true,
                                System.currentTimeMillis() - stepStartMs
                            )
                        )
                        webViewController.clearHighlight(tabNavigator.getActiveTabId())
                        _state.update {
                            it.copy(
                                status = AgentRunStatus.COMPLETED,
                                steps = steps.toList(),
                                summary = finalSummary,
                                currentActionLabel = "",
                                oracleRelayStatus = "",
                                elapsedMs = System.currentTimeMillis() - startTimeMs
                            )
                        }
                        tabNavigator.onAgentTaskCompleted(task, finalSummary)
                        return
                    }

                    "ask_oracle" -> {
                        val relayMode = settingsRepository.settings.value.oracleRelayMode
                        val questionText = action.question?.trim().orEmpty()
                        if (relayMode == OracleRelayMode.NEVER) {
                            batchAllSucceeded = false
                            lastOracleObservation = "ORACLE ERROR: Oracle relay is disabled in Settings. Answer the question directly yourself."
                            outcomeParts.add("Oracle disabled in Settings")
                            break
                        }
                        if (questionText.isBlank()) {
                            batchAllSucceeded = false
                            lastOracleObservation = "ORACLE ERROR: Empty question passed to ask_oracle."
                            outcomeParts.add("Empty Oracle question")
                            break
                        }

                        val relayTargetTabId = tabNavigator.getActiveTabId()
                        val outcome = executeOracleRelay(
                            question = questionText,
                            context = action.context,
                            isAutonomousRun = true
                        )
                        // Background relay is invisible, so the user may have switched
                        // tabs during the wait. Return to the task's tab before acting.
                        if (tabNavigator.getActiveTabId() != relayTargetTabId) {
                            withContext(Dispatchers.Main) {
                                tabNavigator.switchToTabById(relayTargetTabId)
                            }
                            delay(220L)
                        }
                        if (outcome.success) {
                            val header = if (outcome.partial) "ORACLE ANSWER (PARTIAL - TIMEOUT):" else "ORACLE ANSWER:"
                            lastOracleObservation = "$header\n${outcome.answer}"
                            memoryNotes.add("Oracle Q(${questionText.take(60)}): ${outcome.answer.take(900)}")
                            outcomeParts.add("Got Oracle answer (${formatCount(outcome.answer.length)} chars)")
                        } else {
                            batchAllSucceeded = false
                            lastOracleObservation = "ORACLE ERROR: ${outcome.error}\nYou may retry ask_oracle once or fall back to solving it directly yourself."
                            _state.update { it.copy(oracleError = outcome.error) }
                            outcomeParts.add("Oracle failed: ${outcome.error.take(90)}")
                        }
                        break
                    }

                    "ask_user" -> {
                        val question = action.question?.takeIf { it.isNotBlank() }
                            ?: "Additional input is needed to continue."
                        val replyDeferred = CompletableDeferred<String>()
                        userReplyDeferred = replyDeferred
                        _state.update {
                            it.copy(
                                status = AgentRunStatus.WAITING_FOR_USER,
                                pendingQuestion = question,
                                currentActionLabel = "Waiting for your reply…"
                            )
                        }
                        val reply = replyDeferred.await()
                        lastUserReply = reply
                        memoryNotes.add("User answered \"$question\": $reply")
                        outcomeParts.add("User replied")
                        _state.update {
                            it.copy(
                                status = AgentRunStatus.RUNNING,
                                pendingQuestion = null,
                                streamingText = "Continuing with your input…"
                            )
                        }
                        break
                    }

                    "screenshot" -> {
                        forceScreenshotNext = true
                        outcomeParts.add("Scheduled screenshot capture")
                        break
                    }

                    "navigate" -> {
                        val targetUrl = action.url?.trim().orEmpty()
                        if (targetUrl.startsWith("http://") || targetUrl.startsWith("https://")) {
                            tabNavigator.navigateActiveTab(targetUrl)
                            outcomeParts.add("Navigated to $targetUrl")
                            shouldWaitSettle = true
                        } else {
                            batchAllSucceeded = false
                            outcomeParts.add("Invalid URL: $targetUrl")
                        }
                        break
                    }

                    "back" -> {
                        val ok = webViewController.goBack(tabNavigator.getActiveTabId())
                        outcomeParts.add(if (ok) "Went back" else "Cannot go back")
                        if (!ok) batchAllSucceeded = false
                        shouldWaitSettle = ok
                        break
                    }

                    "forward" -> {
                        val ok = webViewController.goForward(tabNavigator.getActiveTabId())
                        outcomeParts.add(if (ok) "Went forward" else "Cannot go forward")
                        if (!ok) batchAllSucceeded = false
                        shouldWaitSettle = ok
                        break
                    }

                    "reload" -> {
                        webViewController.reload(tabNavigator.getActiveTabId())
                        outcomeParts.add("Reloaded page")
                        shouldWaitSettle = true
                        break
                    }

                    "new_tab" -> {
                        val targetUrl = action.url?.trim().orEmpty().ifBlank { "https://www.google.com" }
                        tabNavigator.openNewTabAndSwitch(targetUrl)
                        outcomeParts.add("Opened new tab: $targetUrl")
                        shouldWaitSettle = true
                        break
                    }

                    "switch_tab" -> {
                        val idx = action.tabIndex ?: 0
                        val ok = tabNavigator.switchToTab(idx)
                        outcomeParts.add(if (ok) "Switched to tab #$idx" else "Tab #$idx does not exist")
                        if (!ok) batchAllSucceeded = false
                        break
                    }

                    "close_tab" -> {
                        val ok = tabNavigator.closeActiveTab()
                        outcomeParts.add(if (ok) "Closed tab" else "Cannot close last tab")
                        break
                    }

                    "wait_for" -> {
                        val query = action.selectorOrText.orEmpty()
                        val found = webViewController.waitForMatch(tabNavigator.getActiveTabId(), query, action.timeoutMs ?: 4000)
                        outcomeParts.add(if (found) "Found \"$query\"" else "Timed out waiting for \"$query\"")
                        if (!found) {
                            batchAllSucceeded = false
                            break
                        }
                    }

                    "click" -> {
                        val elId = action.elementId
                        if (elId == null) {
                            batchAllSucceeded = false
                            outcomeParts.add("Missing element_id for click")
                            break
                        }
                        val metaRaw = if (settingsRepository.settings.value.confirmBeforeSubmit || naturalOn) {
                            webViewController.getElementMeta(tabNavigator.getActiveTabId(), elId)
                        } else null
                        val isSubmitClick = looksLikeFinalSubmit(label, metaRaw)

                        if (settingsRepository.settings.value.confirmBeforeSubmit && isSubmitClick) {
                            val confirmDeferred = CompletableDeferred<Boolean>()
                            submitConfirmDeferred = confirmDeferred
                            _state.update {
                                it.copy(
                                    status = AgentRunStatus.CONFIRMING_SUBMIT,
                                    pendingSubmitDescription = "$label (element #$elId)"
                                )
                            }
                            val approved = confirmDeferred.await()
                            _state.update {
                                it.copy(status = AgentRunStatus.RUNNING, pendingSubmitDescription = null)
                            }
                            if (!approved) {
                                outcomeParts.add("User cancelled submit action")
                                memoryNotes.add("User declined to execute: $label")
                                break
                            }
                        }

                        if (naturalOn && isSubmitClick) {
                            // Longer natural hesitation before submit-type clicks
                            delay(
                                when (speed) {
                                    InteractionSpeed.FAST -> Random.nextLong(220L, 420L)
                                    InteractionSpeed.NATURAL -> Random.nextLong(420L, 820L)
                                    InteractionSpeed.SLOW -> Random.nextLong(700L, 1200L)
                                }
                            )
                        }

                        val res = if (naturalOn) {
                            webViewController.executeClickNatural(tabNavigator.getActiveTabId(), elId, speed)
                        } else {
                            val jsPayload = buildJsonObject {
                                put("type", "click")
                                put("elementId", elId)
                            }.toString()
                            webViewController.executeJsAction(tabNavigator.getActiveTabId(), jsPayload)
                        }
                        outcomeParts.add(res.message)
                        if (!res.ok) {
                            batchAllSucceeded = false
                            break
                        }
                        shouldWaitSettle = true
                    }

                    "type" -> {
                        val elId = action.elementId
                        if (elId == null) {
                            batchAllSucceeded = false
                            outcomeParts.add("Missing element_id for type")
                            break
                        }
                        val textToType = action.text.orEmpty()
                        val pressEnter = action.pressEnter == true

                        val res = if (naturalOn) {
                            webViewController.executeTypeNatural(
                                tabId = tabNavigator.getActiveTabId(),
                                elementId = elId,
                                text = textToType,
                                pressEnter = pressEnter,
                                speed = speed,
                                onProgress = { progMsg ->
                                    _state.update { it.copy(currentActionLabel = progMsg) }
                                }
                            )
                        } else {
                            val jsPayload = buildJsonObject {
                                put("type", "type")
                                put("elementId", elId)
                                put("text", textToType)
                                put("pressEnter", pressEnter)
                            }.toString()
                            webViewController.executeJsAction(tabNavigator.getActiveTabId(), jsPayload)
                        }
                        outcomeParts.add(res.message)
                        if (!res.ok) {
                            batchAllSucceeded = false
                            break
                        }
                        if (pressEnter) {
                            shouldWaitSettle = true
                            break
                        }
                    }

                    "select" -> {
                        val elId = action.elementId
                        if (elId == null) {
                            batchAllSucceeded = false
                            outcomeParts.add("Missing element_id for select")
                            break
                        }
                        val jsPayload = buildJsonObject {
                            put("type", "select")
                            put("elementId", elId)
                            put("value", action.value.orEmpty())
                        }.toString()
                        val res = webViewController.executeJsAction(tabNavigator.getActiveTabId(), jsPayload)
                        outcomeParts.add(res.message)
                        if (!res.ok) {
                            batchAllSucceeded = false
                            break
                        }
                        shouldWaitSettle = true
                    }

                    "check" -> {
                        val elId = action.elementId
                        if (elId == null) {
                            batchAllSucceeded = false
                            outcomeParts.add("Missing element_id for check")
                            break
                        }
                        val jsPayload = buildJsonObject {
                            put("type", "check")
                            put("elementId", elId)
                            put("checked", action.checked != false)
                        }.toString()
                        val res = webViewController.executeJsAction(tabNavigator.getActiveTabId(), jsPayload)
                        outcomeParts.add(res.message)
                        if (!res.ok) {
                            batchAllSucceeded = false
                            break
                        }
                    }

                    "scroll" -> {
                        val dir = action.direction ?: "down"
                        val amt = action.amount ?: "medium"
                        val res = if (naturalOn) {
                            webViewController.executeScrollNatural(tabNavigator.getActiveTabId(), dir, amt, speed)
                        } else {
                            val jsPayload = buildJsonObject {
                                put("type", "scroll")
                                put("direction", dir)
                                put("amount", amt)
                            }.toString()
                            webViewController.executeJsAction(tabNavigator.getActiveTabId(), jsPayload)
                        }
                        outcomeParts.add(res.message)
                        shouldWaitSettle = true
                    }

                    "scroll_to" -> {
                        val elId = action.elementId
                        if (elId == null) {
                            batchAllSucceeded = false
                            outcomeParts.add("Missing element_id for scroll_to")
                            break
                        }
                        val jsPayload = buildJsonObject {
                            put("type", "scroll_to")
                            put("elementId", elId)
                        }.toString()
                        val res = webViewController.executeJsAction(tabNavigator.getActiveTabId(), jsPayload)
                        outcomeParts.add(res.message)
                        if (!res.ok) {
                            batchAllSucceeded = false
                            break
                        }
                    }

                    "extract" -> {
                        val what = action.what.orEmpty()
                        val jsPayload = buildJsonObject {
                            put("type", "extract")
                            put("what", what)
                        }.toString()
                        val res = webViewController.executeJsAction(tabNavigator.getActiveTabId(), jsPayload)
                        if (res.ok && !res.data.isNullOrBlank()) {
                            memoryNotes.add("Extracted ($what): ${res.data.take(1200)}")
                        }
                        outcomeParts.add(res.message)
                    }

                    else -> outcomeParts.add("Skipped unknown action: $type")
                }
            }

            if (batchAllSucceeded) consecutiveStepFailures = 0 else consecutiveStepFailures++
            if (shouldWaitSettle) webViewController.waitForPageSettle(tabNavigator.getActiveTabId(), maxWaitMs = 3200L)

            steps.add(
                AgentStepRecord(
                    stepNumber = stepNumber,
                    modelUsed = modelUsed,
                    statusText = decision.status.ifBlank { executedDescriptions.firstOrNull().orEmpty() },
                    actionTypes = executedTypes,
                    actionDescriptions = executedDescriptions,
                    outcome = outcomeParts.joinToString(" | ").ifBlank { "Executed" },
                    success = batchAllSucceeded,
                    durationMs = System.currentTimeMillis() - stepStartMs
                )
            )
            _state.update { it.copy(steps = steps.toList()) }
        }
    }

    private fun computeReadingPauseMs(textLength: Int, speed: InteractionSpeed): Long {
        val base = when (speed) {
            InteractionSpeed.FAST -> 140L + (textLength / 18L)
            InteractionSpeed.NATURAL -> 260L + (textLength / 7L)
            InteractionSpeed.SLOW -> 420L + (textLength / 4L)
        }
        val cap = when (speed) {
            InteractionSpeed.FAST -> 450L
            InteractionSpeed.NATURAL -> 1500L
            InteractionSpeed.SLOW -> 2600L
        }
        val jitter = Random.nextLong(-60L, 140L)
        return (base + jitter).coerceIn(100L, cap)
    }

    private fun computeInterActionPauseMs(actionType: String, speed: InteractionSpeed): Long {
        val isFieldEdit = actionType == "type" || actionType == "select" || actionType == "check"
        return when (speed) {
            InteractionSpeed.FAST -> if (isFieldEdit) Random.nextLong(140L, 320L) else Random.nextLong(180L, 380L)
            InteractionSpeed.NATURAL -> if (isFieldEdit) Random.nextLong(320L, 780L) else Random.nextLong(420L, 1100L)
            InteractionSpeed.SLOW -> if (isFieldEdit) Random.nextLong(620L, 1250L) else Random.nextLong(780L, 1650L)
        }
    }

    private fun looksLikeFinalSubmit(actionLabel: String, metaJson: String?): Boolean {
        val metaText = runCatching {
            if (metaJson.isNullOrBlank() || !metaJson.startsWith("{")) ""
            else {
                val obj = json.parseToJsonElement(metaJson).jsonObject
                val type = obj["type"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val label = obj["label"]?.jsonPrimitive?.contentOrNull.orEmpty()
                "$type $label"
            }
        }.getOrDefault("")
        val combined = "$actionLabel $metaText".lowercase()
        val keywords = listOf(
            "submit", "pay", "checkout", "purchase", "place order", "buy now",
            "confirm order", "complete order", "send message", "post", "delete account",
            "پرداخت", "ثبت نهایی", "تکمیل خرید", "تایید نهایی", "ارسال نهایی"
        )
        return keywords.any { combined.contains(it) }
    }

    private fun buildProgressReport(steps: List<AgentStepRecord>, memoryNotes: List<String>): String {
        val sb = StringBuilder()
        sb.appendLine("Reached the configured step budget (${steps.size} steps).")
        if (memoryNotes.isNotEmpty()) {
            sb.appendLine("\nCollected findings so far:")
            memoryNotes.takeLast(6).forEach { sb.appendLine("• $it") }
        }
        steps.lastOrNull()?.let {
            sb.appendLine("\nLast action: ${it.actionDescriptions.joinToString(", ")} (${it.outcome})")
        }
        return sb.toString().trim()
    }

    private fun formatCount(n: Int): String = NumberFormat.getIntegerInstance(Locale.US).format(n)
}
