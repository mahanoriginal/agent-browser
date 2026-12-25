package com.mahanoriginal.agentbrowser.browser

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import com.mahanoriginal.agentbrowser.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream

class AdBlocker(
    context: Context,
    private val settingsRepository: SettingsRepository
) {
    @Volatile
    private var blockedDomains: Set<String> = emptySet()

    init {
        CoroutineScope(Dispatchers.IO).launch {
            val loaded = HashSet<String>(512)
            runCatching {
                context.assets.open("adblock_domains.txt").bufferedReader().useLines { lines ->
                    lines.forEach { raw ->
                        val domain = raw.trim().lowercase()
                        if (domain.isNotEmpty() && !domain.startsWith("#")) {
                            loaded.add(domain)
                        }
                    }
                }
            }
            blockedDomains = loaded
        }
    }

    fun shouldBlock(requestUrl: String, pageHost: String?): Boolean {
        val currentHost = pageHost?.lowercase().orEmpty()
        if (!settingsRepository.isAdBlockEnabledForHost(currentHost)) return false

        val uri = runCatching { Uri.parse(requestUrl) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false

        if (currentHost.isNotEmpty() && (host == currentHost || host.endsWith(".$currentHost"))) {
            return false
        }

        if (isDomainBlocked(host)) return true

        val path = uri.path?.lowercase().orEmpty()
        if (path.contains("/pagead/") || path.contains("/adserver/") || path.contains("/popunder")) {
            return true
        }
        return false
    }

    fun isDomainBlocked(host: String): Boolean {
        val set = blockedDomains
        if (set.isEmpty()) return false
        var candidate = host.lowercase()
        while (candidate.isNotEmpty()) {
            if (set.contains(candidate)) return true
            val dot = candidate.indexOf('.')
            if (dot == -1) break
            candidate = candidate.substring(dot + 1)
        }
        return false
    }

    fun emptyResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "utf-8",
            204,
            "No Content",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream(ByteArray(0))
        )
    }
}
