package com.mahanoriginal.agentbrowser.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mahanoriginal.agentbrowser.data.BookmarkItem
import com.mahanoriginal.agentbrowser.data.DownloadItem
import com.mahanoriginal.agentbrowser.data.HistoryItem
import com.mahanoriginal.agentbrowser.ui.theme.CometCyan
import com.mahanoriginal.agentbrowser.ui.theme.CometMint
import com.mahanoriginal.agentbrowser.ui.theme.CometRose
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    history: List<HistoryItem>,
    isPersianUi: Boolean,
    onOpenUrl: (String) -> Unit,
    onDeleteItem: (Long) -> Unit,
    onClearAll: () -> Unit,
    onBack: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(history, query) {
        if (query.isBlank()) history
        else {
            val q = query.lowercase()
            history.filter { it.title.lowercase().contains(q) || it.url.lowercase().contains(q) }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .navigationBarsPadding()
        ) {
            LibraryTopBar(if (isPersianUi) "تاریخچه" else "History", onBack) {
                if (history.isNotEmpty()) TextButton(onClick = onClearAll) { Text(if (isPersianUi) "پاک کردن" else "Clear all", color = CometRose) }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(if (isPersianUi) "جستجو در تاریخچه…" else "Search history…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            )
            if (filtered.isEmpty()) {
                EmptyLibraryMessage(if (isPersianUi) "موردی در تاریخچه نیست" else "No history entries yet")
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filtered, key = { it.id }) { item ->
                        Surface(modifier = Modifier.fillMaxWidth().clickable { onOpenUrl(item.url) }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Rounded.History, contentDescription = null, tint = CometCyan, modifier = Modifier.size(18.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${formatTime(item.visitedAt)} • ${item.url}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { onDeleteItem(item.id) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Rounded.Delete, contentDescription = "Delete", modifier = Modifier.size(18.dp)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BookmarksScreen(
    bookmarks: List<BookmarkItem>,
    isPersianUi: Boolean,
    onOpenUrl: (String) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onAddCurrentPage: () -> Unit,
    onBack: () -> Unit
) {
    val folders = remember(bookmarks) { listOf("All") + bookmarks.map { it.folder }.distinct().sorted() }
    var selectedFolder by remember { mutableStateOf("All") }
    val filtered = remember(bookmarks, selectedFolder) {
        if (selectedFolder == "All") bookmarks else bookmarks.filter { it.folder == selectedFolder }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .navigationBarsPadding()
        ) {
            LibraryTopBar(if (isPersianUi) "نشانک‌ها" else "Bookmarks", onBack) {
                IconButton(onClick = onAddCurrentPage) { Icon(Icons.Rounded.Add, contentDescription = "Bookmark current page", tint = CometCyan) }
            }
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                folders.forEach { folder ->
                    val selected = folder == selectedFolder
                    Surface(
                        onClick = { selectedFolder = folder },
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) CometCyan.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, if (selected) CometCyan else MaterialTheme.colorScheme.outline)
                    ) {
                        Text(folder, style = MaterialTheme.typography.labelLarge, color = if (selected) CometCyan else MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp))
                    }
                }
            }
            if (filtered.isEmpty()) {
                EmptyLibraryMessage(if (isPersianUi) "نشانکی ذخیره نشده است" else "No bookmarks in this folder")
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filtered, key = { it.id }) { item ->
                        Surface(modifier = Modifier.fillMaxWidth().clickable { onOpenUrl(item.url) }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Rounded.Bookmark, contentDescription = null, tint = CometCyan, modifier = Modifier.size(18.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${item.folder} • ${item.url}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { onDeleteBookmark(item.id) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Rounded.Delete, contentDescription = "Delete", modifier = Modifier.size(18.dp)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DownloadsScreen(
    downloads: List<DownloadItem>,
    isPersianUi: Boolean,
    onOpenDownload: (DownloadItem) -> Unit,
    onShareDownload: (DownloadItem) -> Unit,
    onDeleteDownload: (Long) -> Unit,
    onBack: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .navigationBarsPadding()
        ) {
            LibraryTopBar(if (isPersianUi) "دانلودها" else "Downloads", onBack)
            if (downloads.isEmpty()) {
                EmptyLibraryMessage(if (isPersianUi) "هنوز فایلی دانلود نشده است" else "No downloads yet")
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(downloads, key = { it.id }) { item ->
                        Surface(modifier = Modifier.fillMaxWidth().clickable { onOpenDownload(item) }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Rounded.DownloadDone, contentDescription = null, tint = if (item.status == "Completed") CometMint else CometCyan, modifier = Modifier.size(20.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.filename, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${item.status} • ${formatTime(item.createdAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { onShareDownload(item) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Rounded.Share, contentDescription = "Share", modifier = Modifier.size(18.dp)) }
                                IconButton(onClick = { onDeleteDownload(item.id) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Rounded.Delete, contentDescription = "Delete", modifier = Modifier.size(18.dp)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryTopBar(title: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Column {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            trailing()
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun EmptyLibraryMessage(text: String) {
    Column(modifier = Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun formatTime(ts: Long): String =
    runCatching { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(ts)) }.getOrDefault("")
