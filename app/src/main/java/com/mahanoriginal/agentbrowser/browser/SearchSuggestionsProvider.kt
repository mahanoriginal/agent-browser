package com.mahanoriginal.agentbrowser.browser

import com.mahanoriginal.agentbrowser.data.BookmarkItem
import com.mahanoriginal.agentbrowser.data.HistoryItem
import com.mahanoriginal.agentbrowser.data.OmniboxSuggestion
import com.mahanoriginal.agentbrowser.data.SearchEngine
import com.mahanoriginal.agentbrowser.data.SuggestionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class SearchSuggestionsProvider(baseClient: OkHttpClient) {

    private val client = baseClient.newBuilder()
        .connectTimeout(1500, TimeUnit.MILLISECONDS)
        .readTimeout(1500, TimeUnit.MILLISECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    companion object {
        private val DOMAIN_REGEX = Regex("^([a-zA-Z0-9-]+\\.)+[a-zA-Z]{2,}(:\\d+)?(/.*)?$")
        private val IP_REGEX = Regex("^(\\d{1,3}\\.){3}\\d{1,3}(:\\d+)?(/.*)?$")

        fun isLikelyUrl(input: String): Boolean {
            val trimmed = input.trim()
            if (trimmed.isEmpty() || trimmed.contains(" ")) return false
            if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("about:", ignoreCase = true)
            ) return true
            if (trimmed.startsWith("localhost", ignoreCase = true)) return true
            return DOMAIN_REGEX.matches(trimmed) || IP_REGEX.matches(trimmed)
        }

        fun resolveInputToUrl(input: String, engine: SearchEngine): String {
            val trimmed = input.trim()
            if (trimmed.isEmpty()) return engine.homeUrl
            if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("about:", ignoreCase = true)
            ) return trimmed
            return if (isLikelyUrl(trimmed)) {
                val scheme = if (trimmed.startsWith("localhost", ignoreCase = true) || IP_REGEX.matches(trimmed)) {
                    "http://"
                } else {
                    "https://"
                }
                "$scheme$trimmed"
            } else {
                engine.buildSearchUrl(trimmed)
            }
        }
    }

    suspend fun getSuggestions(
        query: String,
        engine: SearchEngine,
        bookmarks: List<BookmarkItem>,
        history: List<HistoryItem>,
        allowRemote: Boolean = true
    ): List<OmniboxSuggestion> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext emptyList()

        val results = mutableListOf<OmniboxSuggestion>()
        val lower = q.lowercase()

        if (isLikelyUrl(q)) {
            val resolved = resolveInputToUrl(q, engine)
            results.add(OmniboxSuggestion(resolved, "Open URL", resolved, SuggestionType.URL))
        }

        bookmarks.filter {
            it.title.lowercase().contains(lower) || it.url.lowercase().contains(lower)
        }.take(3).forEach { b ->
            results.add(OmniboxSuggestion(b.title, b.url, b.url, SuggestionType.BOOKMARK))
        }

        val seenUrls = results.map { it.targetUrlOrQuery }.toMutableSet()
        history.filter {
            (it.title.lowercase().contains(lower) || it.url.lowercase().contains(lower)) &&
                !seenUrls.contains(it.url)
        }.take(3).forEach { h ->
            seenUrls.add(h.url)
            results.add(OmniboxSuggestion(h.title, h.url, h.url, SuggestionType.HISTORY))
        }

        if (allowRemote && q.length >= 2 && !q.startsWith("http")) {
            fetchRemoteSuggestions(q, engine).take(5).forEach { suggestion ->
                results.add(
                    OmniboxSuggestion(
                        title = suggestion,
                        subtitle = "Search with ${engine.displayName}",
                        targetUrlOrQuery = engine.buildSearchUrl(suggestion),
                        type = SuggestionType.SEARCH
                    )
                )
            }
        }

        results.take(9)
    }

    private fun fetchRemoteSuggestions(query: String, engine: SearchEngine): List<String> {
        return runCatching {
            val req = Request.Builder()
                .url(engine.buildSuggestionsUrl(query))
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                val root = json.parseToJsonElement(body).jsonArray
                if (root.size >= 2) {
                    root[1].jsonArray.mapNotNull { el ->
                        runCatching { el.jsonPrimitive.content }.getOrNull()
                    }
                } else {
                    emptyList()
                }
            }
        }.getOrDefault(emptyList())
    }
}
