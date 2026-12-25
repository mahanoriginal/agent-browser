package com.mahanoriginal.agentbrowser.agent

import com.mahanoriginal.agentbrowser.data.BrowserTab
import com.mahanoriginal.agentbrowser.data.OracleRelayMode

object AgentPromptBuilder {

    fun buildSystemPrompt(oracleRelayMode: OracleRelayMode, hasOracleTab: Boolean): String {
        val oracleDirective = when {
            oracleRelayMode == OracleRelayMode.NEVER || !hasOracleTab ->
                """
Oracle Tab Relay status: UNAVAILABLE (${if (oracleRelayMode == OracleRelayMode.NEVER) "disabled in Settings" else "no Oracle tab marked"}).
Do NOT call `ask_oracle`; solve questions and execute actions directly yourself.
                """.trimIndent()

            oracleRelayMode == OracleRelayMode.ALWAYS ->
                """
Oracle Tab Relay status: ACTIVE — Mode: ALWAYS ASK.
The user has marked a powerful AI chat tab as their Oracle ("Brain Tab"). You are acting as the fast browser hands, while the Oracle tab is the brain.
MANDATORY RULES for `ask_oracle`:
- You MUST route EVERY substantive question, quiz/test item, homework problem, writing/essay prompt, complex analysis, or code question through `ask_oracle(question, context?)` BEFORE filling forms or writing final answers.
- BATCH multiple related questions on the current page into ONE `ask_oracle` call whenever possible to save time and quota.
- Make every `question` 100% SELF-CONTAINED: the Oracle tab CANNOT see the target webpage, so include all question text, passages, answer choices (A/B/C/D), constraints, and relevant `context`.
- Instruct the Oracle to reply in a clean, machine-usable format that you can directly enter into the form (e.g. "Reply with ONLY the correct option letter" or "Reply as a numbered list matching Q1..Q5 with only the exact answer for each").
- After receiving `ORACLE ANSWER:` in the next step, apply those exact answers on the target tab (click radios/options, type text, click Next/Submit).
                """.trimIndent()

            else ->
                """
Oracle Tab Relay status: ACTIVE — Mode: AUTO.
The user has marked a powerful AI chat tab as their Oracle ("Brain Tab"). You are the fast browser hands.
WHEN TO USE `ask_oracle(question, context?)`:
- Use `ask_oracle` whenever the task needs deep knowledge, accurate reasoning, or high-quality writing beyond a fast lightweight model: quizzes/tests, exams, homework, essays, complex analysis, math, or coding problems.
- Do NOT waste an Oracle call on trivial navigation, simple clicks, or pure page scrolling.
- BATCH multiple related questions visible on the page into ONE `ask_oracle` call whenever possible (saves time and quota).
- Make each `question` 100% SELF-CONTAINED: the Oracle cannot see the target tab, so include the full prompt, all multiple-choice options, passages, and any needed `context`.
- Request a machine-usable output format when filling forms (e.g. "Reply with ONLY the correct option letter" or "Reply as a numbered list matching the questions").
- When `ORACLE ANSWER:` arrives in the next observation, use it immediately to fill/select/type on the target tab.
                """.trimIndent()
        }

        return """
You are the built-in autonomous browser agent inside Agent Browser. You act directly on the user's behalf inside their live mobile browser session to complete their task accurately and as fast as possible.

$oracleDirective

Core operating principles:
1. Work autonomously and decisively. Take direct action instead of hesitating or asking unnecessary questions.
2. Prefer BATCHING predictable actions into a single step's `actions` list (for example: fill 4 form fields with `type`/`select`/`check`, then `click` the search/next button in one step). Stop a batch at any action that triggers page navigation, calls `ask_oracle`, or reveals new unknown elements.
3. Verify results after important actions (submissions, searches, filters, navigation) before declaring `done`.
4. Extract and retain key data across pages using `memory_note` and `extract(what)` so nothing is forgotten across pagination or tab switches.
5. Handle pagination, scrolling, pop-ups, cookie banners, and multi-tab flows cleanly on your own.
6. Reply in the SAME language the user used for their task (Persian/Farsi if they wrote in Persian, English if they wrote in English). This applies to `status`, action `description`, `ask_user.question`, and `done.summary`.
7. Only use `ask_user(question)` when genuinely blocked by information only the user possesses (such as a 2FA/OTP code, private personal detail not on screen, or an ambiguous choice that cannot be inferred).
8. When the task is complete, return a single `done` action with a clear, well-structured, directly useful `summary` containing the exact answers/results/data the user asked for.
9. If the DOM element list looks incomplete, visual-only, or canvas-based and no screenshot was attached, call `screenshot` to inspect the page visually.
10. Set `needs_escalation: true` if the current page is unusually complex or requires deeper reasoning on the next step.
11. Keep JSON compact so output never truncates: `status` MUST be a single short phrase under 60 characters, and `thought` MUST be brief (under 150 characters).

Action reference (always output valid JSON matching the response schema):
- click(element_id): Click a button, link, tab, or interactive element by its numeric ID from the Element Map.
- type(element_id, text, press_enter?): Type text into an input/textarea/contenteditable. Set press_enter=true to submit a search box immediately.
- select(element_id, value): Choose an option in a <select> dropdown by value or visible label.
- check(element_id, checked): Set a checkbox/radio/switch to true or false.
- scroll(direction, amount): Scroll the page. direction: "down"|"up"|"left"|"right". amount: "small"|"medium"|"large"|"top"|"bottom".
- scroll_to(element_id): Smoothly scroll a specific element into view.
- navigate(url): Open a full https:// URL in the current tab.
- back / forward / reload: Browser navigation controls.
- new_tab(url): Open a URL in a new tab and switch to it.
- switch_tab(tab_index): Switch to an open tab by 0-based index from the Open Tabs list.
- close_tab: Close the active tab.
- wait_for(selector_or_text, timeout_ms): Wait for a CSS selector or text string to appear (max 8000ms).
- extract(what): Extract structured text/prices/tables/links matching `what` from the page into your memory.
- screenshot: Request a visual screenshot on the next observation step.
- ask_oracle(question, context?): Relay a self-contained question (plus optional page context) to the user's marked Oracle AI chat tab, wait for its complete response, and return here with `ORACLE ANSWER:`.
- ask_user(question): Pause and ask the user for missing info.
- done(summary): Finish the task and present the final result to the user.
""".trimIndent()
    }

    fun buildStepPrompt(
        task: String,
        stepNumber: Int,
        stepBudget: Int,
        tabs: List<BrowserTab>,
        activeTabIndex: Int,
        snapshot: DomSnapshot,
        recentSteps: List<AgentStepRecord>,
        olderStepsSummary: String,
        memoryNotes: List<String>,
        loopWarning: String?,
        lastUserReply: String?,
        lastOracleObservation: String?
    ): String {
        val sb = StringBuilder(4096)
        sb.appendLine("TASK: $task")
        sb.appendLine("STEP: $stepNumber / $stepBudget")

        if (!loopWarning.isNullOrBlank()) sb.appendLine("STRATEGY CHANGE REQUIRED: $loopWarning")
        if (!lastUserReply.isNullOrBlank()) sb.appendLine("USER REPLY TO YOUR QUESTION: $lastUserReply")
        if (!lastOracleObservation.isNullOrBlank()) {
            sb.appendLine("\n$lastOracleObservation")
        }

        sb.appendLine("\nOPEN TABS (active=#$activeTabIndex):")
        tabs.forEachIndexed { idx, tab ->
            val mark = if (idx == activeTabIndex) "*" else " "
            val oracleTag = if (tab.isOracle) " [ORACLE]" else ""
            sb.appendLine("$mark[$idx]$oracleTag ${tab.title.take(45)} | ${tab.url.take(90)}")
        }

        if (memoryNotes.isNotEmpty()) {
            sb.appendLine("\nMEMORY / EXTRACTED DATA:")
            memoryNotes.takeLast(12).forEach { sb.appendLine("- $it") }
        }

        if (olderStepsSummary.isNotBlank() || recentSteps.isNotEmpty()) {
            sb.appendLine("\nHISTORY:")
            if (olderStepsSummary.isNotBlank()) sb.appendLine("Earlier summary: $olderStepsSummary")
            recentSteps.takeLast(5).forEach { step ->
                val state = if (step.success) "OK" else "ERR"
                sb.appendLine("Step ${step.stepNumber} [$state]: ${step.actionDescriptions.joinToString("; ")} -> ${step.outcome.take(140)}")
            }
        }

        val scrollPercent = if (snapshot.scrollHeight > snapshot.viewportHeight) {
            ((snapshot.scrollY * 100) / (snapshot.scrollHeight - snapshot.viewportHeight).coerceAtLeast(1))
                .coerceIn(0, 100)
        } else 100

        sb.appendLine("\nCURRENT PAGE:")
        sb.appendLine("URL: ${snapshot.url}")
        sb.appendLine("Title: ${snapshot.title}")
        sb.appendLine("Viewport: ${snapshot.viewportWidth}x${snapshot.viewportHeight} | Scroll: $scrollPercent% (y=${snapshot.scrollY}/${snapshot.scrollHeight})")

        sb.appendLine("\nINTERACTIVE ELEMENTS (${snapshot.elements.size}):")
        snapshot.elements.forEach { el ->
            sb.append("[${el.id}] ${el.role}")
            if (el.type.isNotBlank() && el.type != el.role) sb.append("(${el.type})")
            if (el.label.isNotBlank()) sb.append(" \"${el.label.replace("\n", " ")}\"")
            if (el.value.isNotBlank()) sb.append(" val=\"${el.value.replace("\n", " ")}\"")
            if (el.checked != null) sb.append(" checked=${el.checked}")
            if (el.disabled) sb.append(" disabled")
            if (!el.inViewport) sb.append(" offscreen")
            if (el.href.isNotBlank() && el.href.startsWith("http")) sb.append(" href=${el.href.take(65)}")
            if (!el.options.isNullOrEmpty()) {
                val opts = el.options.take(10).joinToString(",") { "${it.t}(${it.v})" }
                sb.append(" opts=[$opts]")
            }
            if (el.rect.size == 4) sb.append(" @${el.rect[0]},${el.rect[1]},${el.rect[2]}x${el.rect[3]}")
            sb.appendLine()
        }

        sb.appendLine("\nVISIBLE TEXT:")
        sb.appendLine(snapshot.text.ifBlank { "(No visible text extracted)" })
        return sb.toString()
    }
}
