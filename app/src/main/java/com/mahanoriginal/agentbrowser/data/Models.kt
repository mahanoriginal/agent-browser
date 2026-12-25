package com.mahanoriginal.agentbrowser.data

import java.net.URLEncoder

enum class SearchEngine(val displayName: String, val homeUrl: String) {
    GOOGLE("Google", "https://www.google.com"),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com"),
    BING("Bing", "https://www.bing.com");

    fun buildSearchUrl(query: String): String {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        return when (this) {
            GOOGLE -> "https://www.google.com/search?q=$encoded"
            DUCKDUCKGO -> "https://duckduckgo.com/?q=$encoded"
            BING -> "https://www.bing.com/search?q=$encoded"
        }
    }

    fun buildSuggestionsUrl(query: String): String {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        return when (this) {
            GOOGLE -> "https://suggestqueries.google.com/complete/search?client=firefox&q=$encoded"
            DUCKDUCKGO -> "https://ac.duckduckgo.com/ac/?q=$encoded&type=list"
            BING -> "https://api.bing.com/osjson.aspx?query=$encoded"
        }
    }
}

enum class ScreenshotMode(val label: String) {
    AUTO("Auto"),
    ALWAYS("Always"),
    NEVER("Never")
}

enum class ThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System")
}

enum class AppLanguage(val label: String) {
    SYSTEM("System"),
    ENGLISH("English"),
    PERSIAN("فارسی")
}

data class AppSettings(
    val fastModel: String = DEFAULT_FAST_MODEL,
    val smartModel: String = DEFAULT_SMART_MODEL,
    val screenshotMode: ScreenshotMode = ScreenshotMode.AUTO,
    val stepBudget: Int = 60,
    val confirmBeforeSubmit: Boolean = false,
    val searchEngine: SearchEngine = SearchEngine.GOOGLE,
    val adBlockEnabled: Boolean = true,
    val adBlockWhitelistedHosts: Set<String> = emptySet(),
    val darkWebPagesDefault: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val onboardingCompleted: Boolean = false
) {
    companion object {
        const val DEFAULT_FAST_MODEL = "gemini-2.5-flash-lite"
        const val DEFAULT_SMART_MODEL = "gemini-2.5-flash"
    }
}

data class QuotaStats(
    val datePacific: String = "",
    val requestsByModel: Map<String, Int> = emptyMap(),
    val totalTokensToday: Long = 0L,
    val totalAdsBlocked: Long = 0L
) {
    val totalRequestsToday: Int
        get() = requestsByModel.values.sum()
}

data class PageHints(
    val hasForm: Boolean = false,
    val hasPrices: Boolean = false,
    val isPersian: Boolean = false
)

data class BrowserTab(
    val id: String,
    val url: String = "https://www.google.com",
    val title: String = "New Tab",
    val isIncognito: Boolean = false,
    val isDesktopMode: Boolean = false,
    val textZoom: Int = 100,
    val darkWebMode: Boolean = true,
    val progress: Int = 100,
    val isLoading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val blockedCount: Int = 0,
    val pageHints: PageHints = PageHints()
)

data class ClosedTabEntry(
    val url: String,
    val title: String,
    val isDesktopMode: Boolean,
    val textZoom: Int
)

data class HistoryItem(
    val id: Long,
    val url: String,
    val title: String,
    val visitedAt: Long
)

data class BookmarkItem(
    val id: Long,
    val url: String,
    val title: String,
    val folder: String,
    val createdAt: Long
)

data class DownloadItem(
    val id: Long,
    val url: String,
    val filename: String,
    val mimeType: String,
    val localPath: String,
    val systemDownloadId: Long,
    val status: String,
    val createdAt: Long
)

data class RecentTask(
    val id: Long,
    val prompt: String,
    val url: String,
    val createdAt: Long
)

enum class SuggestionType { HISTORY, BOOKMARK, SEARCH, URL }

data class OmniboxSuggestion(
    val title: String,
    val subtitle: String,
    val targetUrlOrQuery: String,
    val type: SuggestionType
)

data class SitePermissionPrompt(
    val origin: String,
    val resources: List<String>,
    val isGeolocation: Boolean,
    val onGrant: () -> Unit,
    val onDeny: () -> Unit
)
