package com.mahanoriginal.agentbrowser.ui.components

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mahanoriginal.agentbrowser.data.AiChatDetector
import com.mahanoriginal.agentbrowser.data.BrowserTab
import com.mahanoriginal.agentbrowser.ui.theme.CometCyan
import com.mahanoriginal.agentbrowser.ui.theme.CometIndigo

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserMenuSheet(
    tab: BrowserTab?,
    isBookmarked: Boolean,
    adBlockActiveForSite: Boolean,
    isPersianUi: Boolean,
    onDismiss: () -> Unit,
    onToggleOracleTab: () -> Unit,
    onOpenBookmarkDialog: () -> Unit,
    onRemoveBookmark: () -> Unit,
    onToggleDesktop: () -> Unit,
    onToggleDarkWeb: () -> Unit,
    onTextZoomChange: (Int) -> Unit,
    onFindInPage: () -> Unit,
    onToggleSiteAdBlock: () -> Unit,
    onSharePage: () -> Unit,
    onCopyLink: () -> Unit,
    onOpenExternal: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val host = remember(tab?.url) { runCatching { Uri.parse(tab?.url.orEmpty()).host?.removePrefix("www.") }.getOrNull().orEmpty() }
    val looksLikeAiChat = remember(tab?.url) { AiChatDetector.isLikelyAiChatUrl(tab?.url.orEmpty()) }
    val isOracle = tab?.isOracle == true

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Prominent Oracle Tab card (highlighted when on an AI chat or already Oracle)
            if (tab != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isOracle || looksLikeAiChat) CometIndigo.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        1.dp,
                        if (isOracle || looksLikeAiChat) CometIndigo.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleOracleTab() }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Psychology,
                            contentDescription = null,
                            tint = if (isOracle || looksLikeAiChat) CometIndigo else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    isOracle -> if (isPersianUi) "این تب اوراکل (مغز) است" else "Oracle Tab (Brain) active"
                                    looksLikeAiChat -> if (isPersianUi) "استفاده از این چت هوش مصنوعی به عنوان اوراکل" else "Use this AI chat as Oracle Tab"
                                    else -> if (isPersianUi) "انتخاب این تب به عنوان اوراکل" else "Mark this tab as Oracle Tab"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isOracle || looksLikeAiChat) CometIndigo else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (isPersianUi) "دستیار می‌تواند سوالات پیچیده را از این تب بپرسد"
                                else "Agent relays tough questions here and carries answers back",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = isOracle, onCheckedChange = { onToggleOracleTab() })
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MenuQuickTile(if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, if (isPersianUi) "نشانک" else "Bookmark", isBookmarked, { if (isBookmarked) onRemoveBookmark() else onOpenBookmarkDialog() }, Modifier.weight(1f))
                MenuQuickTile(Icons.Rounded.FindInPage, if (isPersianUi) "جستجو" else "Find", false, onFindInPage, Modifier.weight(1f))
                MenuQuickTile(Icons.Rounded.Share, if (isPersianUi) "اشتراک" else "Share", false, { onDismiss(); onSharePage() }, Modifier.weight(1f))
                MenuQuickTile(Icons.Rounded.ContentCopy, if (isPersianUi) "کپی" else "Copy", false, { onDismiss(); onCopyLink() }, Modifier.weight(1f))
            }

            if (host.isNotBlank()) {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = if (adBlockActiveForSite) CometCyan else MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(if (isPersianUi) "مسدودکننده تبلیغات برای $host" else "Shield for $host", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (isPersianUi) "${tab?.blockedCount ?: 0} مورد در این صفحه مسدود شد" else "${tab?.blockedCount ?: 0} ads/trackers blocked on this page", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = adBlockActiveForSite, onCheckedChange = { onToggleSiteAdBlock() })
                    }
                }
            }

            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Column {
                    MenuToggleRow(Icons.Rounded.DesktopWindows, if (isPersianUi) "نمای دسکتاپ (این تب)" else "Desktop site (this tab)", tab?.isDesktopMode == true, onToggleDesktop)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    MenuToggleRow(Icons.Rounded.DarkMode, if (isPersianUi) "حالت تیره صفحه وب" else "Dark mode for web page", tab?.darkWebMode == true, onToggleDarkWeb)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.FormatSize, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        Text(if (isPersianUi) "بزرگنمایی متن" else "Text zoom", style = MaterialTheme.typography.bodyMedium)
                        Slider(value = (tab?.textZoom ?: 100).toFloat(), onValueChange = { onTextZoomChange(it.toInt()) }, valueRange = 75f..200f, steps = 4, modifier = Modifier.weight(1f))
                        Text("${tab?.textZoom ?: 100}%", style = MaterialTheme.typography.labelMedium, color = CometCyan)
                    }
                }
            }

            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Column {
                    MenuActionRow(Icons.Rounded.History, if (isPersianUi) "تاریخچه" else "History", onOpenHistory)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    MenuActionRow(Icons.Rounded.Bookmarks, if (isPersianUi) "نشانک‌ها" else "Bookmarks", onOpenBookmarks)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    MenuActionRow(Icons.Rounded.Download, if (isPersianUi) "دانلودها" else "Downloads", onOpenDownloads)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    MenuActionRow(Icons.AutoMirrored.Rounded.OpenInNew, if (isPersianUi) "باز کردن در برنامه دیگر" else "Open in external app") { onDismiss(); onOpenExternal() }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    MenuActionRow(Icons.Rounded.Settings, if (isPersianUi) "تنظیمات" else "Settings", onOpenSettings)
                }
            }
        }
    }
}

@Composable
private fun MenuQuickTile(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (active) CometCyan.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, if (active) CometCyan.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(vertical = 11.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(icon, contentDescription = label, tint = if (active) CometCyan else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = if (active) CometCyan else MaterialTheme.colorScheme.onSurface, maxLines = 1)
        }
    }
}

@Composable
private fun MenuToggleRow(icon: ImageVector, title: String, checked: Boolean, onToggle: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = { onToggle() })
    }
}

@Composable
private fun MenuActionRow(icon: ImageVector, title: String, onClick: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
        Text(title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
    }
}

@Composable
fun AddBookmarkDialog(
    initialTitle: String,
    existingFolders: List<String>,
    isPersianUi: Boolean,
    onSave: (title: String, folder: String) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf(initialTitle) }
    var folder by remember { mutableStateOf(existingFolders.firstOrNull() ?: "General") }
    val presetFolders = remember(existingFolders) { (listOf("General", "Work", "Reading", "Shopping") + existingFolders).distinct() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isPersianUi) "افزودن نشانک" else "Save Bookmark") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(if (isPersianUi) "عنوان" else "Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = folder, onValueChange = { folder = it }, label = { Text(if (isPersianUi) "پوشه" else "Folder") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presetFolders.take(4).forEach { f ->
                        Surface(onClick = { folder = f }, shape = RoundedCornerShape(10.dp), color = if (folder == f) CometCyan.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant) {
                            Text(f, style = MaterialTheme.typography.labelSmall, color = if (folder == f) CometCyan else MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(title.ifBlank { initialTitle }, folder.ifBlank { "General" }) }) { Text(if (isPersianUi) "ذخیره" else "Save", color = CometCyan) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (isPersianUi) "لغو" else "Cancel") } }
    )
}
