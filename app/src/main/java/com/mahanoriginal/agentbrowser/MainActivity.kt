package com.mahanoriginal.agentbrowser

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.View
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.mahanoriginal.agentbrowser.agent.AgentRunStatus
import com.mahanoriginal.agentbrowser.data.AppLanguage
import com.mahanoriginal.agentbrowser.data.DownloadItem
import com.mahanoriginal.agentbrowser.data.PageHints
import com.mahanoriginal.agentbrowser.ui.ActiveOverlay
import com.mahanoriginal.agentbrowser.ui.BrowserViewModel
import com.mahanoriginal.agentbrowser.ui.components.AddBookmarkDialog
import com.mahanoriginal.agentbrowser.ui.components.AgentBottomPanel
import com.mahanoriginal.agentbrowser.ui.components.BookmarksScreen
import com.mahanoriginal.agentbrowser.ui.components.BottomBrowserBar
import com.mahanoriginal.agentbrowser.ui.components.BrowserMenuSheet
import com.mahanoriginal.agentbrowser.ui.components.DownloadsScreen
import com.mahanoriginal.agentbrowser.ui.components.ExternalAppBanner
import com.mahanoriginal.agentbrowser.ui.components.FindInPageBar
import com.mahanoriginal.agentbrowser.ui.components.FloatingAgentPill
import com.mahanoriginal.agentbrowser.ui.components.GestureFeedbackOverlay
import com.mahanoriginal.agentbrowser.ui.components.HistoryScreen
import com.mahanoriginal.agentbrowser.ui.components.OmniboxOverlay
import com.mahanoriginal.agentbrowser.ui.components.OnboardingScreen
import com.mahanoriginal.agentbrowser.ui.components.SettingsScreen
import com.mahanoriginal.agentbrowser.ui.components.TabSwitcherScreen
import com.mahanoriginal.agentbrowser.ui.components.TopAddressBar
import com.mahanoriginal.agentbrowser.ui.theme.AgentBrowserTheme
import com.mahanoriginal.agentbrowser.ui.theme.CometCyan
import java.io.File
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val viewModel: BrowserViewModel by viewModels()

    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null
    private var pendingPermissionCallback: ((Boolean) -> Unit)? = null

    private var speechRecognizer: SpeechRecognizer? = null
    private val voiceListeningState = mutableStateOf(false)
    private var notificationPrompted = false

    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val cb = pendingFileCallback
        pendingFileCallback = null
        if (cb == null) return@registerForActivityResult
        cb.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data))
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val allGranted = grants.values.all { it }
        val cb = pendingPermissionCallback
        pendingPermissionCallback = null
        cb?.invoke(allGranted)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        wireActivityBridges()
        handleIncomingIntent(intent)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val st = viewModel.uiState.value
                when {
                    st.overlay != ActiveOverlay.NONE -> viewModel.setOverlay(ActiveOverlay.NONE)
                    st.agentSheetVisible -> viewModel.closeAgentSheet()
                    st.findInPage.active -> viewModel.closeFindInPage()
                    viewModel.goBack() -> Unit
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })

        setContent { AgentBrowserRoot() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.isActivityInForeground = true
    }

    override fun onPause() {
        super.onPause()
        viewModel.isActivityInForeground = false
        viewModel.flushCookies()
    }

    override fun onDestroy() {
        super.onDestroy()
        speechRecognizer?.destroy()
        speechRecognizer = null
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val uri = intent.data?.toString()
            if (!uri.isNullOrBlank() && (uri.startsWith("http://") || uri.startsWith("https://"))) {
                viewModel.openNewTab(uri)
            }
        }
    }

    private fun wireActivityBridges() {
        viewModel.onRequestFileChooser = { callback, params ->
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = callback
            val chooserIntent = runCatching { params.createIntent() }.getOrElse {
                Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }
            }
            runCatching { filePickerLauncher.launch(chooserIntent) }.onFailure {
                pendingFileCallback?.onReceiveValue(null)
                pendingFileCallback = null
                viewModel.showSnackbar("No file picker app available.")
            }
        }

        viewModel.onRequestRuntimePermissions = { perms, callback ->
            val missing = perms.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
            if (missing.isEmpty()) callback(true)
            else {
                pendingPermissionCallback = callback
                permissionLauncher.launch(missing.toTypedArray())
            }
        }
    }

    private fun startVoiceInput(isPersian: Boolean) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingPermissionCallback = { granted ->
                if (granted) startVoiceInput(isPersian)
                else viewModel.showSnackbar("Microphone permission is needed for voice input.")
            }
            permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            viewModel.showSnackbar("Speech recognition is not available on this device.")
            return
        }

        speechRecognizer?.destroy()
        val sr = SpeechRecognizer.createSpeechRecognizer(this)
        speechRecognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { voiceListeningState.value = true }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { voiceListeningState.value = false }
            override fun onError(error: Int) {
                voiceListeningState.value = false
                viewModel.showSnackbar("Could not recognize speech. Try again.")
            }
            override fun onResults(results: Bundle?) {
                voiceListeningState.value = false
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    ?.takeIf { it.isNotBlank() }?.let { viewModel.appendVoiceToAgentDraft(it) }
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val langTag = if (isPersian) "fa-IR" else Locale.getDefault().toLanguageTag()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching { sr.startListening(intent) }.onFailure {
            voiceListeningState.value = false
            viewModel.showSnackbar("Voice input failed to start.")
        }
    }

    private fun maybeRequestNotificationPermission() {
        if (notificationPrompted || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        notificationPrompted = true
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }
    }

    private fun copyToClipboard(label: String, text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        viewModel.showSnackbar("Copied to clipboard")
    }

    private fun shareText(subject: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, "Share"))
    }

    private fun openUriExternally(uri: Uri) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, uri).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
        }.onFailure { viewModel.showSnackbar("No external app found to open this link.") }
    }

    private fun openDownloadItem(item: DownloadItem) {
        val file = File(item.localPath)
        if (!file.exists()) { viewModel.showSnackbar("File not found at ${item.localPath}"); return }
        runCatching {
            val uri = FileProvider.getUriForFile(this, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, item.mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, item.filename))
        }.onFailure { viewModel.showSnackbar("No app available to open ${item.filename}") }
    }

    private fun shareDownloadItem(item: DownloadItem) {
        val file = File(item.localPath)
        if (!file.exists()) { viewModel.showSnackbar("File not found."); return }
        runCatching {
            val uri = FileProvider.getUriForFile(this, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = item.mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share ${item.filename}"))
        }.onFailure { viewModel.showSnackbar("Unable to share file.") }
    }

    @Composable
    private fun AgentBrowserRoot() {
        val uiState by viewModel.uiState.collectAsState()
        val settings by viewModel.settings.collectAsState()
        val quota by viewModel.quota.collectAsState()
        val agentState by viewModel.agentState.collectAsState()
        val history by viewModel.history.collectAsState()
        val bookmarks by viewModel.bookmarks.collectAsState()
        val downloads by viewModel.downloads.collectAsState()
        val recentTasks by viewModel.recentTasks.collectAsState()

        val isPersianUi = when (settings.language) {
            AppLanguage.PERSIAN -> true
            AppLanguage.ENGLISH -> false
            AppLanguage.SYSTEM -> Locale.getDefault().language.equals("fa", ignoreCase = true)
        }
        val layoutDirection = if (isPersianUi) LayoutDirection.Rtl else LayoutDirection.Ltr
        val snackbarHostState = remember { SnackbarHostState() }
        var showBookmarkDialog by remember { mutableStateOf(false) }

        LaunchedEffect(uiState.snackbarMessage) {
            val msg = uiState.snackbarMessage
            if (!msg.isNullOrBlank()) {
                snackbarHostState.showSnackbar(msg)
                viewModel.clearSnackbar()
            }
        }

        CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
            AgentBrowserTheme(themeMode = settings.themeMode) {
                if (!settings.onboardingCompleted) {
                    OnboardingScreen(
                        defaultModel = settings.fastModel,
                        isPersianUi = isPersianUi,
                        onSaveApiKey = { viewModel.settingsRepository.saveApiKey(it) },
                        onTestConnection = { key, model -> viewModel.testGeminiConnection(key, model) },
                        onOpenAiStudio = { openUriExternally(Uri.parse("https://aistudio.google.com/apikey")) },
                        onRunTestTask = {
                            maybeRequestNotificationPermission()
                            viewModel.runOnboardingTestTask()
                        },
                        onContinueToBrowser = { viewModel.settingsRepository.updateSettings { it.copy(onboardingCompleted = true) } }
                    )
                    return@AgentBrowserTheme
                }

                val activeTab = uiState.activeTab
                val activeHost = remember(activeTab?.url) {
                    runCatching { Uri.parse(activeTab?.url.orEmpty()).host }.getOrNull().orEmpty()
                }
                val adBlockForSite = settings.adBlockEnabled &&
                    !settings.adBlockWhitelistedHosts.contains(activeHost.lowercase().removePrefix("www."))

                val isAgentActive = agentState.isManualOracleRunning ||
                    agentState.status == AgentRunStatus.RUNNING ||
                    agentState.status == AgentRunStatus.WAITING_FOR_USER ||
                    agentState.status == AgentRunStatus.CONFIRMING_SUBMIT ||
                    agentState.status == AgentRunStatus.BUDGET_REACHED

                Box(modifier = Modifier.fillMaxSize()) {
                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        topBar = {
                            Column {
                                TopAddressBar(
                                    tab = activeTab,
                                    adBlockActiveForSite = adBlockForSite,
                                    isPersianUi = isPersianUi,
                                    onAddressClick = { viewModel.openOmnibox() },
                                    onShieldClick = { viewModel.toggleSiteAdBlock() },
                                    onReloadOrStopClick = { viewModel.reloadActiveTab() }
                                )
                                if (uiState.findInPage.active) {
                                    FindInPageBar(
                                        state = uiState.findInPage,
                                        isPersianUi = isPersianUi,
                                        onQueryChange = { viewModel.updateFindQuery(it) },
                                        onPrev = { viewModel.findNextMatch(false) },
                                        onNext = { viewModel.findNextMatch(true) },
                                        onClose = { viewModel.closeFindInPage() }
                                    )
                                }
                            }
                        },
                        bottomBar = {
                            BottomBrowserBar(
                                tab = activeTab,
                                tabCount = uiState.tabs.size,
                                hasOracleTab = uiState.oracleTab != null,
                                agentRunning = isAgentActive,
                                onBack = { viewModel.goBack() },
                                onForward = { viewModel.goForward() },
                                onAiClick = {
                                    if (uiState.agentSheetVisible) viewModel.closeAgentSheet()
                                    else viewModel.openAgentSheet(expanded = false)
                                },
                                onTabsClick = { viewModel.setOverlay(ActiveOverlay.TABS) },
                                onMenuClick = { viewModel.setOverlay(ActiveOverlay.MENU) }
                            )
                        }
                    ) { innerPadding ->
                        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                            if (activeTab != null) {
                                val bgColorArgb = MaterialTheme.colorScheme.background.toArgb()
                                val oracleTabForBg = if (settings.backgroundOracleRelay) {
                                    uiState.oracleTab?.takeIf { it.id != activeTab.id }
                                } else null
                                val attachNonce = uiState.oracleAttachNonce

                                AndroidView(
                                    modifier = Modifier.fillMaxSize(),
                                    factory = { ctx ->
                                        FrameLayout(ctx).apply {
                                            layoutParams = ViewGroup.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                ViewGroup.LayoutParams.MATCH_PARENT
                                            )
                                        }
                                    },
                                    update = { container ->
                                        // Read nonce so ensureOracleAttachedInBackground() re-runs update cleanly
                                        @Suppress("UNUSED_VARIABLE")
                                        val unusedNonce = attachNonce

                                        val activeWv = viewModel.webViewController.getOrCreateWebView(activeTab)
                                        val oracleWv = oracleTabForBg?.let {
                                            viewModel.webViewController.getOrCreateWebView(it)
                                        }

                                        // Reuse a single tagged opaque blocker View between Oracle (layer 0) and Active (layer 2)
                                        // so transparent/loading pages never bleed through and touches never leak to Oracle.
                                        var blockerView: View? = null
                                        for (i in 0 until container.childCount) {
                                            val child = container.getChildAt(i)
                                            if (child.tag == "oracle_opaque_shield") {
                                                blockerView = child
                                                break
                                            }
                                        }
                                        if (oracleWv != null && blockerView == null) {
                                            blockerView = View(container.context).apply {
                                                tag = "oracle_opaque_shield"
                                                isClickable = true
                                                isFocusable = false
                                                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                                            }
                                        }
                                        blockerView?.setBackgroundColor(bgColorArgb)

                                        val desiredChildren: List<View> = if (oracleWv != null && blockerView != null) {
                                            // Keep Oracle WebView View.VISIBLE & MATCH_PARENT at index 0 so Chromium
                                            // keeps document.visibilityState === 'visible' and timers unthrottled.
                                            oracleWv.visibility = View.VISIBLE
                                            oracleWv.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                                            oracleWv.onResume()
                                            listOf(oracleWv, blockerView, activeWv)
                                        } else {
                                            listOf(activeWv)
                                        }

                                        activeWv.visibility = View.VISIBLE
                                        activeWv.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                                        activeWv.onResume()

                                        val alreadyMatches = container.childCount == desiredChildren.size &&
                                            desiredChildren.indices.all { container.getChildAt(it) === desiredChildren[it] }

                                        if (!alreadyMatches) {
                                            // Carefully preserve activeWv attached if it is already in container so
                                            // attaching/detaching the background Oracle layer NEVER fires visibilitychange
                                            // or document.hidden on the active tab!
                                            val lp = FrameLayout.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                ViewGroup.LayoutParams.MATCH_PARENT
                                            )
                                            // 1. Remove any views not in desiredChildren
                                            for (i in container.childCount - 1 downTo 0) {
                                                val child = container.getChildAt(i)
                                                if (desiredChildren.none { it === child }) {
                                                    container.removeViewAt(i)
                                                }
                                            }
                                            // 2. Insert missing views at their target Z-order without detaching activeWv
                                            desiredChildren.forEachIndexed { targetIdx, view ->
                                                if (view.parent !== container) {
                                                    (view.parent as? ViewGroup)?.removeView(view)
                                                    container.addView(view, targetIdx.coerceAtMost(container.childCount), lp)
                                                }
                                            }
                                            // 3. Ensure activeWv is always on top
                                            if (container.childCount > 1 && container.getChildAt(container.childCount - 1) !== activeWv) {
                                                activeWv.bringToFront()
                                            }
                                        }
                                    }
                                )
                            }

                            GestureFeedbackOverlay(uiState.pullProgress, uiState.edgeSwipeDirection, uiState.edgeSwipeProgress)

                            ExternalAppBanner(
                                uri = uiState.pendingExternalUri,
                                isPersianUi = isPersianUi,
                                onOpenExternally = { uri -> viewModel.dismissExternalUriBanner(); openUriExternally(uri) },
                                onDismiss = { viewModel.dismissExternalUriBanner() }
                            )

                            if (!uiState.agentSheetVisible && isAgentActive) {
                                FloatingAgentPill(
                                    agentState = agentState,
                                    onExpand = { viewModel.openAgentSheet(expanded = false) },
                                    onStop = { viewModel.agentEngine.stop() },
                                    modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 12.dp)
                                )
                            }
                        }
                    }

                    // Agent Bottom Panel rendered cleanly ABOVE Scaffold so IME keyboard never crushes or covers the text input
                    if (uiState.agentSheetVisible) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.42f))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { viewModel.closeAgentSheet() }
                                )
                        )
                        Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                            AgentBottomPanel(
                                agentState = agentState,
                                promptText = uiState.agentDraftText,
                                onPromptChange = { viewModel.updateAgentDraftText(it) },
                                expanded = uiState.agentSheetExpanded,
                                tabs = uiState.tabs,
                                oracleTab = uiState.oracleTab,
                                oracleTabIndex = uiState.oracleTabIndex,
                                oracleRelayMode = settings.oracleRelayMode,
                                pageHints = activeTab?.pageHints ?: PageHints(),
                                recentTasks = recentTasks,
                                isListeningVoice = voiceListeningState.value,
                                isPersianUi = isPersianUi,
                                onSelectOracleTab = { viewModel.setOracleTab(it) },
                                onStartVoiceInput = { startVoiceInput(isPersianUi) },
                                onRunTask = {
                                    maybeRequestNotificationPermission()
                                    viewModel.startAgentTask(it)
                                },
                                onAskOracleManual = { viewModel.askOracleDirectly(it) },
                                onClearOracleResult = { viewModel.agentEngine.clearManualOracleResult() },
                                onStop = { viewModel.agentEngine.stop() },
                                onResetNewTask = { viewModel.agentEngine.resetToIdle() },
                                onSubmitUserReply = { viewModel.agentEngine.submitUserReply(it) },
                                onResolveSubmitConfirm = { viewModel.agentEngine.resolveSubmitConfirmation(it) },
                                onContinueBudget = { viewModel.agentEngine.continuePastBudget(20) },
                                onCopyText = { copyToClipboard("Agent Browser", it) },
                                onShareSummary = { shareText("Agent Browser Summary", it) },
                                onOpenSettings = { viewModel.closeAgentSheet(); viewModel.setOverlay(ActiveOverlay.SETTINGS) },
                                onToggleExpanded = { viewModel.toggleAgentSheetExpanded() },
                                onCollapse = { viewModel.closeAgentSheet() },
                                onDeleteRecentTask = { viewModel.browserRepository.deleteRecentTask(it) }
                            )
                        }
                    }

                    // Full-screen & Modal Overlays
                    when (uiState.overlay) {
                        ActiveOverlay.OMNIBOX -> OmniboxOverlay(
                            query = uiState.omniboxText,
                            suggestions = uiState.suggestions,
                            isPersianUi = isPersianUi,
                            onQueryChange = { viewModel.onOmniboxTextChange(it) },
                            onSubmit = { viewModel.navigateFromOmnibox(it) },
                            onDismiss = { viewModel.setOverlay(ActiveOverlay.NONE) }
                        )

                        ActiveOverlay.TABS -> TabSwitcherScreen(
                            tabs = uiState.tabs,
                            activeTabId = uiState.activeTabId,
                            thumbnails = uiState.thumbnails,
                            canRestoreClosed = uiState.closedTabs.isNotEmpty(),
                            isPersianUi = isPersianUi,
                            onSelectTab = { viewModel.selectTab(it) },
                            onToggleOracleTab = { viewModel.toggleOracleTab(it) },
                            onCloseTab = { viewModel.closeTab(it) },
                            onDuplicateTab = { viewModel.duplicateTab(it) },
                            onNewTab = { viewModel.openNewTab(incognito = false) },
                            onNewIncognitoTab = { viewModel.openNewTab(incognito = true) },
                            onRestoreClosed = { viewModel.restoreLastClosedTab() },
                            onCloseSwitcher = { viewModel.setOverlay(ActiveOverlay.NONE) }
                        )

                        ActiveOverlay.MENU -> BrowserMenuSheet(
                            tab = activeTab,
                            isBookmarked = viewModel.isCurrentPageBookmarked(),
                            adBlockActiveForSite = adBlockForSite,
                            isPersianUi = isPersianUi,
                            onDismiss = { viewModel.setOverlay(ActiveOverlay.NONE) },
                            onToggleOracleTab = {
                                activeTab?.let { viewModel.toggleOracleTab(it.id) }
                                viewModel.setOverlay(ActiveOverlay.NONE)
                            },
                            onOpenBookmarkDialog = { viewModel.setOverlay(ActiveOverlay.NONE); showBookmarkDialog = true },
                            onRemoveBookmark = { viewModel.removeCurrentBookmark(); viewModel.setOverlay(ActiveOverlay.NONE) },
                            onToggleDesktop = { viewModel.toggleDesktopMode() },
                            onToggleDarkWeb = { viewModel.toggleDarkWebMode() },
                            onTextZoomChange = { viewModel.setTextZoom(it) },
                            onFindInPage = { viewModel.openFindInPage() },
                            onToggleSiteAdBlock = { viewModel.toggleSiteAdBlock() },
                            onSharePage = { activeTab?.let { shareText(it.title, it.url) } },
                            onCopyLink = { activeTab?.let { copyToClipboard("URL", it.url) } },
                            onOpenExternal = { activeTab?.url?.let { u -> runCatching { openUriExternally(Uri.parse(u)) } } },
                            onOpenHistory = { viewModel.setOverlay(ActiveOverlay.HISTORY) },
                            onOpenBookmarks = { viewModel.setOverlay(ActiveOverlay.BOOKMARKS) },
                            onOpenDownloads = { viewModel.setOverlay(ActiveOverlay.DOWNLOADS) },
                            onOpenSettings = { viewModel.setOverlay(ActiveOverlay.SETTINGS) }
                        )

                        ActiveOverlay.HISTORY -> HistoryScreen(
                            history = history,
                            isPersianUi = isPersianUi,
                            onOpenUrl = { viewModel.openUrlInActiveTab(it) },
                            onDeleteItem = { viewModel.browserRepository.deleteHistoryItem(it) },
                            onClearAll = { viewModel.browserRepository.clearHistory() },
                            onBack = { viewModel.setOverlay(ActiveOverlay.NONE) }
                        )

                        ActiveOverlay.BOOKMARKS -> BookmarksScreen(
                            bookmarks = bookmarks,
                            isPersianUi = isPersianUi,
                            onOpenUrl = { viewModel.openUrlInActiveTab(it) },
                            onDeleteBookmark = { viewModel.browserRepository.removeBookmark(it) },
                            onAddCurrentPage = { showBookmarkDialog = true },
                            onBack = { viewModel.setOverlay(ActiveOverlay.NONE) }
                        )

                        ActiveOverlay.DOWNLOADS -> DownloadsScreen(
                            downloads = downloads,
                            isPersianUi = isPersianUi,
                            onOpenDownload = { openDownloadItem(it) },
                            onShareDownload = { shareDownloadItem(it) },
                            onDeleteDownload = { viewModel.browserRepository.deleteDownload(it) },
                            onBack = { viewModel.setOverlay(ActiveOverlay.NONE) }
                        )

                        ActiveOverlay.SETTINGS -> SettingsScreen(
                            settings = settings,
                            quota = quota,
                            oracleTab = uiState.oracleTab,
                            oracleTabIndex = uiState.oracleTabIndex,
                            resetCountdown = viewModel.settingsRepository.hoursMinutesUntilPacificMidnight(),
                            initialApiKey = viewModel.settingsRepository.getApiKey(),
                            isPersianUi = isPersianUi,
                            onSaveApiKey = { viewModel.settingsRepository.saveApiKey(it) },
                            onClearOracleTab = { viewModel.setOracleTab(null) },
                            onUpdateSettings = { viewModel.settingsRepository.updateSettings(it) },
                            onTestConnection = { key, model -> viewModel.testGeminiConnection(key, model) },
                            onOpenAiStudio = { openUriExternally(Uri.parse("https://aistudio.google.com/apikey")) },
                            onBack = { viewModel.setOverlay(ActiveOverlay.NONE) }
                        )

                        ActiveOverlay.NONE -> Unit
                    }

                    if (showBookmarkDialog && activeTab != null) {
                        AddBookmarkDialog(
                            initialTitle = activeTab.title,
                            existingFolders = bookmarks.map { it.folder }.distinct(),
                            isPersianUi = isPersianUi,
                            onSave = { title, folder -> viewModel.saveCurrentBookmark(title, folder); showBookmarkDialog = false },
                            onDismiss = { showBookmarkDialog = false }
                        )
                    }

                    uiState.pendingPermissionPrompt?.let { prompt ->
                        AlertDialog(
                            onDismissRequest = prompt.onDeny,
                            title = { Text(if (isPersianUi) "درخواست دسترسی وب‌سایت" else "Site Permission Request") },
                            text = {
                                Text(
                                    if (isPersianUi) "سایت ${prompt.origin} درخواست دسترسی به ${prompt.resources.joinToString("، ")} دارد."
                                    else "${prompt.origin} wants to access your ${prompt.resources.joinToString(", ")}."
                                )
                            },
                            confirmButton = { TextButton(onClick = prompt.onGrant) { Text(if (isPersianUi) "اجازه" else "Allow", color = CometCyan) } },
                            dismissButton = { TextButton(onClick = prompt.onDeny) { Text(if (isPersianUi) "رد" else "Deny") } }
                        )
                    }
                }
            }
        }
    }
}
