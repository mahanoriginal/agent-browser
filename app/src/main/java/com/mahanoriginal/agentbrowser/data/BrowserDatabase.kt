package com.mahanoriginal.agentbrowser.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class BrowserDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                url TEXT NOT NULL,
                title TEXT NOT NULL,
                visited_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_history_time ON history(visited_at DESC)")
        db.execSQL("CREATE INDEX idx_history_url ON history(url)")

        db.execSQL(
            """
            CREATE TABLE bookmarks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                url TEXT NOT NULL UNIQUE,
                title TEXT NOT NULL,
                folder TEXT NOT NULL DEFAULT 'General',
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_bookmarks_folder ON bookmarks(folder)")

        db.execSQL(
            """
            CREATE TABLE downloads (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                url TEXT NOT NULL,
                filename TEXT NOT NULL,
                mime_type TEXT NOT NULL,
                local_path TEXT NOT NULL,
                system_download_id INTEGER NOT NULL DEFAULT -1,
                status TEXT NOT NULL DEFAULT 'Downloading',
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE recent_tasks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                prompt TEXT NOT NULL,
                url TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE saved_tabs (
                id TEXT PRIMARY KEY,
                url TEXT NOT NULL,
                title TEXT NOT NULL,
                is_desktop_mode INTEGER NOT NULL DEFAULT 0,
                text_zoom INTEGER NOT NULL DEFAULT 100,
                dark_web_mode INTEGER NOT NULL DEFAULT 1,
                position INTEGER NOT NULL,
                is_active INTEGER NOT NULL DEFAULT 0,
                is_oracle INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            runCatching {
                db.execSQL("ALTER TABLE saved_tabs ADD COLUMN is_oracle INTEGER NOT NULL DEFAULT 0")
            }
        }
    }

    fun addHistory(url: String, title: String) {
        if (url.isBlank() || url.startsWith("about:") || url.startsWith("data:")) return
        val db = writableDatabase
        val now = System.currentTimeMillis()
        db.delete("history", "url = ? AND visited_at > ?", arrayOf(url, (now - 30_000L).toString()))
        val cv = ContentValues().apply {
            put("url", url)
            put("title", title.ifBlank { url })
            put("visited_at", now)
        }
        db.insert("history", null, cv)
        db.execSQL(
            "DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY visited_at DESC LIMIT 3000)"
        )
    }

    fun getHistory(query: String = "", limit: Int = 200): List<HistoryItem> {
        val db = readableDatabase
        val items = mutableListOf<HistoryItem>()
        val cursor = if (query.isBlank()) {
            db.rawQuery(
                "SELECT id, url, title, visited_at FROM history ORDER BY visited_at DESC LIMIT ?",
                arrayOf(limit.toString())
            )
        } else {
            val like = "%${query.trim()}%"
            db.rawQuery(
                "SELECT id, url, title, visited_at FROM history WHERE title LIKE ? OR url LIKE ? ORDER BY visited_at DESC LIMIT ?",
                arrayOf(like, like, limit.toString())
            )
        }
        cursor.use { c ->
            while (c.moveToNext()) {
                items.add(HistoryItem(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3)))
            }
        }
        return items
    }

    fun deleteHistoryItem(id: Long) {
        writableDatabase.delete("history", "id = ?", arrayOf(id.toString()))
    }

    fun clearHistory() {
        writableDatabase.delete("history", null, null)
    }

    fun upsertBookmark(url: String, title: String, folder: String) {
        val cv = ContentValues().apply {
            put("url", url)
            put("title", title.ifBlank { url })
            put("folder", folder.ifBlank { "General" })
            put("created_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("bookmarks", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getBookmarks(): List<BookmarkItem> {
        val items = mutableListOf<BookmarkItem>()
        readableDatabase.rawQuery(
            "SELECT id, url, title, folder, created_at FROM bookmarks ORDER BY created_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                items.add(BookmarkItem(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getLong(4)))
            }
        }
        return items
    }

    fun deleteBookmark(id: Long) {
        writableDatabase.delete("bookmarks", "id = ?", arrayOf(id.toString()))
    }

    fun deleteBookmarkByUrl(url: String) {
        writableDatabase.delete("bookmarks", "url = ?", arrayOf(url))
    }

    fun insertDownload(
        url: String,
        filename: String,
        mimeType: String,
        localPath: String,
        systemDownloadId: Long,
        status: String
    ): Long {
        val cv = ContentValues().apply {
            put("url", url)
            put("filename", filename)
            put("mime_type", mimeType)
            put("local_path", localPath)
            put("system_download_id", systemDownloadId)
            put("status", status)
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert("downloads", null, cv)
    }

    fun updateDownloadStatusBySystemId(systemId: Long, status: String, localPath: String? = null) {
        val cv = ContentValues().apply {
            put("status", status)
            if (!localPath.isNullOrBlank()) put("local_path", localPath)
        }
        writableDatabase.update("downloads", cv, "system_download_id = ?", arrayOf(systemId.toString()))
    }

    fun getDownloads(): List<DownloadItem> {
        val items = mutableListOf<DownloadItem>()
        readableDatabase.rawQuery(
            "SELECT id, url, filename, mime_type, local_path, system_download_id, status, created_at FROM downloads ORDER BY created_at DESC LIMIT 200",
            null
        ).use { c ->
            while (c.moveToNext()) {
                items.add(
                    DownloadItem(
                        c.getLong(0), c.getString(1), c.getString(2), c.getString(3),
                        c.getString(4), c.getLong(5), c.getString(6), c.getLong(7)
                    )
                )
            }
        }
        return items
    }

    fun deleteDownload(id: Long) {
        writableDatabase.delete("downloads", "id = ?", arrayOf(id.toString()))
    }

    fun addRecentTask(prompt: String, url: String) {
        val clean = prompt.trim()
        if (clean.isBlank()) return
        val db = writableDatabase
        db.delete("recent_tasks", "prompt = ?", arrayOf(clean))
        val cv = ContentValues().apply {
            put("prompt", clean)
            put("url", url)
            put("created_at", System.currentTimeMillis())
        }
        db.insert("recent_tasks", null, cv)
        db.execSQL("DELETE FROM recent_tasks WHERE id NOT IN (SELECT id FROM recent_tasks ORDER BY created_at DESC LIMIT 25)")
    }

    fun getRecentTasks(): List<RecentTask> {
        val items = mutableListOf<RecentTask>()
        readableDatabase.rawQuery(
            "SELECT id, prompt, url, created_at FROM recent_tasks ORDER BY created_at DESC LIMIT 20",
            null
        ).use { c ->
            while (c.moveToNext()) {
                items.add(RecentTask(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3)))
            }
        }
        return items
    }

    fun deleteRecentTask(id: Long) {
        writableDatabase.delete("recent_tasks", "id = ?", arrayOf(id.toString()))
    }

    fun saveTabs(tabs: List<BrowserTab>, activeTabId: String) {
        val persistable = tabs.filter { !it.isIncognito }
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("saved_tabs", null, null)
            persistable.forEachIndexed { idx, tab ->
                val cv = ContentValues().apply {
                    put("id", tab.id)
                    put("url", tab.url)
                    put("title", tab.title)
                    put("is_desktop_mode", if (tab.isDesktopMode) 1 else 0)
                    put("text_zoom", tab.textZoom)
                    put("dark_web_mode", if (tab.darkWebMode) 1 else 0)
                    put("position", idx)
                    put("is_active", if (tab.id == activeTabId) 1 else 0)
                    put("is_oracle", if (tab.isOracle) 1 else 0)
                }
                db.insert("saved_tabs", null, cv)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun loadSavedTabs(): Pair<List<BrowserTab>, String?> {
        val tabs = mutableListOf<BrowserTab>()
        var activeId: String? = null
        readableDatabase.rawQuery(
            "SELECT id, url, title, is_desktop_mode, text_zoom, dark_web_mode, is_active, is_oracle FROM saved_tabs ORDER BY position ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                tabs.add(
                    BrowserTab(
                        id = id,
                        url = c.getString(1),
                        title = c.getString(2),
                        isIncognito = false,
                        isOracle = c.getInt(7) == 1,
                        isDesktopMode = c.getInt(3) == 1,
                        textZoom = c.getInt(4).coerceIn(50, 200),
                        darkWebMode = c.getInt(5) == 1
                    )
                )
                if (c.getInt(6) == 1) activeId = id
            }
        }
        return tabs to activeId
    }

    companion object {
        private const val DB_NAME = "agent_browser.db"
        private const val DB_VERSION = 2
    }
}
