package com.mahanoriginal.agentbrowser.browser

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Message
import android.util.Base64
import android.util.LruCache
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.mahanoriginal.agentbrowser.agent.DomSnapshot
import com.mahanoriginal.agentbrowser.agent.JsActionResult
import com.mahanoriginal.agentbrowser.agent.OracleBaseline
import com.mahanoriginal.agentbrowser.agent.OraclePollResult
import com.mahanoriginal.agentbrowser.agent.OracleSubmitResult
import com.mahanoriginal.agentbrowser.agent.OracleVerifyResult
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import com.mahanoriginal.agentbrowser.data.BrowserTab
import com.mahanoriginal.agentbrowser.data.InteractionSpeed
import com.mahanoriginal.agentbrowser.data.PageHints
import com.mahanoriginal.agentbrowser.data.SettingsRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.random.Random
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

data class WebViewCallbacks(
    val onTabStateUpdated: (tabId: String, updater: (BrowserTab) -> BrowserTab) -> Unit,
    val onPageCommittedForHistory: (tabId: String, url: String, title: String) -> Unit,
    val onAdOrPopupBlocked: (tabId: String) -> Unit,
    val onExternalAppBlocked: (tabId: String, uri: Uri) -> Unit,
    val onDownloadRequested: (url: String, userAgent: String, contentDisposition: String, mimeType: String) -> Unit,
    val onFileChooserRequested: (callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams) -> Unit,
    val onWebPermissionRequested: (request: PermissionRequest) -> Unit,
    val onGeolocationRequested: (origin: String, callback: GeolocationPermissions.Callback) -> Unit,
    val onFindMatchesUpdated: (activeOrdinal: Int, totalMatches: Int) -> Unit,
    val onThumbnailCaptured: (tabId: String, bitmap: Bitmap) -> Unit,
    val onPullProgress: (Float) -> Unit,
    val onPullRefresh: () -> Unit,
    val onEdgeSwipeProgress: (direction: Int, progress: Float) -> Unit,
    val onEdgeSwipeTriggered: (direction: Int) -> Unit
)

class WebViewController(
    private val context: Context,
    private val adBlocker: AdBlocker,
    private val settingsRepository: SettingsRepository
) {
    private val webViews = ConcurrentHashMap<String, AgentWebView>()
    private val loadingState = ConcurrentHashMap<String, AtomicBoolean>()
    private val tabDarkMode = ConcurrentHashMap<String, Boolean>()
    private val snapshotCache = LruCache<String, DomSnapshot>(24)
    private var warmSpareWebView: AgentWebView? = null
    private var callbacks: WebViewCallbacks? = null

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }

    private val agentDomJs: String by lazy {
        runCatching {
            context.assets.open("agent_dom.js").bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }

    private val defaultMobileUa: String by lazy {
        runCatching { WebSettings.getDefaultUserAgent(context) }.getOrDefault(
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        )
    }

    fun attachCallbacks(cb: WebViewCallbacks) {
        callbacks = cb
    }

    fun warmUpSpare() {
        if (warmSpareWebView == null) {
            runCatching {
                warmSpareWebView = AgentWebView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun getOrCreateWebView(tab: BrowserTab): AgentWebView {
        webViews[tab.id]?.let { return it }

        val webView = warmSpareWebView?.also { warmSpareWebView = null } ?: AgentWebView(context)
        webView.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )

        configureWebView(webView, tab)
        webViews[tab.id] = webView
        loadingState[tab.id] = AtomicBoolean(false)
        tabDarkMode[tab.id] = tab.darkWebMode

        if (tab.url.isNotBlank()) {
            webView.loadUrl(tab.url)
        }
        return webView
    }

    fun getExistingWebView(tabId: String): AgentWebView? = webViews[tabId]

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView(wv: AgentWebView, tab: BrowserTab) {
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(wv, !tab.isIncognito)

        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = !tab.isIncognito
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            allowFileAccess = false
            allowContentAccess = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(true)
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            cacheMode = if (tab.isIncognito) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
            textZoom = tab.textZoom
            userAgentString = if (tab.isDesktopMode) DESKTOP_USER_AGENT else defaultMobileUa
            setGeolocationEnabled(true)
        }

        applyDarkMode(wv, tab.darkWebMode)

        wv.onPullProgress = { frac -> callbacks?.onPullProgress?.invoke(frac) }
        wv.onPullRefreshTriggered = { callbacks?.onPullRefresh?.invoke() }
        wv.onEdgeSwipeProgress = { dir, prog -> callbacks?.onEdgeSwipeProgress?.invoke(dir, prog) }
        wv.onEdgeSwipeTriggered = { dir -> callbacks?.onEdgeSwipeTriggered?.invoke(dir) }

        wv.setFindListener { activeMatchOrdinal, numberOfMatches, _ ->
            callbacks?.onFindMatchesUpdated?.invoke(activeMatchOrdinal, numberOfMatches)
        }

        wv.setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
            callbacks?.onDownloadRequested?.invoke(
                url.orEmpty(),
                userAgent.orEmpty(),
                contentDisposition.orEmpty(),
                mimetype.orEmpty()
            )
        })

        val tabId = tab.id
        val isIncognito = tab.isIncognito

        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val reqUrl = request?.url?.toString() ?: return null
                if (request.isForMainFrame) return null
                val currentPageHost = runCatching { Uri.parse(view?.url ?: "").host }.getOrNull()
                if (adBlocker.shouldBlock(reqUrl, currentPageHost)) {
                    callbacks?.onAdOrPopupBlocked?.invoke(tabId)
                    return adBlocker.emptyResponse()
                }
                return null
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase().orEmpty()

                if (scheme == "http" || scheme == "https" || scheme == "about") {
                    val host = uri.host?.lowercase().orEmpty()
                    val pageHost = runCatching { Uri.parse(view?.url ?: "").host?.lowercase() }.getOrNull().orEmpty()
                    if (settingsRepository.isAdBlockEnabledForHost(pageHost) &&
                        host.isNotEmpty() && host != pageHost && adBlocker.isDomainBlocked(host)
                    ) {
                        callbacks?.onAdOrPopupBlocked?.invoke(tabId)
                        return true
                    }
                    return false
                }

                callbacks?.onExternalAppBlocked?.invoke(tabId, uri)
                return true
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                loadingState[tabId]?.set(true)
                val safeUrl = url.orEmpty()
                callbacks?.onTabStateUpdated?.invoke(tabId) { current ->
                    current.copy(
                        url = safeUrl.ifBlank { current.url },
                        isLoading = true,
                        progress = 12,
                        blockedCount = 0,
                        canGoBack = view?.canGoBack() == true,
                        canGoForward = view?.canGoForward() == true
                    )
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                loadingState[tabId]?.set(false)
                val safeUrl = url.orEmpty()
                val title = view?.title?.takeIf { it.isNotBlank() } ?: safeUrl

                view?.evaluateJavascript(agentDomJs, null)
                view?.evaluateJavascript("window.__agentTrackDomMutation && window.__agentTrackDomMutation();", null)

                if (!WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                    val darkEnabled = tabDarkMode[tabId] ?: settingsRepository.settings.value.darkWebPagesDefault
                    view?.evaluateJavascript(
                        "window.__agentSetDarkModeCss && window.__agentSetDarkModeCss($darkEnabled);",
                        null
                    )
                }

                view?.evaluateJavascript("window.__agentPageHints ? window.__agentPageHints() : ''") { raw ->
                    val unquoted = unquoteJsResult(raw)
                    if (unquoted.startsWith("{")) {
                        runCatching {
                            val obj = json.parseToJsonElement(unquoted).jsonObject
                            val hints = PageHints(
                                hasForm = obj["hasForm"]?.jsonPrimitive?.booleanOrNull == true,
                                hasPrices = obj["hasPrices"]?.jsonPrimitive?.booleanOrNull == true,
                                isPersian = obj["isPersian"]?.jsonPrimitive?.booleanOrNull == true
                            )
                            callbacks?.onTabStateUpdated?.invoke(tabId) { it.copy(pageHints = hints) }
                        }
                    }
                }

                callbacks?.onTabStateUpdated?.invoke(tabId) { current ->
                    current.copy(
                        url = safeUrl.ifBlank { current.url },
                        title = title,
                        isLoading = false,
                        progress = 100,
                        canGoBack = view?.canGoBack() == true,
                        canGoForward = view?.canGoForward() == true
                    )
                }

                if (!isIncognito && safeUrl.startsWith("http")) {
                    callbacks?.onPageCommittedForHistory?.invoke(tabId, safeUrl, title)
                    CookieManager.getInstance().flush()
                }

                view?.postDelayed({ captureThumbnail(tabId) }, 250L)
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                callbacks?.onTabStateUpdated?.invoke(tabId) { current ->
                    current.copy(
                        progress = newProgress,
                        isLoading = newProgress < 100,
                        canGoBack = view?.canGoBack() == true,
                        canGoForward = view?.canGoForward() == true
                    )
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (!title.isNullOrBlank()) {
                    callbacks?.onTabStateUpdated?.invoke(tabId) { current -> current.copy(title = title) }
                }
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                val pageHost = runCatching { Uri.parse(view?.url ?: "").host }.getOrNull().orEmpty()
                if (!isUserGesture) {
                    callbacks?.onAdOrPopupBlocked?.invoke(tabId)
                    return false
                }
                val extraUrl = view?.hitTestResult?.extra
                if (!extraUrl.isNullOrBlank() && (extraUrl.startsWith("http://") || extraUrl.startsWith("https://"))) {
                    view.loadUrl(extraUrl)
                }
                return false
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                if (filePathCallback == null || fileChooserParams == null) return false
                callbacks?.onFileChooserRequested?.invoke(filePathCallback, fileChooserParams)
                return true
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                if (request == null) return
                callbacks?.onWebPermissionRequested?.invoke(request)
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                if (origin == null || callback == null) return
                callbacks?.onGeolocationRequested?.invoke(origin, callback)
            }
        }
    }

    fun applyDesktopMode(tabId: String, desktop: Boolean) {
        val wv = webViews[tabId] ?: return
        wv.settings.userAgentString = if (desktop) DESKTOP_USER_AGENT else defaultMobileUa
        wv.settings.useWideViewPort = true
        wv.settings.loadWithOverviewMode = true
        wv.reload()
    }

    fun applyTextZoom(tabId: String, zoom: Int) {
        val wv = webViews[tabId] ?: return
        wv.settings.textZoom = zoom.coerceIn(50, 200)
    }

    fun applyDarkModeForTab(tabId: String, enabled: Boolean) {
        tabDarkMode[tabId] = enabled
        val wv = webViews[tabId] ?: return
        applyDarkMode(wv, enabled)
    }

    private fun applyDarkMode(wv: WebView, enabled: Boolean) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(wv.settings, enabled)
        } else {
            wv.evaluateJavascript("window.__agentSetDarkModeCss && window.__agentSetDarkModeCss($enabled);", null)
        }
    }

    fun loadUrl(tabId: String, url: String) {
        webViews[tabId]?.loadUrl(url)
    }

    fun goBack(tabId: String): Boolean {
        val wv = webViews[tabId] ?: return false
        if (wv.canGoBack()) {
            wv.goBack()
            return true
        }
        return false
    }

    fun goForward(tabId: String): Boolean {
        val wv = webViews[tabId] ?: return false
        if (wv.canGoForward()) {
            wv.goForward()
            return true
        }
        return false
    }

    fun reload(tabId: String) {
        webViews[tabId]?.reload()
    }

    fun stopLoading(tabId: String) {
        webViews[tabId]?.stopLoading()
    }

    fun findInPage(tabId: String, query: String) {
        val wv = webViews[tabId] ?: return
        if (query.isBlank()) {
            wv.clearMatches()
            callbacks?.onFindMatchesUpdated?.invoke(0, 0)
        } else {
            wv.findAllAsync(query)
        }
    }

    fun findNext(tabId: String, forward: Boolean) {
        webViews[tabId]?.findNext(forward)
    }

    fun clearFindMatches(tabId: String) {
        webViews[tabId]?.clearMatches()
        callbacks?.onFindMatchesUpdated?.invoke(0, 0)
    }

    fun destroyTab(tabId: String, wasLastIncognito: Boolean = false) {
        loadingState.remove(tabId)
        tabDarkMode.remove(tabId)
        val wv = webViews.remove(tabId) ?: return
        (wv.parent as? ViewGroup)?.removeView(wv)
        wv.stopLoading()
        wv.clearHistory()
        wv.destroy()
        if (wasLastIncognito) {
        }
    }

    fun flushCookies() {
        runCatching { CookieManager.getInstance().flush() }
    }

    fun startSystemDownload(
        url: String,
        userAgent: String,
        contentDisposition: String,
        mimeType: String
    ): Triple<Long, String, String>? {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        val guessedName = URLUtil.guessFileName(url, contentDisposition, mimeType)
            .ifBlank { "download_${System.currentTimeMillis()}" }
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return null

        if (uri.scheme != "http" && uri.scheme != "https") return null
        val req = DownloadManager.Request(uri).apply {
            setTitle(guessedName)
            setDescription("Agent Browser Download")
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            val cookies = CookieManager.getInstance().getCookie(url)
            if (!cookies.isNullOrBlank()) addRequestHeader("Cookie", cookies)
            if (userAgent.isNotBlank()) addRequestHeader("User-Agent", userAgent)
            if (mimeType.isNotBlank()) setMimeType(mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, guessedName)
            } else {
                setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, guessedName)
            }
        }

        val downloadId = runCatching { dm.enqueue(req) }.getOrNull() ?: return null
        val path = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "${Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath}/$guessedName"
        } else {
            "${context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.absolutePath}/$guessedName"
        }
        return Triple(downloadId, guessedName, path)
    }

    suspend fun evaluateJs(tabId: String, script: String, timeoutMs: Long = 5000L): String? {
        return withContext(Dispatchers.Main) {
            val wv = webViews[tabId] ?: return@withContext null
            val deferred = CompletableDeferred<String?>()
            wv.evaluateJavascript(script) { value ->
                deferred.complete(unquoteJsResult(value))
            }
            withTimeoutOrNull(timeoutMs) { deferred.await() }
        }
    }

    suspend fun ensureRuntimeInjected(tabId: String) {
        val ready = evaluateJs(tabId, "Boolean(window.__agentBrowserRuntimeReady)", 2000L)
        if (ready != "true") {
            evaluateJs(tabId, agentDomJs, 3000L)
            evaluateJs(tabId, "window.__agentTrackDomMutation && window.__agentTrackDomMutation();", 1500L)
        }
    }

    suspend fun observePage(tabId: String): DomSnapshot {
        ensureRuntimeInjected(tabId)
        val raw = evaluateJs(tabId, "window.__agentObserve ? window.__agentObserve() : ''", 5000L)
        if (!raw.isNullOrBlank() && raw.startsWith("{")) {
            val parsed = runCatching { json.decodeFromString(DomSnapshot.serializer(), raw) }.getOrNull()
            if (parsed != null) {
                if (parsed.url.isNotBlank()) snapshotCache.put(parsed.url, parsed)
                return parsed
            }
        }
        val fallbackUrl = withContext(Dispatchers.Main) { webViews[tabId]?.url.orEmpty() }
        val fallbackTitle = withContext(Dispatchers.Main) { webViews[tabId]?.title.orEmpty() }
        return snapshotCache.get(fallbackUrl) ?: DomSnapshot(url = fallbackUrl, title = fallbackTitle)
    }

    fun getCachedSnapshot(url: String): DomSnapshot? = snapshotCache.get(url)

    suspend fun executeJsAction(tabId: String, actionJson: String): JsActionResult {
        ensureRuntimeInjected(tabId)
        val raw = evaluateJs(
            tabId,
            "window.__agentAct ? window.__agentAct($actionJson) : JSON.stringify({ok:false,message:'Runtime missing'})",
            5000L
        )
        if (!raw.isNullOrBlank() && raw.startsWith("{")) {
            runCatching { return json.decodeFromString(JsActionResult.serializer(), raw) }
        }
        return JsActionResult(ok = false, message = "No response from page script")
    }

    suspend fun getElementMeta(tabId: String, elementId: Int): String? {
        ensureRuntimeInjected(tabId)
        return evaluateJs(
            tabId,
            "window.__agentGetElementMeta ? window.__agentGetElementMeta($elementId) : ''",
            2000L
        )
    }

    suspend fun clearHighlight(tabId: String) {
        evaluateJs(tabId, "window.__agentClearHighlight && window.__agentClearHighlight();", 1500L)
    }

    suspend fun waitForMatch(tabId: String, selectorOrText: String, timeoutMs: Int): Boolean {
        val capped = timeoutMs.coerceIn(300, 8000)
        val escaped = json.encodeToString(String.serializer(), selectorOrText)
        val deadline = System.currentTimeMillis() + capped
        while (System.currentTimeMillis() < deadline) {
            ensureRuntimeInjected(tabId)
            val matched = evaluateJs(tabId, "window.__agentCheckMatch && window.__agentCheckMatch($escaped)", 1500L)
            if (matched == "true") return true
            delay(150L)
        }
        return false
    }

    suspend fun waitForPageSettle(tabId: String, maxWaitMs: Long = 3500L) {
        val start = System.currentTimeMillis()
        delay(80L)
        while (System.currentTimeMillis() - start < maxWaitMs) {
            val isStillLoading = loadingState[tabId]?.get() == true
            if (!isStillLoading) {
                val msQuiet = evaluateJs(
                    tabId,
                    "window.__agentMsSinceLastMutation ? window.__agentMsSinceLastMutation() : 999",
                    1000L
                )?.toLongOrNull() ?: 999L
                if (msQuiet >= 180L) return
            }
            delay(100L)
        }
    }

    suspend fun captureCompressedScreenshotBase64(tabId: String): String? {
        val rawBitmap = withContext(Dispatchers.Main) {
            val wv = webViews[tabId] ?: return@withContext null
            if (wv.width <= 0 || wv.height <= 0) return@withContext null
            runCatching {
                val bmp = Bitmap.createBitmap(wv.width, wv.height, Bitmap.Config.RGB_565)
                val canvas = Canvas(bmp)
                wv.draw(canvas)
                bmp
            }.getOrNull()
        } ?: return null

        return withContext(Dispatchers.Default) {
            try {
                val maxW = 768
                val scaled = if (rawBitmap.width > maxW) {
                    val ratio = maxW.toFloat() / rawBitmap.width.toFloat()
                    val targetH = (rawBitmap.height * ratio).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(rawBitmap, maxW, targetH, true).also { rawBitmap.recycle() }
                } else {
                    rawBitmap
                }
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 60, out)
                scaled.recycle()
                Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            } catch (_: Exception) {
                runCatching { rawBitmap.recycle() }
                null
            }
        }
    }

    fun captureThumbnail(tabId: String) {
        val wv = webViews[tabId] ?: return
        if (wv.width <= 0 || wv.height <= 0) return
        runCatching {
            val targetW = 280
            val scale = targetW.toFloat() / wv.width.toFloat()
            val targetH = (wv.height * scale).toInt().coerceIn(160, 420)
            val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.RGB_565)
            val canvas = Canvas(bmp)
            canvas.scale(scale, scale)
            wv.draw(canvas)
            callbacks?.onThumbnailCaptured?.invoke(tabId, bmp)
        }
    }


    // ---- Oracle Tab Relay JS Bridge ----

    suspend fun oracleSnapshot(tabId: String): OracleBaseline {
        ensureRuntimeInjected(tabId)
        val raw = evaluateJs(tabId, "window.__agentOracleSnapshot ? window.__agentOracleSnapshot() : ''", 4000L)
        if (!raw.isNullOrBlank() && raw.startsWith("{")) {
            runCatching { return json.decodeFromString(OracleBaseline.serializer(), raw) }
        }
        return OracleBaseline()
    }

    suspend fun oracleSubmit(tabId: String, text: String, method: String = "auto"): OracleSubmitResult {
        // Two-phase submit: type first, give the framework time to enable the
        // send button (React re-render), then click. Reading the button in the
        // same tick as typing sees it still disabled, especially in background.
        if (method != "type_only" && method != "click_only") {
            val typed = oracleSubmit(tabId, text, "type_only")
            if (!typed.ok) return typed
            // Poll up to 5s for the send button to become enabled; frameworks
            // can take a while to register the typed text, especially hidden.
            val deadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline) {
                val raw = evaluateJs(
                    tabId,
                    "window.__agentOracleSendState ? window.__agentOracleSendState() : '{}'",
                    2000L
                ).orEmpty()
                val found = raw.contains("\"found\":true") || raw.contains("\"found\": true")
                val disabled = raw.contains("\"disabled\":true") || raw.contains("\"disabled\": true")
                if (found && !disabled) break
                delay(400L)
            }
            return oracleSubmit(tabId, text, "click_only")
        }
        ensureRuntimeInjected(tabId)
        val payload = buildJsonObject {
            put("text", text)
            put("method", method)
        }.toString()
        val raw = evaluateJs(
            tabId,
            "window.__agentOracleSubmit ? window.__agentOracleSubmit($payload) : JSON.stringify({ok:false,message:'Oracle runtime missing'})",
            5000L
        )
        if (!raw.isNullOrBlank() && raw.startsWith("{")) {
            runCatching { return json.decodeFromString(OracleSubmitResult.serializer(), raw) }
        }
        return OracleSubmitResult(ok = false, message = "No response from Oracle tab script.")
    }

    suspend fun oracleVerifySubmitted(tabId: String, baseline: OracleBaseline): OracleVerifyResult {
        ensureRuntimeInjected(tabId)
        val baseJson = json.encodeToString(OracleBaseline.serializer(), baseline)
        val raw = evaluateJs(
            tabId,
            "window.__agentOracleVerifySubmitted ? window.__agentOracleVerifySubmitted($baseJson) : ''",
            3500L
        )
        if (!raw.isNullOrBlank() && raw.startsWith("{")) {
            runCatching { return json.decodeFromString(OracleVerifyResult.serializer(), raw) }
        }
        return OracleVerifyResult(submitted = false)
    }

    suspend fun oraclePollState(tabId: String, baseline: OracleBaseline): OraclePollResult {
        ensureRuntimeInjected(tabId)
        val baseJson = json.encodeToString(OracleBaseline.serializer(), baseline)
        val raw = evaluateJs(
            tabId,
            "window.__agentOraclePollState ? window.__agentOraclePollState($baseJson) : ''",
            4000L
        )
        if (!raw.isNullOrBlank() && raw.startsWith("{")) {
            runCatching { return json.decodeFromString(OraclePollResult.serializer(), raw) }
        }
        return OraclePollResult()
    }


    /**
     * Waits until an Oracle WebView (especially a cold-created background one) has finished
     * loading enough to render its chat composer, or until maxWaitMs elapses.
     */
    suspend fun waitForOracleReady(tabId: String, maxWaitMs: Long = 15_000L): Boolean {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < maxWaitMs) {
            currentCoroutineContext().ensureActive()
            val isLoadingNow = loadingState[tabId]?.get() == true
            ensureRuntimeInjected(tabId)
            val raw = evaluateJs(tabId, "window.__agentOracleReady ? window.__agentOracleReady() : ''", 2500L)
            if (!raw.isNullOrBlank() && raw.startsWith("{")) {
                val parsed = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                val readyState = parsed?.get("readyState")?.jsonPrimitive?.contentOrNull.orEmpty()
                val hasComposer = parsed?.get("hasComposer")?.jsonPrimitive?.booleanOrNull == true
                if (hasComposer && (readyState == "complete" || readyState == "interactive" || !isLoadingNow)) {
                    return true
                }
            }
            delay(350L)
        }
        return false
    }

    // ---- Natural Interaction Execution (v1.2.0 — Cancellable Kotlin-paced) ----

    suspend fun executeClickNatural(
        tabId: String,
        elementId: Int,
        speed: InteractionSpeed
    ): JsActionResult {
        ensureRuntimeInjected(tabId)
        val prepRaw = evaluateJs(tabId, "window.__agentClickPrepare ? window.__agentClickPrepare($elementId) : ''", 3000L)
        val prepObj = runCatching {
            if (!prepRaw.isNullOrBlank() && prepRaw.startsWith("{")) json.parseToJsonElement(prepRaw).jsonObject else null
        }.getOrNull()
        if (prepObj == null || prepObj["ok"]?.jsonPrimitive?.booleanOrNull != true) {
            val err = prepObj?.get("message")?.jsonPrimitive?.contentOrNull ?: "Element #$elementId not found"
            return JsActionResult(ok = false, message = err)
        }

        val startX = prepObj["startX"]?.jsonPrimitive?.intOrNull ?: 180
        val startY = prepObj["startY"]?.jsonPrimitive?.intOrNull ?: 360

        // Let smooth scroll settle before reading target bounding box
        val scrollWait = when (speed) {
            InteractionSpeed.FAST -> Random.nextLong(140L, 230L)
            InteractionSpeed.NATURAL -> Random.nextLong(260L, 420L)
            InteractionSpeed.SLOW -> Random.nextLong(420L, 620L)
        }
        delay(scrollWait)
        currentCoroutineContext().ensureActive()

        val centerRaw = evaluateJs(tabId, "window.__agentGetElementCenter ? window.__agentGetElementCenter($elementId) : ''", 2500L)
        val centerObj = runCatching {
            if (!centerRaw.isNullOrBlank() && centerRaw.startsWith("{")) json.parseToJsonElement(centerRaw).jsonObject else null
        }.getOrNull()
        if (centerObj == null || centerObj["ok"]?.jsonPrimitive?.booleanOrNull != true) {
            val err = centerObj?.get("message")?.jsonPrimitive?.contentOrNull ?: "Element #$elementId missing after scroll"
            return JsActionResult(ok = false, message = err)
        }

        val targetX = centerObj["x"]?.jsonPrimitive?.intOrNull ?: startX
        val targetY = centerObj["y"]?.jsonPrimitive?.intOrNull ?: startY

        // Interpolated pointer trajectory with subtle mid-path jitter
        val moveSteps = when (speed) {
            InteractionSpeed.FAST -> 3
            InteractionSpeed.NATURAL -> Random.nextInt(4, 7)
            InteractionSpeed.SLOW -> Random.nextInt(6, 9)
        }
        for (step in 1..moveSteps) {
            currentCoroutineContext().ensureActive()
            val t = step.toFloat() / moveSteps.toFloat()
            val isLast = step == moveSteps
            val jitterAmp = if (isLast) 0f else (1f - kotlin.math.abs(2f * t - 1f)) * 10f
            val jx = if (jitterAmp > 0f) (Random.nextFloat() * 2f - 1f) * jitterAmp else 0f
            val jy = if (jitterAmp > 0f) (Random.nextFloat() * 2f - 1f) * jitterAmp else 0f
            val curX = (startX + (targetX - startX) * t + jx).roundToInt()
            val curY = (startY + (targetY - startY) * t + jy).roundToInt()
            evaluateJs(tabId, "window.__agentPointerMove && window.__agentPointerMove($curX, $curY, $elementId, $isLast);", 1500L)
            val stepDelay = when (speed) {
                InteractionSpeed.FAST -> Random.nextLong(14L, 32L)
                InteractionSpeed.NATURAL -> Random.nextLong(28L, 68L)
                InteractionSpeed.SLOW -> Random.nextLong(55L, 115L)
            }
            delay(stepDelay)
        }

        currentCoroutineContext().ensureActive()
        val downRaw = evaluateJs(tabId, "window.__agentClickDown ? window.__agentClickDown($elementId, $targetX, $targetY) : ''", 2500L)
        val downOk = runCatching {
            !downRaw.isNullOrBlank() && json.parseToJsonElement(downRaw).jsonObject["ok"]?.jsonPrimitive?.booleanOrNull == true
        }.getOrDefault(false)
        if (!downOk) {
            return JsActionResult(ok = false, message = "Could not press element #$elementId")
        }

        val pressHold = when (speed) {
            InteractionSpeed.FAST -> Random.nextLong(25L, 55L)
            InteractionSpeed.NATURAL -> Random.nextLong(50L, 115L)
            InteractionSpeed.SLOW -> Random.nextLong(90L, 175L)
        }
        delay(pressHold)
        currentCoroutineContext().ensureActive()

        val upRaw = evaluateJs(tabId, "window.__agentClickUp ? window.__agentClickUp($elementId, $targetX, $targetY) : ''", 3000L)
        if (!upRaw.isNullOrBlank() && upRaw.startsWith("{")) {
            runCatching { return json.decodeFromString(JsActionResult.serializer(), upRaw) }
        }
        return JsActionResult(ok = false, message = "Click did not complete on #$elementId")
    }

    suspend fun executeTypeNatural(
        tabId: String,
        elementId: Int,
        text: String,
        pressEnter: Boolean,
        speed: InteractionSpeed,
        onProgress: (String) -> Unit
    ): JsActionResult {
        ensureRuntimeInjected(tabId)
        val prepRaw = evaluateJs(tabId, "window.__agentTypePrepare ? window.__agentTypePrepare($elementId) : ''", 3000L)
        val prepObj = runCatching {
            if (!prepRaw.isNullOrBlank() && prepRaw.startsWith("{")) json.parseToJsonElement(prepRaw).jsonObject else null
        }.getOrNull()
        if (prepObj == null || prepObj["ok"]?.jsonPrimitive?.booleanOrNull != true) {
            val err = prepObj?.get("message")?.jsonPrimitive?.contentOrNull ?: "Input #$elementId not found"
            return JsActionResult(ok = false, message = err)
        }

        val label = prepObj["label"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "field" }
        val scrollWait = when (speed) {
            InteractionSpeed.FAST -> Random.nextLong(120L, 200L)
            InteractionSpeed.NATURAL -> Random.nextLong(200L, 340L)
            InteractionSpeed.SLOW -> Random.nextLong(320L, 480L)
        }
        delay(scrollWait)

        val totalLen = text.length
        if (totalLen > 0) {
            // Cap total typing time for long texts (>600 chars) to ~12-15s max by scaling chunk size
            val baseMinDelay: Long
            val baseMaxDelay: Long
            val baseMinChunk: Int
            val baseMaxChunk: Int
            when (speed) {
                InteractionSpeed.FAST -> {
                    baseMinDelay = 16L; baseMaxDelay = 40L
                    baseMinChunk = 2; baseMaxChunk = 4
                }
                InteractionSpeed.NATURAL -> {
                    baseMinDelay = 28L; baseMaxDelay = 88L
                    baseMinChunk = 1; baseMaxChunk = 2
                }
                InteractionSpeed.SLOW -> {
                    baseMinDelay = 55L; baseMaxDelay = 135L
                    baseMinChunk = 1; baseMaxChunk = 1
                }
            }

            val dynamicChunkMin = if (totalLen > 600) {
                val targetChunks = when (speed) {
                    InteractionSpeed.FAST -> 120
                    InteractionSpeed.NATURAL -> 150
                    InteractionSpeed.SLOW -> 130
                }
                ceil(totalLen.toDouble() / targetChunks).toInt().coerceAtLeast(4)
            } else {
                baseMinChunk
            }
            val dynamicChunkMax = if (totalLen > 600) dynamicChunkMin + 3 else baseMaxChunk

            var pos = 0
            var lastReportedBucket = -1
            while (pos < totalLen) {
                currentCoroutineContext().ensureActive()
                val stepSize = if (dynamicChunkMax > dynamicChunkMin) {
                    Random.nextInt(dynamicChunkMin, dynamicChunkMax + 1)
                } else {
                    dynamicChunkMin
                }
                val end = (pos + stepSize).coerceAtMost(totalLen)
                val chunk = text.substring(pos, end)
                val escapedChunk = json.encodeToString(String.serializer(), chunk)

                val chunkRaw = evaluateJs(tabId, "window.__agentTypeChunk ? window.__agentTypeChunk($elementId, $escapedChunk) : ''", 2500L)
                val chunkOk = runCatching {
                    !chunkRaw.isNullOrBlank() && json.parseToJsonElement(chunkRaw).jsonObject["ok"]?.jsonPrimitive?.booleanOrNull == true
                }.getOrDefault(false)
                if (!chunkOk) {
                    return JsActionResult(ok = false, message = "Input #$elementId became unavailable while typing")
                }

                pos = end
                if (totalLen >= 40) {
                    val pct = (pos * 100) / totalLen
                    val bucket = pct / 15
                    if (bucket != lastReportedBucket) {
                        lastReportedBucket = bucket
                        onProgress("Typing into \"${label.take(20)}\"… $pct%")
                    }
                }

                if (pos < totalLen) {
                    var pauseMs = Random.nextLong(baseMinDelay, baseMaxDelay + 1)
                    val lastChar = chunk.last()
                    // Occasional realistic pause at spaces / punctuation (kept short for long-text cap)
                    if (totalLen <= 600) {
                        if (lastChar == '.' || lastChar == '?' || lastChar == '!' || lastChar == '\n') {
                            pauseMs += Random.nextLong(90L, 210L)
                        } else if ((lastChar == ' ' || lastChar == ',') && Random.nextFloat() < 0.35f) {
                            pauseMs += Random.nextLong(45L, 125L)
                        }
                    } else if (pauseMs > 85L) {
                        pauseMs = Random.nextLong(35L, 80L)
                    }
                    delay(pauseMs)
                }
            }
        }

        currentCoroutineContext().ensureActive()
        if (pressEnter) {
            delay(Random.nextLong(140L, 320L))
        }
        val finishRaw = evaluateJs(tabId, "window.__agentTypeFinish ? window.__agentTypeFinish($elementId, $pressEnter) : ''", 3000L)
        if (!finishRaw.isNullOrBlank() && finishRaw.startsWith("{")) {
            runCatching { return json.decodeFromString(JsActionResult.serializer(), finishRaw) }
        }
        return JsActionResult(ok = true, message = "Typed into \"${label.take(35)}\"")
    }

    suspend fun executeScrollNatural(
        tabId: String,
        direction: String,
        amount: String,
        speed: InteractionSpeed
    ): JsActionResult {
        ensureRuntimeInjected(tabId)
        val dir = direction.lowercase()
        val amt = amount.lowercase()

        if (amt == "top" || amt == "bottom") {
            val payload = buildJsonObject {
                put("type", "scroll")
                put("direction", dir)
                put("amount", amt)
            }.toString()
            return executeJsAction(tabId, payload)
        }

        val infoRaw = evaluateJs(tabId, "window.__agentScrollInfo ? window.__agentScrollInfo() : ''", 2000L)
        val infoObj = runCatching {
            if (!infoRaw.isNullOrBlank() && infoRaw.startsWith("{")) json.parseToJsonElement(infoRaw).jsonObject else null
        }.getOrNull()
        val vh = infoObj?.get("vh")?.jsonPrimitive?.intOrNull ?: 700
        val vw = infoObj?.get("vw")?.jsonPrimitive?.intOrNull ?: 360

        val totalPx = amt.toIntOrNull()?.takeIf { it > 0 } ?: when (amt) {
            "small" -> (vh * 0.35f).roundToInt()
            "large", "page" -> (vh * 0.90f).roundToInt()
            else -> (vh * 0.70f).roundToInt()
        }

        val steps = when (speed) {
            InteractionSpeed.FAST -> 2
            InteractionSpeed.NATURAL -> Random.nextInt(3, 5)
            InteractionSpeed.SLOW -> Random.nextInt(4, 7)
        }
        val sign = if (dir == "up" || dir == "left") -1 else 1
        val isHorizontal = dir == "left" || dir == "right"
        val baseTotal = if (isHorizontal) (vw * 0.70f).roundToInt() else totalPx

        var moved = 0
        for (i in 1..steps) {
            currentCoroutineContext().ensureActive()
            val remaining = baseTotal - moved
            val stepPx = if (i == steps) remaining else {
                val avg = remaining / (steps - i + 1)
                (avg * (0.8f + Random.nextFloat() * 0.4f)).roundToInt().coerceIn(20, remaining.coerceAtLeast(20))
            }
            moved += stepPx
            val dx = if (isHorizontal) sign * stepPx else 0
            val dy = if (isHorizontal) 0 else sign * stepPx
            evaluateJs(tabId, "window.__agentScrollStep && window.__agentScrollStep($dx, $dy);", 1500L)
            val stepPause = when (speed) {
                InteractionSpeed.FAST -> Random.nextLong(65L, 120L)
                InteractionSpeed.NATURAL -> Random.nextLong(105L, 195L)
                InteractionSpeed.SLOW -> Random.nextLong(160L, 280L)
            }
            delay(stepPause)
        }

        return JsActionResult(ok = true, message = "Scrolled $dir ($amt)")
    }

    suspend fun prefetchTopLinks(tabId: String) {
        evaluateJs(
            tabId,
            """
            (function(){
                const links = Array.from(document.querySelectorAll('a[href^="https://"]')).slice(0, 3);
                links.forEach(a => {
                    if (document.querySelector('link[rel="dns-prefetch"][href="' + a.origin + '"]')) return;
                    const l = document.createElement('link');
                    l.rel = 'dns-prefetch';
                    l.href = a.origin;
                    document.head && document.head.appendChild(l);
                });
            })();
            """.trimIndent(),
            1000L
        )
    }

    private fun unquoteJsResult(raw: String?): String {
        if (raw == null || raw == "null") return ""
        return if (raw.startsWith("\"") && raw.endsWith("\"")) {
            runCatching { json.decodeFromString(String.serializer(), raw) }
                .getOrElse { raw.removeSurrounding("\"") }
        } else {
            raw
        }
    }

    companion object {
        const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}
