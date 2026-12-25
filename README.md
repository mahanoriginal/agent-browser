# Agent Browser

**Agent Browser** (`com.mahanoriginal.agentbrowser`) is a fast, dark-first native Android browser (Kotlin + Jetpack Compose) with an autonomous built-in AI agent inspired by Perplexity Comet. Tap the **AI** button on any webpage, describe a goal in English or Persian, and watch the agent observe the live DOM, highlight elements, click, type, navigate, extract data, and complete multi-step workflows inside your logged-in sessions.

---

## Features

### Built-in Autonomous AI Agent
- **DOM-first observation:** Injects `assets/agent_dom.js` to capture a compact interactive element map (stable numeric IDs, role, accessible labels, input values, `<select>` options, bounding boxes, Shadow DOM traversal) plus intelligently truncated visible text.
- **On-demand compressed screenshots:** Automatically attaches a downscaled JPEG screenshot (`maxWidth = 768px`, JPEG quality `60`) only when `ScreenshotMode.AUTO` detects a canvas/image-heavy or sparse DOM page, after 2 consecutive step failures, or when the model requests `screenshot`. Configurable in Settings: **Auto / Always / Never**.
- **Action batching:** Executes multiple predictable actions per step (e.g., filling several fields and clicking Next) without re-observing between each action, then observes once after the page settles.
- **SSE streaming + live in-page feedback:** Streams Gemini's live status updates directly into the agent panel while drawing a luminous highlight ring and floating action pill over the exact DOM element being interacted with.
- **Automatic model routing:** Runs routine steps on your configured **Fast** model (`gemini-3.5-flash-lite` by default) and automatically escalates to your **Smart** model (`gemini-3.8-flash` by default) when the model signals complexity, a step fails twice, or a loop is detected. Both model IDs are editable in Settings with a live **Test Connection** button.
- **Event-driven pacing (no blind sleeps):** Uses a `MutationObserver` + WebView load-state settle detector with a tight cap instead of fixed sleep intervals.
- **Recovery & loop breaking:** Recovers cleanly from stale elements or timeouts, detects 3× repeated `(URL, action)` loops, injects a strategy-change directive, and escalates the model.
- **User controls only:** No extra app-level refusal or moralizing filters. You control execution via the always-visible **Stop** button, configurable **Step Budget** (default `60`, with one-tap `+20 steps` continuation), and an optional **Confirm before final submit** toggle (defaults **OFF**).
- **Floating Agent Pill:** Collapse the agent panel while it works to watch the browser live, with a compact floating pill showing live status, step count, and a one-tap Stop button.
- **Voice input & smart chips:** Built-in `SpeechRecognizer` dictation (English & Persian), page-aware suggested task chips (summarization, price extraction, form filling), and recent task history.

### Full Mobile Browser
- **Instant tab switching:** Warm `AgentWebView` pool per tab + pre-warmed spare WebView, 2-column thumbnail Tab Switcher, duplicate tab, close, **Restore closed tab**, and **Incognito tab mode**.
- **Omnibox:** Automatic URL vs. search query detection, configurable search engine (**Google / DuckDuckGo / Bing**), live suggestions combining bookmarks, history, and search autocomplete, plus **Paste & Go**.
- **Library & Utilities:** Searchable **History**, foldered **Bookmarks**, **Downloads** manager (via `DownloadManager` + `FileProvider` open/share), **Find in page** with match counter, **Share**, **Copy link**, **Open in external app**.
- **Per-tab display controls:** **Desktop mode**, **Text zoom** (`75%–200%`), and **Dark mode for web pages** (`WebSettingsCompat.ALGORITHMIC_DARKENING` with CSS fallback).
- **Ad, Tracker & Pop-up Blocker:** Zero-regex O(domain-labels) blocker backed by a bundled blocklist (`assets/adblock_domains.txt` — 320+ ad, tracker, pop-under, and regional ad domains), pop-up window blocking, external-app redirect blocking (with an opt-in banner), live per-tab blocked counter, and per-site whitelist toggle.
- **Gestures & Web APIs:** Pull-to-refresh at `scrollY == 0`, edge-swipe Back/Forward with visual feedback, file upload picker (`onShowFileChooser`), and runtime permission flows for web camera, microphone, and geolocation requests.
- **Bilingual English + Persian (RTL):** Full UI localization (`values/` + `values-fa/`), instant LTR/RTL layout switching in Settings, and bundled `NotoSansArabic` fonts (`res/font/`).
- **Zero telemetry:** No Firebase, no analytics, no crash trackers, no ads. Network traffic goes solely to websites you visit and `generativelanguage.googleapis.com`.

---

## Architecture Overview

```
app/src/main/
├── assets/
│   ├── agent_dom.js              # Injected DOM observer, action executor, highlight ring, MutationObserver
│   └── adblock_domains.txt       # Bundled ad/tracker/pop-under domain blocklist
├── java/com/mahanoriginal/agentbrowser/
│   ├── AgentBrowserApp.kt        # Lightweight DI container, CookieManager, download receiver, notif channel
│   ├── MainActivity.kt           # Edge-to-edge Compose host, RTL provider, permissions, speech, file picker
│   ├── agent/
│   │   ├── AgentModels.kt        # DOM snapshot, action schema, step records, AgentUiState
│   │   ├── GeminiClient.kt       # OkHttp REST + SSE streaming, structured JSON schema, 429/5xx handling
│   │   ├── AgentPromptBuilder.kt # Autonomous system prompt & token-efficient per-step context formatter
│   │   └── AgentEngine.kt        # Observe -> Decide -> Act loop, batching, escalation, loop detection
│   ├── browser/
│   │   ├── AdBlocker.kt          # Fast HashSet suffix domain blocker
│   │   ├── AgentWebView.kt       # WebView subclass with pull-to-refresh & edge-swipe gestures
│   │   ├── SearchSuggestionsProvider.kt
│   │   └── WebViewController.kt  # Warm WebView pool, DOM cache, JS bridge, JPEG screenshot, downloads
│   ├── data/
│   │   ├── Models.kt             # Immutable domain & settings models
│   │   ├── SecureKeyStore.kt     # Android Keystore EncryptedSharedPreferences (AES-256-GCM)
│   │   ├── SettingsRepository.kt # Reactive settings + midnight-Pacific daily quota tracker
│   │   ├── BrowserDatabase.kt    # SQLiteOpenHelper (history, bookmarks, downloads, recent tasks, tabs)
│   │   └── BrowserRepository.kt  # Coroutine-backed StateFlow repository
│   └── ui/
│       ├── BrowserViewModel.kt   # State orchestration & AgentTabNavigator implementation
│       ├── theme/Theme.kt        # Dark-first Obsidian/Comet palette + NotoSansArabic typography
│       └── components/           # BrowserChrome, AgentPanel, TabSwitcher, Menu, Library, Settings, Onboarding
```

### Agent Loop (`Observe → Decide → Act`)
1. **Observe:** Calls `window.__agentObserve()` to collect URL, title, viewport/scroll metrics, up to 130 prioritized interactive elements (in-viewport first), and up to 5,200 chars of visible text. Snapshots are cached per URL in an `LruCache`. If screenshot criteria are met, captures a downscaled JPEG (`<=768px`, quality `60`).
2. **Decide:** Sends the system prompt, compact open-tab list, extracted memory notes, summarized older steps + last 5 verbatim steps, and current observation to Gemini's `:streamGenerateContent?alt=sse` endpoint with `responseMimeType = "application/json"` and an explicit `responseSchema`. Partial `"status"` text streams live to the UI as tokens arrive.
3. **Act:** Executes returned `actions` sequentially via `window.__agentAct(...)` and WebView/Tab APIs, highlighting each target element on-screen before interacting. Batches stop early on navigation, tab switch, error, `screenshot`, `ask_user`, or `done`. After DOM-changing actions, waits for actual page load + `MutationObserver` quiet period (`180ms`, capped at `3.2s`) before re-observing.

### Supported Action Schema
| Action | Parameters | Behavior |
|---|---|---|
| `click` | `element_id` | Scrolls into view, highlights, dispatches pointer/mouse/click events |
| `type` | `element_id`, `text`, `press_enter?` | Sets value via native prototype setter (React/Vue compatible) + `input`/`change` |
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
| `screenshot` | — | Forces a compressed JPEG screenshot on the next observation step |
| `ask_user` | `question` | Pauses loop and prompts user in the agent panel, then resumes with their reply |
| `done` | `summary` | Finishes the task and displays the copyable/shareable final summary card |

---

## Getting & Configuring Your Gemini API Key

1. Open [Google AI Studio](https://aistudio.google.com/apikey) (accessible directly from Onboarding and Settings).
2. Create or copy a Gemini API key.
3. Paste the key in **Onboarding** or **Menu → Settings → Gemini API Key**.
4. Tap **Test Connection** to verify latency and model availability.

Your API key is encrypted at rest using **Android Keystore (`EncryptedSharedPreferences`, AES-256-GCM)**, is never logged, and is transmitted solely in the `x-goog-api-key` header to `https://generativelanguage.googleapis.com`.

### Model & Quota Notes
- **Default Fast model:** `gemini-3.5-flash-lite` (lowest latency, highest free-tier request quota).
- **Default Smart (escalation) model:** `gemini-3.8-flash` (used automatically on complex pages, repeated failures, or loop recovery).
- Both model IDs are editable text fields in Settings so you can swap to newer Gemini model IDs anytime without updating the app.
- **429 Quota Handling:** When a model hits its rate or daily limit (`HTTP 429`), Agent Browser displays which model hit its limit, automatically falls back to the other configured model, and displays when Google's free-tier daily quota resets (**midnight Pacific Time**). Daily per-model request counts and token totals are visible in Settings.

---

## Permissions Justification

| Permission | Reason |
|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | Required for web browsing and calling the Gemini API. |
| `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS` | Optional runtime permission for voice task dictation and websites requesting microphone access. |
| `POST_NOTIFICATIONS` | Optional runtime permission (Android 13+) for download status and backgrounded agent completion notifications. |
| `CAMERA` | Optional runtime permission requested **only** when a visited website explicitly requests WebRTC camera access. |
| `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION` | Optional runtime permission requested **only** when a visited website explicitly requests Geolocation API access. |

No storage permissions are requested (`DownloadManager` uses scoped public Downloads on Android 10+ and app-external Downloads on Android 8–9).

---

## Building Locally & CI

### Gradle Wrapper Note
To keep the repository free of binary JAR blobs, `gradle/wrapper/gradle-wrapper.jar` is intentionally omitted from the ZIP archive.
- **GitHub Actions (`.github/workflows/build.yml`)** automatically generates the wrapper jar via `gradle wrapper --gradle-version 8.9` before running `./gradlew assembleDebug` and publishing `AgentBrowser-v<versionName>-debug.apk` to a versioned GitHub Release (`v<versionName>`).
- **Local builds:** Run `gradle wrapper --gradle-version 8.9` once (or open the project in Android Studio), then run `./gradlew assembleDebug`.

---

## Known Limitations (Honest List)

1. **Incognito cookie isolation on Android `WebView`:** Android's system `WebView` shares a single process-wide `CookieManager` across WebView instances. Incognito tabs disable history recording, HTTP cache, database storage, third-party cookies, and tab persistence, and clear `WebStorage` when the last incognito tab closes — however, first-party cookies set inside an incognito tab cannot be isolated into a separate cookie jar without embedding a custom browser engine (GeckoView/Chromium).
2. **Cross-origin `<iframe>` access:** Standard browser Same-Origin Policy prevents injected JavaScript from inspecting or clicking inside cross-origin iframes (such as third-party payment widgets or embedded CAPTCHAs). In those cases the agent will either use visual screenshots or `ask_user`.
3. **CAPTCHA / Bot challenges:** Sites protected by interactive CAPTCHAs or Cloudflare Turnstile may require the user to tap manually; the agent can pause via `ask_user` or the user can collapse the panel and interact directly.
4. **Hard-coded `target=_blank` pop-up login windows:** Because aggressive pop-ups are blocked by default, OAuth pop-up flows that rely on `window.opener` across separate windows may require temporarily disabling the site's shield toggle in the address bar.
5. **Fallback dark mode on older WebViews:** Devices whose Android System WebView lacks `ALGORITHMIC_DARKENING` fall back to an injected CSS invert filter, which can occasionally invert custom background graphics.

---

## Manual Testing Checklist

- [ ] **Onboarding:** Fresh install opens Onboarding; AI Studio link opens; entering API key + tapping **Test Connection** shows green latency confirmation; **Try a One-Tap Live Test Task** navigates to Wikipedia and completes search + summary end-to-end.
- [ ] **End-to-end multi-step agent task:** On a live site (e.g. Wikipedia, DuckDuckGo, or an e-commerce catalog), ask the agent to search, open a result, extract data, and summarize. Verify live streaming text, in-page blue highlight ring, step timeline cards, and Copy/Share on the final summary card.
- [ ] **Persian (RTL) support:** Switch UI Language to **فارسی** in Settings; verify RTL layout flips cleanly and Persian text renders cleanly with bundled Noto Sans Arabic; run a Persian prompt and confirm the agent responds in Persian.
- [ ] **Model routing & quota:** Test connection on both Fast and Smart models; verify daily request counter increments in Settings; verify invalid API key surfaces plain-language error with **Open Settings** button.
- [ ] **Controls:** Tap **Stop** mid-run and confirm immediate cancellation and highlight ring removal; set step budget to `5` on a long task and confirm **Continue (+20 steps)** prompt appears; toggle **Confirm before final submit** ON and verify confirmation pauses before a submit button click.
- [ ] **Floating pill:** Collapse the agent panel mid-run; verify the floating pill displays live actions and Stop works while watching the webpage visibly update.
- [ ] **Tabs & sessions:** Open multiple tabs, switch between them (instant, no reload), duplicate a tab, close a tab, restore closed tab, open an Incognito tab, force-close and reopen the app and verify normal tabs and logged-in cookies persist.
- [ ] **Browser utilities:** Test omnibox URL vs. search + suggestions, Desktop mode toggle, Text zoom slider, Dark web pages toggle, Find in page (`next`/`prev`), Bookmark with custom folder, History search & delete, Download a file and open/share it from Downloads, Ad-blocker shield count & per-site toggle, Pull-to-refresh, Edge-swipe Back/Forward, and Voice input.
