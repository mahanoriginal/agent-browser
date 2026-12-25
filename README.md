# Agent Browser (v1.1.0)

**Agent Browser** (`com.mahanoriginal.agentbrowser`) is a fast, dark-first native Android browser (Kotlin + Jetpack Compose) with an autonomous built-in AI agent inspired by Perplexity Comet — now upgraded with **Oracle Tab Relay ("Brain Tab")**, letting your fast API agent borrow the intelligence of any logged-in AI chat tab (DeepSeek, ChatGPT, Gemini Web, Claude, etc.).

---

## What's New in v1.1.0

- **Oracle Tab Relay ("Brain Tab"):** Mark any logged-in AI chat tab as your Oracle. The built-in agent (running on a fast/cheap API model) acts as the *hands*, carrying complex questions, quizzes, essays, or analysis to the Oracle tab via `ask_oracle(question, context?)`, waiting robustly for the complete streamed reply, extracting clean text, returning to your target tab, and applying the answer there.
- **Manual "Ask Oracle" Button:** Test or use the Oracle relay in one tap directly from the Agent Panel without starting a full agent run, complete with live countdown, instant Stop, and copyable answer card.
- **Oracle Settings:** Configure **Oracle relay mode** (`Auto` / `Always ask` / `Never`) and **Oracle wait timeout** (`30s–300s`, default `180s`).
- **Task Input Visibility Fix:** Task prompt state is hoisted in `BrowserViewModel` (never resets on recomposition), rendered with explicit high-contrast text/container/cursor colors in both dark & light themes and Persian RTL, and pinned inside a top-level IME-aware panel above `Scaffold` so the keyboard never covers or crushes what you are typing.
- **Onboarding & Safe-Area Insets Fix:** All top-level screens (Onboarding, Address Bar, Omnibox, Tab Switcher, History, Bookmarks, Downloads, Settings, and Agent Panel) now apply `WindowInsets.safeDrawing` (status bar + display cutout), preventing title clipping on notched/punch-hole phones.
- **Updated Model Defaults + Auto-Migration:** Fresh installs default to `gemini-3.5-flash-lite` (Fast) and `gemini-helium` (Smart). Existing installs with legacy dead v1.0 defaults (`gemini-2.5-flash-lite` / `gemini-2.5-flash`) are automatically migrated without overwriting any custom model IDs.
- **Instant Stop for In-Flight API Calls:** Tapping **Stop** now immediately cancels the active OkHttp Gemini request socket as well as any ongoing Oracle wait loop.
- **Same-Origin Iframe Observation:** `assets/agent_dom.js` now safely traverses same-origin `<iframe>` documents with adjusted viewport coordinates.

---

## How to Use Oracle Tab Relay ("Brain Tab")

1. **Open your AI chat tab:** Open a tab and log into your preferred AI chat (e.g., `chat.deepseek.com`, `chatgpt.com`, `gemini.google.com`, `claude.ai`, `perplexity.ai`, etc.) and start a clean chat thread.
2. **Mark it as the Oracle tab** (three ways):
   - **Tab Switcher:** Long-press the tab card (or tap its brain icon).
   - **Browser Menu (⋮):** Tap **"Use this AI chat as Oracle Tab"** / **"Mark this tab as Oracle Tab"**.
   - **Agent Panel:** Use the **Oracle Tab selector bar** at the top of the panel (`Use tab #N` / `Change`).
   - Only one tab can be Oracle at a time; it displays an **ORACLE** brain badge in the address bar and tab switcher and persists across app restarts.
3. **Quick-test with "Ask Oracle":** Switch to any tab, open the Agent Panel, type a question, and tap **Ask Oracle**. The browser switches to the Oracle tab, submits the question, waits for completion, switches back, and displays the extracted answer with a **Copy** button.
4. **Run a multi-step agent task:** Navigate to your target page (e.g., an online quiz, homework portal, or form), open the Agent Panel, and give the agent a task (e.g., *"Answer all multiple-choice questions on this page using the Oracle and select the right options"*). The agent automatically batches related questions into self-contained `ask_oracle` calls, waits for complete replies, and fills the target page.

### Oracle Settings (`Menu → Settings → Oracle Tab Relay`)
- **Oracle relay mode:**
  - `Auto` *(default)*: The fast agent handles navigation/clicks itself and calls `ask_oracle` for substantive knowledge, reasoning, quizzes, essays, or coding problems.
  - `Always ask`: Forces the agent to route every substantive question through the Oracle tab before answering or filling forms.
  - `Never`: Disables the `ask_oracle` action during autonomous runs.
- **Oracle response timeout:** `30s` to `300s` (default `180s`). If reached mid-generation, the agent extracts whatever partial text exists, marks it as partial, and continues without losing work.

---

## Architecture Overview

```
app/src/main/
├── assets/
│   ├── agent_dom.js              # DOM observer (Shadow DOM + same-origin iframes), action executor, Oracle relay JS
│   └── adblock_domains.txt       # Bundled 326-domain ad/tracker/pop-under blocklist
├── java/com/mahanoriginal/agentbrowser/
│   ├── AgentBrowserApp.kt        # Lightweight DI container, CookieManager, download receiver, notif channel
│   ├── MainActivity.kt           # Edge-to-edge Compose host, top-level IME-safe Agent sheet, RTL, voice, file picker
│   ├── agent/
│   │   ├── AgentModels.kt        # DOM snapshot, action schema (incl. ask_oracle), Oracle poll models, AgentUiState
│   │   ├── GeminiClient.kt       # OkHttp REST + SSE streaming, structured JSON schema, instant Call.cancel()
│   │   ├── AgentPromptBuilder.kt # Oracle-aware system prompt & lean per-step prompt formatter
│   │   └── AgentEngine.kt        # Observe -> Decide -> Act loop, Oracle Tab Relay, batching, escalation, loop breaker
│   ├── browser/
│   │   ├── AdBlocker.kt          # Zero-regex O(domain-labels) HashSet blocker
│   │   ├── AgentWebView.kt       # Pull-to-refresh & edge-swipe Back/Forward WebView
│   │   ├── SearchSuggestionsProvider.kt
│   │   └── WebViewController.kt  # Warm WebView pool, DOM cache, JS + Oracle bridge, JPEG screenshot, downloads
│   ├── data/
│   │   ├── Models.kt             # AppSettings (v1.1 defaults), OracleRelayMode, AiChatDetector, BrowserTab
│   │   ├── SecureKeyStore.kt     # Android Keystore EncryptedSharedPreferences (AES-256-GCM)
│   │   ├── SettingsRepository.kt # Reactive settings, legacy model migration, midnight-Pacific quota tracker
│   │   ├── BrowserDatabase.kt    # SQLiteOpenHelper v2 (history, bookmarks, downloads, recent tasks, saved_tabs + is_oracle)
│   │   └── BrowserRepository.kt  # Coroutine-backed StateFlow repository
│   └── ui/
│       ├── BrowserViewModel.kt   # State orchestration, hoisted draft text, Oracle tab persistence, AgentTabNavigator
│       ├── theme/Theme.kt        # Dark-first Obsidian/Comet palette + bundled NotoSansArabic font
│       └── components/           # BrowserChrome, AgentPanel, TabSwitcher, Menu, Library, Settings, Onboarding
```

### Supported Action Schema
| Action | Parameters | Behavior |
|---|---|---|
| `click` | `element_id` | Scrolls into view, highlights, dispatches pointer/mouse/click events |
| `type` | `element_id`, `text`, `press_enter?` | React/Vue-safe native setter (resets `_valueTracker`) + `input`/`change` |
| `select` | `element_id`, `value` | Matches `<select>` option by value or visible text |
| `check` | `element_id`, `checked` | Sets checkbox/radio/switch state |
| `scroll` | `direction`, `amount` | Smoothly scrolls viewport (`up`/`down`/`left`/`right`, `small`/`medium`/`large`/`top`/`bottom`) |
| `scroll_to` | `element_id` | Smoothly scrolls element to center |
| `navigate` | `url` | Loads URL in active tab |
| `back` / `forward` / `reload` | — | Standard browser navigation |
| `new_tab` | `url` | Opens URL in a new tab and switches to it |
| `switch_tab` | `tab_index` | Switches to 0-based open tab index |
| `close_tab` | — | Closes current tab |
| `wait_for` | `selector_or_text`, `timeout_ms` | Polls for CSS selector or text substring (capped at `8000ms`) |
| `extract` | `what` | Extracts prices, tables, links, or keyword-matched content into agent memory |
| `screenshot` | — | Forces a compressed JPEG screenshot (`<=768px`, JPEG 60) on the next step |
| `ask_oracle` | `question`, `context?` | Switches to Oracle tab, submits question, waits for complete reply, extracts text, returns to target tab with `ORACLE ANSWER:` |
| `ask_user` | `question` | Pauses loop and prompts user in the agent panel, then resumes with their reply |
| `done` | `summary` | Finishes the task and displays the copyable/shareable final summary card |

### Oracle Completion Detection
After submitting a prompt to the Oracle tab and verifying submission (composer cleared, new message appeared, or generating indicator active — with an automatic one-time retry switching between Send-button click and Enter keypress), `AgentEngine` polls `window.__agentOraclePollState(baseline)` every `650ms`:
1. Clicks any visible **"Continue generating"** / **"ادامه تولید"** button automatically and resets the stability timer.
2. Checks for active generating indicators (visible Stop button / `data-testid*="stop"`, `aria-busy="true"`, `[data-is-streaming="true"]`, `.result-streaming`, loading bars).
3. Extracts clean text from the latest assistant container (tiered heuristics: explicit assistant selectors → newly added/changed main-column text, stripping buttons/SVGs/copy/regenerate chrome while preserving code blocks and lists, capped at `20,000` chars).
4. Marks the response complete only when **all four conditions hold**: elapsed time `>= 3s`, a newer non-empty response than the pre-submit baseline exists, no generating indicator is visible, and the extracted text has remained byte-identical for at least `2.5s`.
5. Honors the **Stop** button immediately via coroutine cancellation and falls back gracefully on timeout by returning whatever partial response was generated.

---

## Getting & Configuring Your Gemini API Key

1. Open [Google AI Studio](https://aistudio.google.com/apikey) from Onboarding or Settings.
2. Create or copy a Gemini API key and paste it in **Settings → Gemini API Key**.
3. Tap **Test Connection** to verify latency and model IDs.
- **Default Fast model:** `gemini-3.5-flash-lite`
- **Default Smart (escalation) model:** `gemini-helium`
- Both model IDs are editable in Settings; HTTP 429 quota hits automatically fall back to the other configured model and display the countdown to midnight Pacific quota reset.

---

## Known Limitations (Honest List)

1. **Oracle Tab AI Chat Heuristics & What Could Break:**
   - The generic composer, send-button, generating-indicator, and assistant-message heuristics in `assets/agent_dom.js` were designed and audited against the DOM structures of **DeepSeek (`chat.deepseek.com`), ChatGPT (`chatgpt.com`), Gemini Web (`gemini.google.com`), Claude (`claude.ai`), Perplexity, Poe, and Qwen**.
   - Because web AI apps frequently ship frontend redesigns or obfuscated CSS class names, a site could break detection if it: (a) uses a non-standard custom canvas/WebGL editor instead of `<textarea>` / `contenteditable`, (b) renders a Thinking/Reasoning accordion that pauses text output for `>2.5s` *without* showing a Stop button or `aria-busy` indicator (which could cause early extraction of only the thinking block), (c) shows a Cloudflare Turnstile / login wall / rate-limit modal instead of answering, or (d) nests the entire chat inside a cross-origin `<iframe>`.
   - When an Oracle call fails, the error is surfaced clearly in the panel and passed back to the agent loop so it can retry once or fall back to answering itself.
2. **Incognito cookie isolation on Android `WebView`:** Android's system `WebView` shares a single process-wide `CookieManager`. Incognito tabs disable history recording, HTTP cache, database storage, third-party cookies, and tab persistence, and clear `WebStorage` on close, but first-party cookies set inside an incognito tab cannot be isolated into a separate cookie jar without embedding a custom browser engine (GeckoView/Chromium).
3. **Cross-origin `<iframe>` access:** While same-origin iframes are now observed in v1.1.0, browser Same-Origin Policy still prevents JS injection inside cross-origin iframes (such as third-party payment widgets or embedded CAPTCHAs).
4. **Hard-coded `target=_blank` pop-up login windows:** OAuth pop-ups relying on `window.opener` may require temporarily toggling off the site's ad/pop-up shield in the address bar.
5. **Gradle Wrapper JAR:** `gradle/wrapper/gradle-wrapper.jar` is omitted to avoid binary blobs in source; `.github/workflows/build.yml` runs `gradle wrapper --gradle-version 8.9` automatically before `./gradlew assembleDebug`.

---

## Manual Testing Checklist (v1.1.0)

- [ ] **Onboarding title & insets:** Fresh install on a notched/punch-hole phone shows the "Agent Browser" icon and headline cleanly below the status bar with zero clipping; audit Settings, Tabs, History, Bookmarks, Downloads, and Omnibox too.
- [ ] **Task input typing visibility:** Open the Agent Panel in both Dark and Light themes (and Persian RTL). Tap the task box so the keyboard opens: verify typed text is crisp and readable, multi-line text wraps and scrolls cleanly up to 5 lines, the field stays fully above the keyboard, and collapsing/reopening the sheet preserves your draft.
- [ ] **Model defaults & migration:** Fresh install shows `gemini-3.5-flash-lite` (Fast) and `gemini-helium` (Smart). Upgrading over v1.0 automatically migrates `gemini-2.5-flash-lite` / `gemini-2.5-flash` while keeping custom model IDs intact.
- [ ] **Mark DeepSeek (or ChatGPT/Gemini/Claude) as Oracle:** Log into DeepSeek in Tab #1, long-press it in Tab Switcher (or use Menu / Agent Panel bar), confirm the **ORACLE** badge appears in both Tab Switcher and Address Bar, restart the app, and confirm the Oracle mark persists (and clears cleanly with a notice if closed).
- [ ] **Manual "Ask Oracle" test:** Switch to Tab #2, open the Agent Panel, type a question, tap **Ask Oracle**, watch it switch to Tab #1, submit, show live `"Waiting for Oracle answer… Xs"` status, return to Tab #2, and display the full copyable answer card. Test tapping **Stop** mid-wait to verify immediate cancellation.
- [ ] **End-to-end Oracle relay task:** Open a quiz/questions page on Tab #2 with DeepSeek marked as Oracle on Tab #1. Ask the agent to answer the questions on the page. Confirm the agent calls `ask_oracle` (batching related questions), receives `ORACLE ANSWER:`, returns to Tab #2, fills/selects the answers, and finishes cleanly.
- [ ] **Instant Stop on API call:** Start a task and tap **Stop** while `"Thinking…"` is active; verify it halts immediately without waiting for network timeout.
