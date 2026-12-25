package com.mahanoriginal.agentbrowser

import android.app.Application
import android.app.DownloadManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.webkit.CookieManager
import androidx.core.content.ContextCompat
import com.mahanoriginal.agentbrowser.agent.GeminiClient
import com.mahanoriginal.agentbrowser.browser.AdBlocker
import com.mahanoriginal.agentbrowser.browser.SearchSuggestionsProvider
import com.mahanoriginal.agentbrowser.browser.WebViewController
import com.mahanoriginal.agentbrowser.data.BrowserDatabase
import com.mahanoriginal.agentbrowser.data.BrowserRepository
import com.mahanoriginal.agentbrowser.data.SecureKeyStore
import com.mahanoriginal.agentbrowser.data.SettingsRepository

class AgentBrowserApp : Application() {

    lateinit var secureKeyStore: SecureKeyStore
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var browserDatabase: BrowserDatabase
        private set
    lateinit var browserRepository: BrowserRepository
        private set
    lateinit var adBlocker: AdBlocker
        private set
    lateinit var geminiClient: GeminiClient
        private set
    lateinit var suggestionsProvider: SearchSuggestionsProvider
        private set
    lateinit var webViewController: WebViewController
        private set

    private val downloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
            if (id == -1L) return
            val dm = getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return
            val query = DownloadManager.Query().setFilterById(id)
            runCatching {
                dm.query(query)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                        val status = if (statusIdx >= 0) cursor.getInt(statusIdx) else DownloadManager.STATUS_SUCCESSFUL
                        val label = when (status) {
                            DownloadManager.STATUS_SUCCESSFUL -> "Completed"
                            DownloadManager.STATUS_FAILED -> "Failed"
                            else -> "Finished"
                        }
                        browserRepository.updateDownloadStatus(id, label)
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        secureKeyStore = SecureKeyStore(this)
        settingsRepository = SettingsRepository(this, secureKeyStore)
        browserDatabase = BrowserDatabase(this)
        browserRepository = BrowserRepository(browserDatabase)
        adBlocker = AdBlocker(this, settingsRepository)
        geminiClient = GeminiClient()
        suggestionsProvider = SearchSuggestionsProvider(geminiClient.httpClient)
        webViewController = WebViewController(this, adBlocker, settingsRepository)

        runCatching { CookieManager.getInstance().setAcceptCookie(true) }

        createNotificationChannel()
        registerDownloadReceiver()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = getString(R.string.notification_channel_desc)
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    private fun registerDownloadReceiver() {
        val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        ContextCompat.registerReceiver(this, downloadReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
    }

    companion object {
        const val NOTIFICATION_CHANNEL_ID = "agent_browser_activity"
    }
}
