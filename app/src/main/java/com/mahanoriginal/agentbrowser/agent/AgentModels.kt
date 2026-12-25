package com.mahanoriginal.agentbrowser.agent

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SelectOption(
    val v: String = "",
    val t: String = ""
)

@Serializable
data class DomElement(
    val id: Int,
    val tag: String = "",
    val role: String = "",
    val type: String = "",
    val label: String = "",
    val value: String = "",
    val checked: Boolean? = null,
    val disabled: Boolean = false,
    val href: String = "",
    val options: List<SelectOption>? = null,
    val rect: List<Int> = emptyList(),
    val inViewport: Boolean = true
)

@Serializable
data class DomSnapshot(
    val url: String = "",
    val title: String = "",
    val text: String = "",
    val elements: List<DomElement> = emptyList(),
    val isCanvasHeavy: Boolean = false,
    val isSparseDom: Boolean = false,
    val imageAreaRatio: Double = 0.0,
    val scrollY: Int = 0,
    val scrollHeight: Int = 0,
    val viewportWidth: Int = 360,
    val viewportHeight: Int = 720,
    val capturedAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class JsActionResult(
    val ok: Boolean = false,
    val message: String = "",
    val data: String? = null
)

@Serializable
data class OracleBaseline(
    val assistantCount: Int = 0,
    val lastAssistantText: String = "",
    val lastAssistantLen: Int = 0,
    val mainTextLen: Int = 0,
    val mainTextTail: String = ""
)

@Serializable
data class OracleSubmitResult(
    val ok: Boolean = false,
    val methodUsed: String = "none",
    val message: String = "",
    val debugButton: String = ""
)

@Serializable
data class OracleSendTarget(
    val found: Boolean = false,
    val disabled: Boolean = true,
    val composerLen: Int = 0,
    val cx: Float = -1f,
    val cy: Float = -1f,
    val vw: Float = 0f,
    val vh: Float = 0f,
    val dpr: Float = 1f,
    val debugDesc: String = ""
)

@Serializable
data class OracleVerifyResult(
    val submitted: Boolean = false,
    val composerCleared: Boolean = false,
    val isGenerating: Boolean = false,
    val assistantCount: Int = 0
)

@Serializable
data class OraclePollResult(
    val isGenerating: Boolean = false,
    val assistantCount: Int = 0,
    val lastAssistantText: String = "",
    val isNewResponse: Boolean = false,
    val clickedContinue: Boolean = false,
    val truncated: Boolean = false
)

@Serializable
data class AgentAction(
    val type: String,
    @SerialName("element_id") val elementId: Int? = null,
    val text: String? = null,
    @SerialName("press_enter") val pressEnter: Boolean? = null,
    val value: String? = null,
    val checked: Boolean? = null,
    val direction: String? = null,
    val amount: String? = null,
    val url: String? = null,
    @SerialName("tab_index") val tabIndex: Int? = null,
    @SerialName("selector_or_text") val selectorOrText: String? = null,
    @SerialName("timeout_ms") val timeoutMs: Int? = null,
    val what: String? = null,
    val question: String? = null,
    val context: String? = null,
    val summary: String? = null,
    val description: String? = null
) {
    fun humanLabel(): String {
        if (!description.isNullOrBlank()) return description
        return when (type.lowercase()) {
            "click" -> "Clicking element #${elementId ?: "?"}"
            "type" -> "Typing \"${text.orEmpty().take(28)}\""
            "select" -> "Selecting \"${value.orEmpty()}\""
            "check" -> if (checked == true) "Checking #${elementId ?: "?"}" else "Unchecking #${elementId ?: "?"}"
            "scroll" -> "Scrolling ${direction ?: "down"}"
            "scroll_to" -> "Scrolling to #${elementId ?: "?"}"
            "navigate" -> "Navigating to ${url.orEmpty().take(36)}"
            "back" -> "Going back"
            "forward" -> "Going forward"
            "reload" -> "Reloading page"
            "new_tab" -> "Opening new tab"
            "switch_tab" -> "Switching to tab #${(tabIndex ?: 0) + 1}"
            "close_tab" -> "Closing current tab"
            "wait_for" -> "Waiting for \"${selectorOrText.orEmpty().take(26)}\""
            "extract" -> "Extracting ${what.orEmpty().take(28)}"
            "screenshot" -> "Capturing screenshot"
            "ask_oracle" -> "Asking Oracle: ${question.orEmpty().take(30)}"
            "ask_user" -> "Asking user"
            "done" -> "Task completed"
            else -> type
        }
    }

    fun signature(): String =
        "$type:${elementId ?: ""}:${text.orEmpty().take(24)}:${value.orEmpty()}:${url.orEmpty()}:${direction.orEmpty()}:${question.orEmpty().take(24)}"
}

@Serializable
data class AgentDecision(
    val status: String = "",
    val thought: String = "",
    @SerialName("needs_escalation") val needsEscalation: Boolean = false,
    @SerialName("memory_note") val memoryNote: String? = null,
    val actions: List<AgentAction> = emptyList()
)

data class AgentStepRecord(
    val stepNumber: Int,
    val modelUsed: String,
    val statusText: String,
    val actionTypes: List<String>,
    val actionDescriptions: List<String>,
    val outcome: String,
    val success: Boolean,
    val durationMs: Long,
    val timestampMs: Long = System.currentTimeMillis()
)

enum class AgentRunStatus {
    IDLE,
    RUNNING,
    WAITING_FOR_USER,
    CONFIRMING_SUBMIT,
    BUDGET_REACHED,
    COMPLETED,
    ERROR
}

data class AgentUiState(
    val status: AgentRunStatus = AgentRunStatus.IDLE,
    val task: String = "",
    val steps: List<AgentStepRecord> = emptyList(),
    val streamingText: String = "",
    val currentActionLabel: String = "",
    val elapsedMs: Long = 0L,
    val stepCount: Int = 0,
    val stepBudget: Int = 60,
    val activeModel: String = "",
    val escalated: Boolean = false,
    val requestsThisRun: Int = 0,
    val tokensThisRun: Long = 0L,
    val summary: String = "",
    val pendingQuestion: String? = null,
    val pendingSubmitDescription: String? = null,
    val errorMessage: String? = null,
    val quotaNotice: String? = null,
    // Oracle Tab Relay live state
    val isManualOracleRunning: Boolean = false,
    val oracleRelayStatus: String = "",
    val lastOracleQuestion: String = "",
    val lastOracleAnswer: String = "",
    val oracleAnswerPartial: Boolean = false,
    val oracleError: String? = null
)
