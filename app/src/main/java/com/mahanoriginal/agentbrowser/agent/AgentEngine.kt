package com.mahanoriginal.agentbrowser.agent

import com.mahanoriginal.agentbrowser.browser.WebViewController
import com.mahanoriginal.agentbrowser.data.BrowserTab
import com.mahanoriginal.agentbrowser.data.ScreenshotMode
import com.mahanoriginal.agentbrowser.data.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

interface AgentTabNavigator {
    fun getTabs(): List<BrowserTab>
    fun getActiveTabIndex(): Int
    fun getActiveTabId(): String
    fun navigateActiveTab(url: String)
    fun openNewTabAndSwitch(url: String): String
    fun switchToTab(index: Int): Boolean
    fun closeActiveTab(): Boolean
    fun onAgentTaskCompleted(task: String, summary: String)
}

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
                webViewController.clearHighlight(tabNavigator.getActiveTabId())
                _state.update {
                    if (it.status == AgentRunStatus.RUNNING ||
                        it.status == AgentRunStatus.WAITING_FOR_USER ||
                        it.status == AgentRunStatus.CONFIRMING_SUBMIT
                    ) {
                        it.copy(status = AgentRunStatus.IDLE, currentActionLabel = "", streamingText = "")
                    } else it
                }
            } catch (e: Exception) {
                webViewController.clearHighlight(tabNavigator.getActiveTabId())
                _state.update {
                    it.copy(
                        status = AgentRunStatus.ERROR,
                        currentActionLabel = "",
                        errorMessage = e.message ?: "Unexpected agent error."
                    )
                }
            } finally {
                timerJob?.cancel()
            }
        }
    }

    fun stop() {
        userReplyDeferred?.cancel()
        submitConfirmDeferred?.cancel()
        budgetContinueDeferred?.cancel()
        runJob?.cancel()
        timerJob?.cancel()
        val tabId = runCatching { tabNavigator.getActiveTabId() }.getOrNull()
        if (tabId != null) scope.launch { webViewController.clearHighlight(tabId) }
        _state.update {
            if (it.status == AgentRunStatus.RUNNING ||
                it.status == AgentRunStatus.WAITING_FOR_USER ||
                it.status == AgentRunStatus.CONFIRMING_SUBMIT ||
                it.status == AgentRunStatus.BUDGET_REACHED
            ) {
                it.copy(
                    status = AgentRunStatus.IDLE,
                    currentActionLabel = "",
                    streamingText = "",
                    pendingQuestion = null,
                    pendingSubmitDescription = null
                )
            } else it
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
        var fastModelExhausted = false
        var smartModelExhausted = false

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

            _state.update { it.copy(stepCount = stepNumber, stepBudget = stepBudget, currentActionLabel = "Observing page…") }
            val snapshot = webViewController.observePage(activeTabId)

            val shouldAttachScreenshot = when (settings.screenshotMode) {
                ScreenshotMode.ALWAYS -> true
                ScreenshotMode.NEVER -> forceScreenshotNext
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
                lastUserReply = lastUserReply
            )
            loopWarning = null
            lastUserReply = null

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
                    systemPrompt = AgentPromptBuilder.SYSTEM_PROMPT,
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
                            systemPrompt = AgentPromptBuilder.SYSTEM_PROMPT,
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
                forceEscalateNext = true
                delay(600)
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

            val executedDescriptions = mutableListOf<String>()
            val executedTypes = mutableListOf<String>()
            val outcomeParts = mutableListOf<String>()
            var batchAllSucceeded = true
            var shouldWaitSettle = false

            for (action in actions) {
                val type = action.type.lowercase().trim()
                val label = action.humanLabel()
                executedTypes.add(type)
                executedDescriptions.add(label)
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
                                elapsedMs = System.currentTimeMillis() - startTimeMs
                            )
                        }
                        tabNavigator.onAgentTaskCompleted(task, finalSummary)
                        return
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
                        if (settingsRepository.settings.value.confirmBeforeSubmit) {
                            val metaRaw = webViewController.getElementMeta(tabNavigator.getActiveTabId(), elId)
                            if (looksLikeFinalSubmit(label, metaRaw)) {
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
                        }

                        val jsPayload = buildJsonObject {
                            put("type", "click")
                            put("elementId", elId)
                        }.toString()
                        val res = webViewController.executeJsAction(tabNavigator.getActiveTabId(), jsPayload)
                        outcomeParts.add(res.message)
                        if (!res.ok) {
                            batchAllSucceeded = false
                            break
                        }
                        shouldWaitSettle = true
                        break
                    }

                    "type" -> {
                        val elId = action.elementId
                        if (elId == null) {
                            batchAllSucceeded = false
                            outcomeParts.add("Missing element_id for type")
                            break
                        }
                        val jsPayload = buildJsonObject {
                            put("type", "type")
                            put("elementId", elId)
                            put("text", action.text.orEmpty())
                            put("pressEnter", action.pressEnter == true)
                        }.toString()
                        val res = webViewController.executeJsAction(tabNavigator.getActiveTabId(), jsPayload)
                        outcomeParts.add(res.message)
                        if (!res.ok) {
                            batchAllSucceeded = false
                            break
                        }
                        if (action.pressEnter == true) {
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
                        break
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
                        val jsPayload = buildJsonObject {
                            put("type", "scroll")
                            put("direction", action.direction ?: "down")
                            put("amount", action.amount ?: "medium")
                        }.toString()
                        val res = webViewController.executeJsAction(tabNavigator.getActiveTabId(), jsPayload)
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

                    else -> { batchAllSucceeded = false; outcomeParts.add("Skipped unknown action: $type") }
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
}
