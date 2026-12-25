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
import com.mahanoriginal.agentbrowser.data.PageHints
import com.mahanoriginal.agentbrowser.data.SettingsRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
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
