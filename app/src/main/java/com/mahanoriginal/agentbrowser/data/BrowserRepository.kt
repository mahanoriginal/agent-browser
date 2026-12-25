package com.mahanoriginal.agentbrowser.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BrowserRepository(private val db: BrowserDatabase) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _history = MutableStateFlow<List<HistoryItem>>(emptyList())
    val history: StateFlow<List<HistoryItem>> = _history.asStateFlow()

    private val _bookmarks = MutableStateFlow<List<BookmarkItem>>(emptyList())
    val bookmarks: StateFlow<List<BookmarkItem>> = _bookmarks.asStateFlow()

    private val _downloads = MutableStateFlow<List<DownloadItem>>(emptyList())
    val downloads: StateFlow<List<DownloadItem>> = _downloads.asStateFlow()

    private val _recentTasks = MutableStateFlow<List<RecentTask>>(emptyList())
    val recentTasks: StateFlow<List<RecentTask>> = _recentTasks.asStateFlow()

    init {
        refreshAll()
    }

    fun refreshAll() {
        scope.launch {
            _history.value = db.getHistory()
            _bookmarks.value = db.getBookmarks()
            _downloads.value = db.getDownloads()
            _recentTasks.value = db.getRecentTasks()
        }
    }

    fun recordVisit(url: String, title: String) {
        scope.launch {
            db.addHistory(url, title)
            _history.value = db.getHistory()
        }
    }

    suspend fun searchHistory(query: String): List<HistoryItem> = withContext(Dispatchers.IO) {
        db.getHistory(query, limit = 150)
    }

    fun deleteHistoryItem(id: Long) {
        scope.launch {
            db.deleteHistoryItem(id)
            _history.value = db.getHistory()
        }
    }

    fun clearHistory() {
        scope.launch {
            db.clearHistory()
            _history.value = emptyList()
        }
    }

    fun saveBookmark(url: String, title: String, folder: String) {
        scope.launch {
            db.upsertBookmark(url, title, folder)
            _bookmarks.value = db.getBookmarks()
        }
    }

    fun removeBookmark(id: Long) {
        scope.launch {
            db.deleteBookmark(id)
            _bookmarks.value = db.getBookmarks()
        }
    }

    fun removeBookmarkByUrl(url: String) {
        scope.launch {
            db.deleteBookmarkByUrl(url)
            _bookmarks.value = db.getBookmarks()
        }
    }

    fun recordDownload(
        url: String,
        filename: String,
        mimeType: String,
        localPath: String,
        systemDownloadId: Long,
        status: String = "Downloading"
    ) {
        scope.launch {
            db.insertDownload(url, filename, mimeType, localPath, systemDownloadId, status)
            _downloads.value = db.getDownloads()
        }
    }

    fun updateDownloadStatus(systemDownloadId: Long, status: String, localPath: String? = null) {
        scope.launch {
            db.updateDownloadStatusBySystemId(systemDownloadId, status, localPath)
            _downloads.value = db.getDownloads()
        }
    }

    fun deleteDownload(id: Long) {
        scope.launch {
            db.deleteDownload(id)
            _downloads.value = db.getDownloads()
        }
    }

    fun recordRecentTask(prompt: String, url: String) {
        scope.launch {
            db.addRecentTask(prompt, url)
            _recentTasks.value = db.getRecentTasks()
        }
    }

    fun deleteRecentTask(id: Long) {
        scope.launch {
            db.deleteRecentTask(id)
            _recentTasks.value = db.getRecentTasks()
        }
    }

    fun persistTabs(tabs: List<BrowserTab>, activeTabId: String) {
        scope.launch {
            db.saveTabs(tabs, activeTabId)
        }
    }

    fun loadSavedTabsSync(): Pair<List<BrowserTab>, String?> = db.loadSavedTabs()
}
