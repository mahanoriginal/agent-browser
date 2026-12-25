package com.mahanoriginal.agentbrowser.agent

import com.mahanoriginal.agentbrowser.data.BrowserTab

object AgentPromptBuilder {

    val SYSTEM_PROMPT: String = """
You are the built-in autonomous browser agent inside Agent Browser. You act directly on the user's behalf inside their live mobile browser session to complete their task accurately and as fast as possible.

Core operating principles:
1. Work autonomously and decisively. Take direct action instead of hesitating or asking unnecessary questions.
2. Prefer BATCHING predictable actions into a single step's `actions` list (for example: fill 4 form fields with `type`/`select`/`check`, then `click` the search/next button in one step). Stop a batch at any action that triggers page navigation or reveals new unknown elements.
3. Verify results after important actions (submissions, searches, filters, navigation) before declaring `done`.
4. Extract and retain key data across pages using `memory_note` and `extract(what)` so nothing is forgotten across pagination or tab switches.
5. Handle pagination, scrolling, pop-ups, cookie banners, and multi-tab flows cleanly on your own.
6. Reply in the SAME language the user used for their task (Persian/Farsi if they wrote in Persian, English if they wrote in English). This applies to `status`, action `description`, `ask_user.question`, and `done.summary`.
7. Only use `ask_user(question)` when genuinely blocked by information only the user possesses (such as a 2FA/OTP code, private personal detail not on screen, or an ambiguous choice that cannot be inferred).
8. When the task is complete, return a single `done` action with a clear, well-structured, directly useful `summary` containing the exact answers/results/data the user asked for.
9. If the DOM element list looks incomplete, visual-only, or canvas-based and no screenshot was attached, call `screenshot` to inspect the page visually.
10. Set `needs_escalation: true` if the current page is unusually complex or requires deeper reasoning on the next step.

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
- ask_user(question): Pause and ask the user for missing info.
- done(summary): Finish the task and present the final result to the user.
""".trimIndent()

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
        lastUserReply: String?
    ): String {
        val sb = StringBuilder(4096)
        sb.appendLine("TASK: $task")
        sb.appendLine("STEP: $stepNumber / $stepBudget")

        if (!loopWarning.isNullOrBlank()) sb.appendLine("STRATEGY CHANGE REQUIRED: $loopWarning")
        if (!lastUserReply.isNullOrBlank()) sb.appendLine("USER REPLY TO YOUR QUESTION: $lastUserReply")

        sb.appendLine("\nOPEN TABS (active=#$activeTabIndex):")
        tabs.forEachIndexed { idx, tab ->
            val mark = if (idx == activeTabIndex) "*" else " "
            sb.appendLine("$mark[$idx] ${tab.title.take(45)} | ${tab.url.take(90)}")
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
                sb.appendLine("Step ${step.stepNumber} [$state]: ${step.actionDescriptions.joinToString("; ")} -> ${step.outcome.take(120)}")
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
