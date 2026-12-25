# Agent Browser (v1.2.0)

**Agent Browser** (`com.mahanoriginal.agentbrowser`) is a fast, dark-first native Android browser (Kotlin + Jetpack Compose) with an autonomous built-in AI agent inspired by Perplexity Comet — featuring **Background Oracle Tab Relay ("Brain Tab")** and **Natural Interaction mode**.

---

## What's New in v1.2.0

- **Background Oracle Tab Relay (ON by default):** `ask_oracle` and the manual **Ask Oracle** button now run silently behind your active tab. Your screen never leaves the target page, `document.hidden` stays `false` (no `visibilitychange` or `blur` fired), and the Oracle tab continues streaming at full unthrottled speed in a hidden attached layer.
- **Automatic Visible-Switch Fallback:** If a background Oracle submission fails (composer not found / submit not verified) or stalls with zero generating activity for 12s, Agent Browser automatically falls back to switching visibly to the Oracle tab for that single call (`"Background relay failed, switching to Oracle tab…"`), prioritizing reliability over stealth.
- **Cold-Start Oracle Readiness Fix:** When the Oracle tab was restored on app launch and never visited yet, the engine now creates and mounts its WebView in the background layer first, then polls `document.readyState` and chat composer presence (`waitForOracleReady`) before snapshotting and submitting.
- **Natural Interaction Mode (ON by default, with Fast / Natural / Slow speed):** Makes form filling and clicking reliable on sites that depend on real key/mouse events and less robotic:
  - Character-by-character / small-chunk typing with randomized per-character delays (`25–90ms` in Natural), space/punctuation micro-pauses, proper `keydown`/`keypress`/`input`/`keyup` events, React `_valueTracker` + `contenteditable` compatibility, and a ~15s time cap with live progress (`"Typing… 45%"`) for texts over 600 characters.
  - Smooth scroll-into-view + interpolated `pointermove`/`mousemove`/`mouseover` trajectory with subtle jitter before `mousedown` → hold delay → `mouseup` → `click`.
  - Stepped smooth scrolling, proportional capped reading pauses on new pages, and randomized think pauses between batched actions (slightly longer before submit buttons).
  - Toggle **OFF** in Settings to restore instant v1.1.0 execution at maximum speed.

---

## How Background Oracle Relay Works

1. **Open your AI chat tab:** Open a normal (non-incognito) tab and log into your preferred AI chat (`chat.deepseek.com`, `chatgpt.com`, `gemini.google.com`, `claude.ai`, `perplexity.ai`, etc.).
2. **Mark it as Oracle:** Long-press the tab in Tab Switcher (or tap its brain icon), use **Menu (⋮) → Use this AI chat as Oracle Tab**, or pick it from the **Oracle bar** inside the Agent Panel.
3. **Dual-layer WebView host:** When **Background Oracle relay** is ON and the Oracle tab is not the active tab, `MainActivity` mounts two WebViews inside the tab `FrameLayout`:
   - **Layer 0 (bottom):** The Oracle WebView, attached at full `MATCH_PARENT` size with `View.VISIBLE` (not `GONE`, not `INVISIBLE`, not detached). Because Android's Chromium WebView drives `document.visibilityState` from attachment + `View.VISIBLE`, the Oracle page stays `visible` with unthrottled JS timers and full streaming speed.
   - **Layer 1 (middle):** A solid opaque, touch-absorbing shield `View` (`isClickable = true`) so transparent/loading active pages never bleed through and touches never reach the Oracle tab.
   - **Layer 2 (top):** Your active target tab WebView, never detached during relay (so `document.hidden` stays `false` and timers/forms on the target tab are undisturbed).
   - Other tabs remain detached in `WebViewController`'s map to keep memory low on mid-range phones. Screenshots and thumbnails draw directly on the active WebView instance, so the hidden Oracle layer never leaks into captures.
4. **Manual or autonomous use:** Tap **Ask Oracle** in the Agent Panel for a one-tap background relay, or run a full agent task — the panel shows live status (`"Asking Oracle…"`, `"Waiting for Oracle answer… 18s"`, `"Got answer (1,240 chars), filling…"`) and an expandable copyable Oracle answer card.

---

## Settings Reference

| Setting | Default | Description |
|---|---|---|
| **Gemini API Key** | *(user-provided)* | Encrypted at rest with Android Keystore (`EncryptedSharedPreferences`, AES-256-GCM). Sent only to `generativelanguage.googleapis.com`. |
| **Fast default model** | `gemini-3.5-flash-lite` | Primary model for routine steps; auto-migrates legacy `gemini-2.5-flash-lite`. |
| **Smart escalation model** | `gemini-helium` | Used on complex steps, failures, or loop recovery; auto-migrates legacy `gemini-2.5-flash`. |
| **Oracle relay mode** | `Auto` | `Auto` (agent decides), `Always ask` (every substantive question goes to Oracle), or `Never` (disabled). |
| **Background Oracle relay** | `ON` | Runs Oracle silently behind your active tab (with auto-fallback). `OFF` uses visible tab switching. |
| **Oracle response timeout** | `180s` (`30–300s`) | Maximum wait before extracting partial response text. |
| **Screenshot attachment** | `Auto` | `Auto` (canvas/sparse DOM/failures), `Always`, or `Never`. Compressed JPEG (`<=768px`, quality `60`). |
| **Step budget per task** | `60` (`10–200`) | Pauses and offers `+20 steps` continuation when reached. |
| **Natural interaction** | `ON` | Realistic key/mouse events, smooth scrolling, and pacing for sites requiring genuine user events. `OFF` = instant v1.1.0 execution. |
| **Interaction speed** | `Natural` | `Fast`, `Natural`, or `Slow` timing profile when Natural interaction is ON. |
| **Confirm before final submit** | `OFF` | Optional pause dialog before clicking final submit/checkout/send buttons. |
| **Search engine** | `Google` | `Google`, `DuckDuckGo`, or `Bing`. |
| **Ad & pop-up blocker** | `ON` | 326-domain tracker/ad/pop-under blocklist with per-site shield toggle. |
| **Dark mode for web pages** | `ON` | Per-tab toggle (`ALGORITHMIC_DARKENING` with CSS fallback). |
| **Theme & UI Language** | `Dark` / `System` | `Dark` / `Light` / `System` theme; `System` / `English` / `فارسی` (RTL with bundled `NotoSansArabic`). |

---

## Architecture Overview

```
app/src/main/
├── assets/
│   ├── agent_dom.js              # DOM observer (Shadow DOM + same-origin iframes), Natural interaction primitives, Oracle relay JS
│   └── adblock_domains.txt       # Bundled 326-domain ad/tracker/pop-under blocklist
├── java/com/mahanoriginal/agentbrowser/
│   ├── AgentBrowserApp.kt        # Lightweight DI container, CookieManager, download receiver, notif channel
│   ├── MainActivity.kt           # Edge-to-edge Compose host, dual-layer Background Oracle host, IME-safe Agent sheet, RTL, voice
│   ├── agent/
│   │   ├── AgentModels.kt        # DOM snapshot, action schema (incl. ask_oracle), Oracle poll models, AgentUiState
│   │   ├── GeminiClient.kt       # OkHttp REST + SSE streaming, maxOutputTokens=8192, strict JSON schema, instant Call.cancel()
│   │   ├── AgentPromptBuilder.kt # Oracle-aware system prompt & lean per-step prompt formatter
│   │   └── AgentEngine.kt        # Observe -> Decide -> Act loop, Background Oracle Relay + fallback, Natural pacing, loop breaker
│   ├── browser/
│   │   ├── AdBlocker.kt          # Zero-regex O(domain-labels) HashSet blocker
│   │   ├── AgentWebView.kt       # Pull-to-refresh & edge-swipe Back/Forward WebView
│   │   ├── SearchSuggestionsProvider.kt
│   │   └── WebViewController.kt  # Warm WebView pool, Oracle readiness wait, cancellable Natural click/type/scroll, JPEG screenshots
│   ├── data/
│   │   ├── Models.kt             # AppSettings (v1.2), OracleRelayMode, InteractionSpeed, AiChatDetector, BrowserTab
│   │   ├── SecureKeyStore.kt     # Android Keystore EncryptedSharedPreferences (AES-256-GCM)
│   │   ├── SettingsRepository.kt # Reactive settings, legacy 2.5 migration, midnight-Pacific quota tracker
│   │   ├── BrowserDatabase.kt    # SQLiteOpenHelper v2 (history, bookmarks, downloads, recent tasks, saved_tabs + is_oracle)
│   │   └── BrowserRepository.kt  # Coroutine-backed StateFlow repository
│   └── ui/
│       ├── BrowserViewModel.kt   # State orchestration, hoisted draft text, Oracle tab persistence (blocks incognito), AgentTabNavigator
│       ├── theme/Theme.kt        # Dark-first Obsidian/Comet palette + bundled NotoSansArabic font
│       └── components/           # BrowserChrome, AgentPanel, TabSwitcher, Menu, Library, Settings, Onboarding
```

---

## Known Limitations (Honest List)

1. **Sites that pause when not focused/covered:** Even though the hidden Oracle WebView remains `View.VISIBLE` and reports `document.visibilityState === 'visible'`, some web apps gate rendering or focus behavior on `document.hasFocus()`, `IntersectionObserver` / compositor frame callbacks, or Cloudflare Turnstile challenges. When that happens, background relay detects the stall (either unverified submit or 12s with zero generating/response activity) and automatically falls back to switching visibly to the Oracle tab for that call.
2. **Oracle AI chat frontend changes:** Heuristics target DeepSeek, ChatGPT, Gemini Web, Claude, Perplexity, Poe, and Qwen. A major site redesign using a custom canvas editor, cross-origin iframe chat, or a silent reasoning pause `>2.5s` without a Stop/busy indicator can affect extraction. Any failure is surfaced clearly and passed back to the agent loop.
3. **Natural Interaction & React/custom editors:** Natural typing dispatches real `keydown`/`keypress`/`input`/`keyup` events and updates React's `_valueTracker` / `contenteditable` via `execCommand('insertText')`, which covers standard HTML forms, React, Vue, and ProseMirror/Quill. Highly customized canvas-based editors (e.g. Google Docs canvas mode) cannot receive standard DOM text input.
4. **Incognito cookie isolation on Android `WebView`:** Android's system `WebView` shares a single process-wide `CookieManager` across tabs. Incognito tabs disable history, HTTP cache, database storage, third-party cookies, and tab persistence (and cannot be marked as Oracle), but first-party cookie isolation requires a custom browser engine (GeckoView/Chromium).
5. **Cross-origin `<iframe>` access:** Same-origin iframes are observed and interactive, while cross-origin iframes remain protected by browser Same-Origin Policy.
6. **Gradle Wrapper JAR:** Omitted to avoid binary JAR blobs in source; `.github/workflows/build.yml` runs `gradle wrapper --gradle-version 8.9` automatically before `./gradlew assembleDebug`.

---

## Manual Testing Checklist (v1.2.0)

- [ ] **Background Oracle relay from another tab:** Mark Tab #1 (e.g. DeepSeek, logged in) as Oracle, open a question/form page on Tab #2, and run an agent task. Confirm your screen NEVER switches away from Tab #2 while the panel reports `"Asking Oracle…"`, `"Waiting for Oracle answer… Xs"`, `"Got answer (… chars), filling…"` and fills Tab #2.
- [ ] **`document.hidden` check on target tab:** On Tab #2, open a page that logs `visibilitychange` / `document.hidden` (or run a countdown timer page), trigger a background Oracle relay, and verify `document.hidden` stays `false` with zero `visibilitychange` events fired.
- [ ] **Manual "Ask Oracle" in background:** From Tab #2, open Agent Panel, type a question, tap **Ask Oracle**. Verify no tab switch occurs and the answer card appears in the panel with Copy working. Tap **Stop** during a second query and confirm immediate cancellation.
- [ ] **Background fallback & toggle OFF:** Toggle **Background Oracle relay** OFF in Settings and confirm it uses visible tab switching (returning to Tab #2 afterward). Toggle back ON and test with an unlogged/broken Oracle page to verify the fallback notice (`"Background relay failed, switching to Oracle tab…"`).
- [ ] **Natural interaction on a form:** With **Natural interaction** ON (Natural speed), ask the agent to fill a multi-field form and submit. Verify smooth scrolling, visible character-by-character typing (with `"Typing… X%"` progress on long text), pointer movement before clicks, and natural pauses. Tap **Stop** mid-typing to confirm instant interruption.
- [ ] **Natural interaction OFF:** Toggle **Natural interaction** OFF in Settings and repeat — confirm instant v1.1.0 fills and clicks with zero artificial delays.
