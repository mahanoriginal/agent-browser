package com.mahanoriginal.agentbrowser.ui

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mahanoriginal.agentbrowser.AgentBrowserApp
import com.mahanoriginal.agentbrowser.R
import com.mahanoriginal.agentbrowser.agent.AgentEngine
import com.mahanoriginal.agentbrowser.agent.AgentTabNavigator
import com.mahanoriginal.agentbrowser.agent.AgentUiState
import com.mahanoriginal.agentbrowser.agent.ConnectionTestResult
import com.mahanoriginal.agentbrowser.browser.SearchSuggestionsProvider
import com.mahanoriginal.agentbrowser.browser.WebViewCallbacks
import com.mahanoriginal.agentbrowser.data.AiChatDetector
import com.mahanoriginal.agentbrowser.data.AppSettings
import com.mahanoriginal.agentbrowser.data.BookmarkItem
import com.mahanoriginal.agentbrowser.data.BrowserTab
import com.mahanoriginal.agentbrowser.data.ClosedTabEntry
import com.mahanoriginal.agentbrowser.data.DownloadItem
import com.mahanoriginal.agentbrowser.data.HistoryItem
import com.mahanoriginal.agentbrowser.data.OmniboxSuggestion
import com.mahanoriginal.agentbrowser.data.QuotaStats
import com.mahanoriginal.agentbrowser.data.RecentTask
import com.mahanoriginal.agentbrowser.data.SitePermissionPrompt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class ActiveOverlay {
    NONE, OMNIBOX, TABS, MENU, HISTORY, BOOKMARKS, DOWNLOADS, SETTINGS
}

data class FindInPageState(
    val active: Boolean = false,
    val query: String = "",
    val activeMatch: Int = 0,
    val totalMatches: Int = 0
)

data class BrowserUiState(
    val tabs: List<BrowserTab> = emptyList(),
    val activeTabId: String = "",
    val thumbnails: Map<String, Bitmap> = emptyMap(),
    val closedTabs: List<ClosedTabEntry> = emptyList(),
    val overlay: ActiveOverlay = ActiveOverlay.NONE,
    val agentSheetVisible: Boolean = false,
    val agentSheetExpanded: Boolean = false,
    val agentDraftText: String = "",
    val oracleAttachNonce: Int = 0,
    val omniboxText: String = "",
    val suggestions: List<OmniboxSuggestion> = emptyList(),
    val findInPage: FindInPageState = FindInPageState(),
    val pullProgress: Float = 0f,
    val edgeSwipeDirection: Int = 0,
    val edgeSwipeProgress: Float = 0f,
    val pendingExternalUri: Uri? = null,
    val pendingPermissionPrompt: SitePermissionPrompt? = null,
    val snackbarMessage: String? = null
) {
    val activeTab: BrowserTab?
        get() = tabs.firstOrNull { it.id == activeTabId } ?: tabs.firstOrNull()

    val oracleTab: BrowserTab?
        get() = tabs.firstOrNull { it.isOracle }

    val oracleTabIndex: Int?
        get() = tabs.indexOfFirst { it.isOracle }.takeIf { it >= 0 }
}

class BrowserViewModel(application: Application) : AndroidViewModel(application), AgentTabNavigator {

    private val app = application as AgentBrowserApp
    val settingsRepository = app.settingsRepository
    val browserRepository = app.browserRepository
    val webViewController = app.webViewController
    val geminiClient = app.geminiClient

    val settings: StateFlow<AppSettings> = settingsRepository.settings
    val quota: StateFlow<QuotaStats> = settingsRepository.quota
    val apiKeyPresent: StateFlow<Boolean> = settingsRepository.apiKeyPresent
    val history: StateFlow<List<HistoryItem>> = browserRepository.history
    val bookmarks: StateFlow<List<BookmarkItem>> = browserRepository.bookmarks
    val downloads: StateFlow<List<DownloadItem>> = browserRepository.downloads
    val recentTasks: StateFlow<List<RecentTask>> = browserRepository.recentTasks

    private val _uiState = MutableStateFlow(BrowserUiState())
    val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

    val agentEngine = AgentEngine(
        scope = viewModelScope,
        geminiClient = geminiClient,
        webViewController = webViewController,
        settingsRepository = settingsRepository,
        tabNavigator = this
    )
    val agentState: StateFlow<AgentUiState> = agentEngine.state

    var onRequestFileChooser: ((ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams) -> Unit)? = null
    var onRequestRuntimePermissions: ((Array<String>, (Boolean) -> Unit) -> Unit)? = null
    var isActivityInForeground: Boolean = true

    private var suggestionJob: Job? = null

    init {
        attachWebViewCallbacks()
        restoreOrInitTabs()
        webViewController.warmUpSpare()
    }

    private fun attachWebViewCallbacks() {
        webViewController.attachCallbacks(
            WebViewCallbacks(
                onTabStateUpdated = { tabId, updater ->
                    var updatedOracleUrl: String? = null
                    _uiState.update { state ->
                        val nextTabs = state.tabs.map { tab ->
                            if (tab.id == tabId) {
                                val next = updater(tab)
                                if (next.isOracle && next.url != tab.url && next.url.startsWith("http")) {
                                    updatedOracleUrl = next.url
                                }
                                next
                            } else tab
                        }
                        state.copy(tabs = nextTabs)
                    }
                    updatedOracleUrl?.let { url ->
                        settingsRepository.setOracleTabMeta(tabId, url)
                    }
                    persistCurrentTabs()
                },
                onPageCommittedForHistory = { tabId, url, title ->
                    val tab = _uiState.value.tabs.firstOrNull { it.id == tabId }
                    if (tab != null && !tab.isIncognito) browserRepository.recordVisit(url, title)
                    viewModelScope.launch { webViewController.prefetchTopLinks(tabId) }
                },
                onAdOrPopupBlocked = { tabId ->
                    settingsRepository.incrementAdsBlocked()
                    _uiState.update { state ->
                        state.copy(tabs = state.tabs.map { if (it.id == tabId) it.copy(blockedCount = it.blockedCount + 1) else it })
                    }
                },
                onExternalAppBlocked = { _, uri ->
                    _uiState.update { it.copy(pendingExternalUri = uri) }
                },
                onDownloadRequested = { url, userAgent, contentDisposition, mimeType ->
                    val result = webViewController.startSystemDownload(url, userAgent, contentDisposition, mimeType)
                    if (result != null) {
                        val (sysId, filename, path) = result
                        browserRepository.recordDownload(url, filename, mimeType.ifBlank { "application/octet-stream" }, path, sysId, "Downloading")
                        showSnackbar("Downloading $filename")
                    } else {
                        showSnackbar("Could not start download.")
                    }
                },
                onFileChooserRequested = { callback, params ->
                    val handler = onRequestFileChooser
                    if (handler != null) handler(callback, params) else callback.onReceiveValue(null)
                },
                onWebPermissionRequested = { request -> handleWebPermissionRequest(request) },
                onGeolocationRequested = { origin, callback -> handleGeolocationRequest(origin, callback) },
                onFindMatchesUpdated = { active, total ->
                    _uiState.update {
                        it.copy(findInPage = it.findInPage.copy(activeMatch = if (total > 0) active + 1 else 0, totalMatches = total))
                    }
                },
                onThumbnailCaptured = { tabId, bitmap ->
                    _uiState.update {
                        val next = it.thumbnails.toMutableMap()
                        next[tabId] = bitmap
                        it.copy(thumbnails = next)
                    }
                },
                onPullProgress = { prog -> _uiState.update { it.copy(pullProgress = prog) } },
                onPullRefresh = { reloadActiveTab() },
                onEdgeSwipeProgress = { dir, prog -> _uiState.update { it.copy(edgeSwipeDirection = dir, edgeSwipeProgress = prog) } },
                onEdgeSwipeTriggered = { dir -> if (dir == -1) goBack() else if (dir == 1) goForward() }
            )
        )
    }

    private fun restoreOrInitTabs() {
        val (savedTabs, savedActiveId) = browserRepository.loadSavedTabsSync()
        val s = settings.value

        if (savedTabs.isNotEmpty()) {
            // Reconcile persisted Oracle tab by DB flag -> saved oracleTabId -> saved oracleTabUrl
            val matchedOracleId = savedTabs.firstOrNull { it.isOracle }?.id
                ?: s.oracleTabId?.takeIf { id -> savedTabs.any { it.id == id } }
                ?: s.oracleTabUrl?.let { url -> savedTabs.firstOrNull { it.url == url }?.id }

            val reconciled = savedTabs.map { it.copy(isOracle = it.id == matchedOracleId) }
            val active = savedActiveId?.takeIf { id -> reconciled.any { it.id == id } } ?: reconciled.first().id

            var lostOracleNotice: String? = null
            if (matchedOracleId == null && (s.oracleTabId != null || s.oracleTabUrl != null)) {
                settingsRepository.setOracleTabMeta(null, null)
                lostOracleNotice = "Previous Oracle tab was closed; Oracle mark cleared."
            } else if (matchedOracleId != null) {
                val oracleUrl = reconciled.first { it.id == matchedOracleId }.url
                if (s.oracleTabId != matchedOracleId || s.oracleTabUrl != oracleUrl) {
                    settingsRepository.setOracleTabMeta(matchedOracleId, oracleUrl)
                }
            }

            _uiState.update {
                it.copy(
                    tabs = reconciled,
                    activeTabId = active,
                    snackbarMessage = lostOracleNotice ?: it.snackbarMessage
                )
            }
        } else {
            if (s.oracleTabId != null || s.oracleTabUrl != null) {
                settingsRepository.setOracleTabMeta(null, null)
            }
            val initial = BrowserTab(
                id = UUID.randomUUID().toString(),
                url = s.searchEngine.homeUrl,
                title = "Home",
                darkWebMode = s.darkWebPagesDefault
            )
            _uiState.update { it.copy(tabs = listOf(initial), activeTabId = initial.id) }
        }
    }

    private fun persistCurrentTabs() {
        val st = _uiState.value
        browserRepository.persistTabs(st.tabs, st.activeTabId)
    }

    // ---- Oracle Tab Management ----

    fun setOracleTab(tabId: String?) {
        val tabs = _uiState.value.tabs
        val target = tabId?.let { id -> tabs.firstOrNull { it.id == id } }
        if (target == null) {
            _uiState.update { state ->
                state.copy(tabs = state.tabs.map { it.copy(isOracle = false) })
            }
            settingsRepository.setOracleTabMeta(null, null)
            persistCurrentTabs()
            showSnackbar("Oracle tab unmarked")
            return
        }

        if (target.isIncognito) {
            showSnackbar("Incognito tabs can't be the Oracle — open the AI chat in a normal tab")
            return
        }
        _uiState.update { state ->
            state.copy(tabs = state.tabs.map { it.copy(isOracle = it.id == target.id) })
        }
        settingsRepository.setOracleTabMeta(target.id, target.url)
        persistCurrentTabs()
        val idx = tabs.indexOfFirst { it.id == target.id } + 1
        val label = AiChatDetector.shortLabelForUrl(target.url, target.title)
        showSnackbar("Tab #$idx ($label) marked as Oracle")
    }

    fun toggleOracleTab(tabId: String) {
        val target = _uiState.value.tabs.firstOrNull { it.id == tabId } ?: return
        if (target.isOracle) {
            setOracleTab(null)
        } else {
            setOracleTab(tabId)
        }
    }

    // ---- Draft Task Input (hoisted so typing never resets) ----

    fun updateAgentDraftText(text: String) {
        _uiState.update { it.copy(agentDraftText = text) }
    }

    fun appendVoiceToAgentDraft(spoken: String) {
        val clean = spoken.trim()
        if (clean.isEmpty()) return
        _uiState.update { state ->
            val next = if (state.agentDraftText.isBlank()) clean else "${state.agentDraftText} $clean"
            state.copy(agentDraftText = next)
        }
    }

    // ---- Tab Management ----

    fun openNewTab(url: String = settings.value.searchEngine.homeUrl, incognito: Boolean = false): String {
        val id = UUID.randomUUID().toString()
        val tab = BrowserTab(
            id = id,
            url = url,
            title = if (incognito) "Incognito" else "New Tab",
            isIncognito = incognito,
            darkWebMode = settings.value.darkWebPagesDefault
        )
        _uiState.update { it.copy(tabs = it.tabs + tab, activeTabId = id, overlay = ActiveOverlay.NONE) }
        persistCurrentTabs()
        webViewController.warmUpSpare()
        return id
    }

    fun selectTab(tabId: String) {
        if (_uiState.value.tabs.any { it.id == tabId }) {
            _uiState.update { it.copy(activeTabId = tabId, overlay = ActiveOverlay.NONE) }
            persistCurrentTabs()
        }
    }

    fun duplicateTab(tabId: String) {
        val src = _uiState.value.tabs.firstOrNull { it.id == tabId } ?: return
        val newId = UUID.randomUUID().toString()
        _uiState.update {
            it.copy(
                tabs = it.tabs + src.copy(id = newId, isOracle = false, blockedCount = 0),
                activeTabId = newId,
                overlay = ActiveOverlay.NONE
            )
        }
        persistCurrentTabs()
    }

    fun closeTab(tabId: String) {
        val current = _uiState.value
        val target = current.tabs.firstOrNull { it.id == tabId } ?: return
        val remaining = current.tabs.filterNot { it.id == tabId }
        val wasLastIncognito = target.isIncognito && remaining.none { it.isIncognito }
        val wasOracle = target.isOracle
        webViewController.destroyTab(tabId, wasLastIncognito = wasLastIncognito)

        if (wasOracle) {
            settingsRepository.setOracleTabMeta(null, null)
        }

        val nextClosed = if (!target.isIncognito) {
            (listOf(ClosedTabEntry(target.url, target.title, target.isDesktopMode, target.textZoom)) + current.closedTabs).take(12)
        } else current.closedTabs

        if (remaining.isEmpty()) {
            val fresh = BrowserTab(
                id = UUID.randomUUID().toString(),
                url = settings.value.searchEngine.homeUrl,
                title = "New Tab",
                darkWebMode = settings.value.darkWebPagesDefault
            )
            _uiState.update {
                it.copy(
                    tabs = listOf(fresh),
                    activeTabId = fresh.id,
                    closedTabs = nextClosed,
                    thumbnails = it.thumbnails - tabId,
                    snackbarMessage = if (wasOracle) "Oracle tab closed — mark cleared." else it.snackbarMessage
                )
            }
        } else {
            val nextActive = if (current.activeTabId == tabId) remaining.last().id else current.activeTabId
            _uiState.update {
                it.copy(
                    tabs = remaining,
                    activeTabId = nextActive,
                    closedTabs = nextClosed,
                    thumbnails = it.thumbnails - tabId,
                    snackbarMessage = if (wasOracle) "Oracle tab closed — mark cleared." else it.snackbarMessage
                )
            }
        }
        persistCurrentTabs()
    }

    fun restoreLastClosedTab() {
        val closed = _uiState.value.closedTabs.firstOrNull() ?: return
        val id = UUID.randomUUID().toString()
        val restored = BrowserTab(
            id = id,
            url = closed.url,
            title = closed.title,
            isDesktopMode = closed.isDesktopMode,
            textZoom = closed.textZoom,
            darkWebMode = settings.value.darkWebPagesDefault
        )
        _uiState.update { it.copy(tabs = it.tabs + restored, activeTabId = id, closedTabs = it.closedTabs.drop(1), overlay = ActiveOverlay.NONE) }
        persistCurrentTabs()
    }

    fun navigateFromOmnibox(rawInput: String) {
        val url = SearchSuggestionsProvider.resolveInputToUrl(rawInput, settings.value.searchEngine)
        val tabId = _uiState.value.activeTabId
        _uiState.update { it.copy(overlay = ActiveOverlay.NONE, omniboxText = "", suggestions = emptyList()) }
        webViewController.loadUrl(tabId, url)
    }

    fun openUrlInActiveTab(url: String) {
        val tabId = _uiState.value.activeTabId
        _uiState.update { it.copy(overlay = ActiveOverlay.NONE) }
        webViewController.loadUrl(tabId, url)
    }

    fun goBack(): Boolean = webViewController.goBack(_uiState.value.activeTabId)
    fun goForward(): Boolean = webViewController.goForward(_uiState.value.activeTabId)

    fun reloadActiveTab() {
        val tab = _uiState.value.activeTab ?: return
        if (tab.isLoading) webViewController.stopLoading(tab.id) else webViewController.reload(tab.id)
    }

    fun openOmnibox() {
        _uiState.update { it.copy(overlay = ActiveOverlay.OMNIBOX, omniboxText = it.activeTab?.url.orEmpty(), suggestions = emptyList()) }
    }

    fun onOmniboxTextChange(newText: String) {
        _uiState.update { it.copy(omniboxText = newText) }
        suggestionJob?.cancel()
        if (newText.isBlank()) {
            _uiState.update { it.copy(suggestions = emptyList()) }
            return
        }
        suggestionJob = viewModelScope.launch {
            delay(120L)
            val list = app.suggestionsProvider.getSuggestions(
                query = newText,
                engine = settings.value.searchEngine,
                bookmarks = bookmarks.value,
                history = history.value,
                allowRemote = !(_uiState.value.activeTab?.isIncognito ?: false)
            )
            _uiState.update { it.copy(suggestions = list) }
        }
    }

    fun toggleDesktopMode() {
        val tab = _uiState.value.activeTab ?: return
        val next = !tab.isDesktopMode
        _uiState.update { state -> state.copy(tabs = state.tabs.map { if (it.id == tab.id) it.copy(isDesktopMode = next) else it }) }
        webViewController.applyDesktopMode(tab.id, next)
        persistCurrentTabs()
    }

    fun setTextZoom(zoom: Int) {
        val tab = _uiState.value.activeTab ?: return
        val clamped = zoom.coerceIn(75, 200)
        _uiState.update { state -> state.copy(tabs = state.tabs.map { if (it.id == tab.id) it.copy(textZoom = clamped) else it }) }
        webViewController.applyTextZoom(tab.id, clamped)
        persistCurrentTabs()
    }

    fun toggleDarkWebMode() {
        val tab = _uiState.value.activeTab ?: return
        val next = !tab.darkWebMode
        _uiState.update { state -> state.copy(tabs = state.tabs.map { if (it.id == tab.id) it.copy(darkWebMode = next) else it }) }
        webViewController.applyDarkModeForTab(tab.id, next)
        persistCurrentTabs()
    }

    fun toggleSiteAdBlock() {
        val host = runCatching { Uri.parse(_uiState.value.activeTab?.url.orEmpty()).host }.getOrNull().orEmpty()
        if (host.isBlank()) return
        settingsRepository.toggleHostAdBlockWhitelist(host)
        reloadActiveTab()
    }

    fun openFindInPage() {
        _uiState.update { it.copy(overlay = ActiveOverlay.NONE, findInPage = FindInPageState(active = true)) }
    }

    fun updateFindQuery(q: String) {
        _uiState.update { it.copy(findInPage = it.findInPage.copy(query = q)) }
        webViewController.findInPage(_uiState.value.activeTabId, q)
    }

    fun findNextMatch(forward: Boolean) = webViewController.findNext(_uiState.value.activeTabId, forward)

    fun closeFindInPage() {
        webViewController.clearFindMatches(_uiState.value.activeTabId)
        _uiState.update { it.copy(findInPage = FindInPageState(active = false)) }
    }

    fun setOverlay(overlay: ActiveOverlay) {
        if (overlay == ActiveOverlay.TABS) _uiState.value.activeTab?.id?.let { webViewController.captureThumbnail(it) }
        _uiState.update { it.copy(overlay = overlay) }
    }

    fun openAgentSheet(expanded: Boolean = false) {
        _uiState.update { it.copy(overlay = ActiveOverlay.NONE, agentSheetVisible = true, agentSheetExpanded = expanded) }
    }

    fun closeAgentSheet() {
        _uiState.update { it.copy(agentSheetVisible = false, agentSheetExpanded = false) }
    }

    fun toggleAgentSheetExpanded() {
        _uiState.update { it.copy(agentSheetExpanded = !it.agentSheetExpanded) }
    }

    fun startAgentTask(prompt: String) {
        val clean = prompt.trim()
        if (clean.isBlank()) return
        browserRepository.recordRecentTask(clean, _uiState.value.activeTab?.url.orEmpty())
        _uiState.update { it.copy(agentSheetVisible = true, agentDraftText = "") }
        agentEngine.startTask(clean)
    }

    fun askOracleDirectly(question: String) {
        val clean = question.trim()
        if (clean.isBlank()) return
        _uiState.update { it.copy(agentSheetVisible = true) }
        agentEngine.askOracleDirectly(clean)
    }

    fun runOnboardingTestTask() {
        settingsRepository.updateSettings { it.copy(onboardingCompleted = true) }
        openUrlInActiveTab("https://en.wikipedia.org")
        viewModelScope.launch {
            delay(650L)
            startAgentTask("Search Wikipedia for 'Perplexity AI', open the article, and give me a concise 3-bullet summary.")
        }
    }

    suspend fun testGeminiConnection(apiKey: String, model: String): ConnectionTestResult =
        geminiClient.testConnection(apiKey, model)

    fun isCurrentPageBookmarked(): Boolean {
        val url = _uiState.value.activeTab?.url ?: return false
        return bookmarks.value.any { it.url == url }
    }

    fun saveCurrentBookmark(title: String, folder: String) {
        val url = _uiState.value.activeTab?.url ?: return
        browserRepository.saveBookmark(url, title, folder)
        showSnackbar("Saved to $folder")
    }

    fun removeCurrentBookmark() {
        val url = _uiState.value.activeTab?.url ?: return
        browserRepository.removeBookmarkByUrl(url)
        showSnackbar("Bookmark removed")
    }

    fun dismissExternalUriBanner() { _uiState.update { it.copy(pendingExternalUri = null) } }
    fun showSnackbar(msg: String) { _uiState.update { it.copy(snackbarMessage = msg) } }
    fun clearSnackbar() { _uiState.update { it.copy(snackbarMessage = null) } }

    private fun handleWebPermissionRequest(request: PermissionRequest) {
        val origin = request.origin?.host ?: request.origin?.toString().orEmpty()
        val androidPerms = mutableListOf<String>()
        val labels = mutableListOf<String>()
        request.resources.forEach { res ->
            when (res) {
                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> { androidPerms.add(Manifest.permission.CAMERA); labels.add("Camera") }
                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> { androidPerms.add(Manifest.permission.RECORD_AUDIO); labels.add("Microphone") }
            }
        }
        if (labels.isEmpty()) { request.deny(); return }
        _uiState.update {
            it.copy(
                pendingPermissionPrompt = SitePermissionPrompt(
                    origin = origin,
                    resources = labels,
                    isGeolocation = false,
                    onGrant = {
                        _uiState.update { s -> s.copy(pendingPermissionPrompt = null) }
                        val requester = onRequestRuntimePermissions
                        if (androidPerms.isNotEmpty() && requester != null) {
                            requester(androidPerms.toTypedArray()) { granted ->
                                if (granted) request.grant(request.resources) else request.deny()
                            }
                        } else request.grant(request.resources)
                    },
                    onDeny = {
                        _uiState.update { s -> s.copy(pendingPermissionPrompt = null) }
                        request.deny()
                    }
                )
            )
        }
    }

    private fun handleGeolocationRequest(origin: String, callback: GeolocationPermissions.Callback) {
        val host = runCatching { Uri.parse(origin).host }.getOrNull() ?: origin
        _uiState.update {
            it.copy(
                pendingPermissionPrompt = SitePermissionPrompt(
                    origin = host,
                    resources = listOf("Location"),
                    isGeolocation = true,
                    onGrant = {
                        _uiState.update { s -> s.copy(pendingPermissionPrompt = null) }
                        val requester = onRequestRuntimePermissions
                        if (requester != null) {
                            requester(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) { granted ->
                                callback.invoke(origin, granted, false)
                            }
                        } else callback.invoke(origin, false, false)
                    },
                    onDeny = {
                        _uiState.update { s -> s.copy(pendingPermissionPrompt = null) }
                        callback.invoke(origin, false, false)
                    }
                )
            )
        }
    }

    // ---- AgentTabNavigator Implementation ----

    override fun getTabs(): List<BrowserTab> = _uiState.value.tabs
    override fun getActiveTabIndex(): Int = _uiState.value.tabs.indexOfFirst { it.id == _uiState.value.activeTabId }.coerceAtLeast(0)
    override fun getActiveTabId(): String = _uiState.value.activeTabId
    override fun getOracleTabId(): String? = _uiState.value.tabs.firstOrNull { it.isOracle }?.id
    override fun getOracleTabIndex(): Int? = _uiState.value.oracleTabIndex
    override fun ensureOracleAttachedInBackground() {
        _uiState.update { it.copy(oracleAttachNonce = it.oracleAttachNonce + 1) }
    }
    override fun navigateActiveTab(url: String) { viewModelScope.launch { webViewController.loadUrl(_uiState.value.activeTabId, url) } }
    override fun openNewTabAndSwitch(url: String): String = openNewTab(url = url, incognito = false)
    override fun switchToTab(index: Int): Boolean {
        val tabs = _uiState.value.tabs
        if (index !in tabs.indices) return false
        selectTab(tabs[index].id)
        return true
    }
    override fun switchToTabById(tabId: String): Boolean {
        if (_uiState.value.tabs.none { it.id == tabId }) return false
        _uiState.update { it.copy(activeTabId = tabId) }
        persistCurrentTabs()
        return true
    }
    override fun closeActiveTab(): Boolean {
        if (_uiState.value.tabs.size <= 1) return false
        closeTab(_uiState.value.activeTabId)
        return true
    }

    override fun onAgentTaskCompleted(task: String, summary: String) {
        if (isActivityInForeground) return
        val hasNotifPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!hasNotifPerm) return

        val notif = NotificationCompat.Builder(app, AgentBrowserApp.NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Agent finished: ${task.take(48)}")
            .setContentText(summary.take(140))
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary.take(400)))
            .setAutoCancel(true)
            .build()
        app.getSystemService(NotificationManager::class.java)?.notify(1001, notif)
    }

    fun flushCookies() = webViewController.flushCookies()
}
