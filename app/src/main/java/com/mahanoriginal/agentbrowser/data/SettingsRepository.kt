package com.mahanoriginal.agentbrowser.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

class SettingsRepository(
    context: Context,
    val secureKeyStore: SecureKeyStore
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val quotaPrefs = context.getSharedPreferences(QUOTA_PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _quota = MutableStateFlow(loadQuota())
    val quota: StateFlow<QuotaStats> = _quota.asStateFlow()

    private val _apiKeyPresent = MutableStateFlow(secureKeyStore.hasApiKey())
    val apiKeyPresent: StateFlow<Boolean> = _apiKeyPresent.asStateFlow()

    fun getApiKey(): String = secureKeyStore.getApiKey()

    fun saveApiKey(key: String) {
        secureKeyStore.saveApiKey(key)
        _apiKeyPresent.value = secureKeyStore.hasApiKey()
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        persistSettings(updated)
    }

    fun setOracleTabMeta(tabId: String?, url: String?) {
        updateSettings { it.copy(oracleTabId = tabId, oracleTabUrl = url) }
    }

    fun toggleHostAdBlockWhitelist(host: String) {
        val normalized = host.lowercase().removePrefix("www.")
        if (normalized.isBlank()) return
        updateSettings { s ->
            val next = s.adBlockWhitelistedHosts.toMutableSet()
            if (next.contains(normalized)) next.remove(normalized) else next.add(normalized)
            s.copy(adBlockWhitelistedHosts = next)
        }
    }

    fun isAdBlockEnabledForHost(host: String): Boolean {
        val s = _settings.value
        if (!s.adBlockEnabled) return false
        val normalized = host.lowercase().removePrefix("www.")
        return !s.adBlockWhitelistedHosts.contains(normalized)
    }

    fun recordApiUsage(model: String, tokens: Long) {
        val today = currentPacificDate()
        _quota.update { current ->
            val base = if (current.datePacific == today) current else QuotaStats(
                datePacific = today,
                totalAdsBlocked = current.totalAdsBlocked
            )
            val updatedMap = base.requestsByModel.toMutableMap()
            updatedMap[model] = (updatedMap[model] ?: 0) + 1
            val next = base.copy(
                requestsByModel = updatedMap,
                totalTokensToday = base.totalTokensToday + tokens.coerceAtLeast(0L)
            )
            persistQuota(next)
            next
        }
    }

    fun incrementAdsBlocked() {
        _quota.update { current ->
            val next = current.copy(totalAdsBlocked = current.totalAdsBlocked + 1L)
            quotaPrefs.edit().putLong("total_ads_blocked", next.totalAdsBlocked).apply()
            next
        }
    }

    fun hoursMinutesUntilPacificMidnight(): String {
        val zone = ZoneId.of("America/Los_Angeles")
        val now = ZonedDateTime.now(zone)
        val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay(zone)
        val dur = Duration.between(now, nextMidnight)
        val hours = dur.toHours()
        val mins = dur.toMinutes() % 60
        return "${hours}h ${mins}m"
    }

    private fun currentPacificDate(): String {
        return ZonedDateTime.now(ZoneId.of("America/Los_Angeles"))
            .toLocalDate()
            .format(DateTimeFormatter.ISO_LOCAL_DATE)
    }

    private fun loadSettings(): AppSettings {
        val savedFast = prefs.getString("fast_model", null)?.trim()
        val savedSmart = prefs.getString("smart_model", null)?.trim()

        var migrated = false
        val resolvedFast = when {
            savedFast.isNullOrBlank() -> AppSettings.DEFAULT_FAST_MODEL
            savedFast.equals(AppSettings.LEGACY_FAST_MODEL, ignoreCase = true) -> {
                migrated = true
                AppSettings.DEFAULT_FAST_MODEL
            }
            else -> savedFast
        }
        val resolvedSmart = when {
            savedSmart.isNullOrBlank() -> AppSettings.DEFAULT_SMART_MODEL
            savedSmart.equals(AppSettings.LEGACY_SMART_MODEL, ignoreCase = true) -> {
                migrated = true
                AppSettings.DEFAULT_SMART_MODEL
            }
            else -> savedSmart
        }

        if (migrated) {
            prefs.edit()
                .putString("fast_model", resolvedFast)
                .putString("smart_model", resolvedSmart)
                .apply()
        }

        return AppSettings(
            fastModel = resolvedFast,
            smartModel = resolvedSmart,
            screenshotMode = prefs.getString("screenshot_mode", ScreenshotMode.AUTO.name)
                ?.let { runCatching { ScreenshotMode.valueOf(it) }.getOrNull() } ?: ScreenshotMode.AUTO,
            oracleRelayMode = prefs.getString("oracle_relay_mode", OracleRelayMode.AUTO.name)
                ?.let { runCatching { OracleRelayMode.valueOf(it) }.getOrNull() } ?: OracleRelayMode.AUTO,
            backgroundOracleRelay = prefs.getBoolean("background_oracle_relay", true),
            oracleTimeoutSec = prefs.getInt("oracle_timeout_sec", 180).coerceIn(30, 300),
            oracleTabId = prefs.getString("oracle_tab_id", null)?.takeIf { it.isNotBlank() },
            oracleTabUrl = prefs.getString("oracle_tab_url", null)?.takeIf { it.isNotBlank() },
            naturalInteraction = prefs.getBoolean("natural_interaction", true),
            interactionSpeed = prefs.getString("interaction_speed", InteractionSpeed.NATURAL.name)
                ?.let { runCatching { InteractionSpeed.valueOf(it) }.getOrNull() } ?: InteractionSpeed.NATURAL,
            stepBudget = prefs.getInt("step_budget", 60).coerceIn(5, 250),
            confirmBeforeSubmit = prefs.getBoolean("confirm_before_submit", false),
            searchEngine = prefs.getString("search_engine", SearchEngine.GOOGLE.name)
                ?.let { runCatching { SearchEngine.valueOf(it) }.getOrNull() } ?: SearchEngine.GOOGLE,
            adBlockEnabled = prefs.getBoolean("ad_block_enabled", true),
            adBlockWhitelistedHosts = prefs.getStringSet("ad_block_whitelist", emptySet()).orEmpty().toSet(),
            darkWebPagesDefault = prefs.getBoolean("dark_web_pages_default", true),
            themeMode = prefs.getString("theme_mode", ThemeMode.DARK.name)
                ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.DARK,
            language = prefs.getString("language", AppLanguage.SYSTEM.name)
                ?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() } ?: AppLanguage.SYSTEM,
            onboardingCompleted = prefs.getBoolean("onboarding_completed", false)
        )
    }

    private fun persistSettings(s: AppSettings) {
        prefs.edit()
            .putString("fast_model", s.fastModel.trim().ifBlank { AppSettings.DEFAULT_FAST_MODEL })
            .putString("smart_model", s.smartModel.trim().ifBlank { AppSettings.DEFAULT_SMART_MODEL })
            .putString("screenshot_mode", s.screenshotMode.name)
            .putString("oracle_relay_mode", s.oracleRelayMode.name)
            .putBoolean("background_oracle_relay", s.backgroundOracleRelay)
            .putInt("oracle_timeout_sec", s.oracleTimeoutSec.coerceIn(30, 300))
            .putString("oracle_tab_id", s.oracleTabId)
            .putString("oracle_tab_url", s.oracleTabUrl)
            .putBoolean("natural_interaction", s.naturalInteraction)
            .putString("interaction_speed", s.interactionSpeed.name)
            .putInt("step_budget", s.stepBudget)
            .putBoolean("confirm_before_submit", s.confirmBeforeSubmit)
            .putString("search_engine", s.searchEngine.name)
            .putBoolean("ad_block_enabled", s.adBlockEnabled)
            .putStringSet("ad_block_whitelist", s.adBlockWhitelistedHosts)
            .putBoolean("dark_web_pages_default", s.darkWebPagesDefault)
            .putString("theme_mode", s.themeMode.name)
            .putString("language", s.language.name)
            .putBoolean("onboarding_completed", s.onboardingCompleted)
            .apply()
    }

    private fun loadQuota(): QuotaStats {
        val today = currentPacificDate()
        val savedDate = quotaPrefs.getString("date_pacific", "") ?: ""
        val adsBlocked = quotaPrefs.getLong("total_ads_blocked", 0L)
        if (savedDate != today) {
            return QuotaStats(datePacific = today, totalAdsBlocked = adsBlocked)
        }
        val models = quotaPrefs.getStringSet("tracked_models", emptySet()).orEmpty()
        val map = models.associateWith { m -> quotaPrefs.getInt("count_$m", 0) }.filterValues { it > 0 }
        val tokens = quotaPrefs.getLong("tokens_today", 0L)
        return QuotaStats(
            datePacific = today,
            requestsByModel = map,
            totalTokensToday = tokens,
            totalAdsBlocked = adsBlocked
        )
    }

    private fun persistQuota(q: QuotaStats) {
        val editor = quotaPrefs.edit()
            .putString("date_pacific", q.datePacific)
            .putStringSet("tracked_models", q.requestsByModel.keys)
            .putLong("tokens_today", q.totalTokensToday)
            .putLong("total_ads_blocked", q.totalAdsBlocked)
        q.requestsByModel.forEach { (model, count) ->
            editor.putInt("count_$model", count)
        }
        editor.apply()
    }

    companion object {
        private const val PREFS_NAME = "agent_browser_settings"
        private const val QUOTA_PREFS_NAME = "agent_browser_quota"
    }
}
