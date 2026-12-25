package com.mahanoriginal.agentbrowser.ui.components

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mahanoriginal.agentbrowser.data.BrowserTab
import com.mahanoriginal.agentbrowser.data.OmniboxSuggestion
import com.mahanoriginal.agentbrowser.data.SuggestionType
import com.mahanoriginal.agentbrowser.ui.FindInPageState
import com.mahanoriginal.agentbrowser.ui.theme.CometCyan
import com.mahanoriginal.agentbrowser.ui.theme.CometIndigo
import com.mahanoriginal.agentbrowser.ui.theme.CometMint
import com.mahanoriginal.agentbrowser.ui.theme.IncognitoPurple

@Composable
fun TopAddressBar(
    tab: BrowserTab?,
    adBlockActiveForSite: Boolean,
    isPersianUi: Boolean,
    onAddressClick: () -> Unit,
    onShieldClick: () -> Unit,
    onReloadOrStopClick: () -> Unit
) {
    val hostLabel = remember(tab?.url) {
        val url = tab?.url.orEmpty()
        val parsed = runCatching { Uri.parse(url).host }.getOrNull()
        parsed?.removePrefix("www.")?.ifBlank { url } ?: url.ifBlank { "New Tab" }
    }
    val isHttps = tab?.url?.startsWith("https://") == true
    val isIncognito = tab?.isIncognito == true
    val isOracle = tab?.isOracle == true

    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
        Column(
            modifier = Modifier.windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(onClick = onAddressClick),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        1.dp,
                        when {
                            isOracle -> CometIndigo.copy(alpha = 0.85f)
                            isIncognito -> IncognitoPurple.copy(alpha = 0.55f)
                            else -> MaterialTheme.colorScheme.outline
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                isOracle -> Icons.Rounded.Psychology
                                isIncognito -> Icons.Rounded.VisibilityOff
                                isHttps -> Icons.Rounded.Lock
                                else -> Icons.Rounded.Public
                            },
                            contentDescription = null,
                            tint = when {
                                isOracle -> CometIndigo
                                isIncognito -> IncognitoPurple
                                isHttps -> CometMint
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = hostLabel.ifBlank { if (isPersianUi) "جستجو یا ورود آدرس" else "Search or enter address" },
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isOracle) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(CometIndigo.copy(alpha = 0.22f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (isPersianUi) "اوراکل" else "ORACLE",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = CometIndigo
                                )
                            }
                        }
                        if (tab?.isDesktopMode == true) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(CometCyan.copy(alpha = 0.16f))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            ) {
                                Text("PC", style = MaterialTheme.typography.labelSmall, color = CometCyan)
                            }
                        }
                    }
                }

                Surface(
                    onClick = onShieldClick,
                    shape = RoundedCornerShape(18.dp),
                    color = if (adBlockActiveForSite) MaterialTheme.colorScheme.surfaceVariant
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    border = BorderStroke(
                        1.dp,
                        if (adBlockActiveForSite && (tab?.blockedCount ?: 0) > 0) CometCyan.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.outline
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = "Ad blocker",
                            tint = if (adBlockActiveForSite) CometCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        val count = tab?.blockedCount ?: 0
                        if (count > 0) {
                            Text(
                                text = if (count > 99) "99+" else "$count",
                                style = MaterialTheme.typography.labelSmall,
                                color = CometCyan
                            )
                        }
                    }
                }

                IconButton(onClick = onReloadOrStopClick, modifier = Modifier.size(38.dp)) {
                    Icon(
                        imageVector = if (tab?.isLoading == true) Icons.Rounded.Close else Icons.Rounded.Refresh,
                        contentDescription = "Reload",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            val progress = tab?.progress ?: 100
            if (tab?.isLoading == true && progress < 100) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction = (progress / 100f).coerceIn(0.06f, 1f))
                            .height(2.5.dp)
                            .background(Brush.horizontalGradient(listOf(CometCyan, CometIndigo)))
                    )
                }
            } else {
                HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
fun BottomBrowserBar(
    tab: BrowserTab?,
    tabCount: Int,
    hasOracleTab: Boolean,
    agentRunning: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onAiClick: () -> Unit,
    onTabsClick: () -> Unit,
    onMenuClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val pulse = rememberInfiniteTransition(label = "ai_orb")
    val orbScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = if (agentRunning) 1.07f else 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "orb_scale"
    )

    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 4.dp) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onBack() },
                    enabled = tab?.canGoBack == true
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = if (tab?.canGoBack == true) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                    )
                }

                IconButton(
                    onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onForward() },
                    enabled = tab?.canGoForward == true
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "Forward",
                        tint = if (tab?.canGoForward == true) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                    )
                }

                Box(
                    modifier = Modifier
                        .scale(orbScale)
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.linearGradient(
                                colors = if (agentRunning) listOf(CometMint, CometCyan, CometIndigo)
                                else listOf(CometCyan, CometIndigo)
                            )
                        )
                        .clickable { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onAiClick() }
                        .padding(horizontal = 20.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = "AI Agent", tint = Color(0xFF04111E), modifier = Modifier.size(18.dp))
                        Text(
                            text = if (agentRunning) "LIVE" else "AI",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = Color(0xFF04111E)
                        )
                    }
                }

                // Tabs button with Oracle brain indicator dot when an Oracle tab is set
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .clickable { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onTabsClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .border(
                                width = 1.8.dp,
                                color = when {
                                    tab?.isOracle == true -> CometIndigo
                                    tab?.isIncognito == true -> IncognitoPurple
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                                shape = RoundedCornerShape(7.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (tabCount > 99) "∞" else "$tabCount",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = when {
                                tab?.isOracle == true -> CometIndigo
                                tab?.isIncognito == true -> IncognitoPurple
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                        )
                    }
                    if (hasOracleTab) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 3.dp, end = 3.dp)
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(CometIndigo)
                        )
                    }
                }

                IconButton(onClick = onMenuClick) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Menu", tint = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

@Composable
fun OmniboxOverlay(
    query: String,
    suggestions: List<OmniboxSuggestion>,
    isPersianUi: Boolean,
    onQueryChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Surface(modifier = Modifier.fillMaxSize().imePadding(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
            )
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }

                Surface(
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.2.dp, CometCyan.copy(alpha = 0.65f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BasicTextField(
                            value = query,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(CometCyan),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { onSubmit(query) }),
                            modifier = Modifier.weight(1f).focusRequester(focusRequester),
                            decorationBox = { inner ->
                                if (query.isEmpty()) {
                                    Text(
                                        text = if (isPersianUi) "جستجو یا آدرس وب را وارد کنید…" else "Search or enter address…",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                inner()
                            }
                        )
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            val clipText = clipboard.getText()?.text?.trim().orEmpty()
            if (clipText.isNotEmpty() && clipText != query) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSubmit(clipText) }
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Rounded.ContentPaste, contentDescription = null, tint = CometCyan, modifier = Modifier.size(18.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(if (isPersianUi) "جای‌گذاری و رفتن" else "Paste & Go", style = MaterialTheme.typography.labelMedium, color = CometCyan)
                        Text(clipText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(suggestions) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSubmit(item.targetUrlOrQuery) }
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        val icon = when (item.type) {
                            SuggestionType.BOOKMARK -> Icons.Rounded.Bookmark
                            SuggestionType.HISTORY -> Icons.Rounded.History
                            SuggestionType.URL -> Icons.Rounded.Public
                            SuggestionType.SEARCH -> Icons.Rounded.Search
                        }
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = if (item.type == SuggestionType.BOOKMARK) CometCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FindInPageBar(
    state: FindInPageState,
    isPersianUi: Boolean,
    onQueryChange: (String) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 6.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(modifier = Modifier.weight(1f).height(38.dp), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Row(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(
                        value = state.query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(CometCyan),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            if (state.query.isEmpty()) {
                                Text(if (isPersianUi) "جستجو در صفحه…" else "Find in page…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            inner()
                        }
                    )
                    if (state.query.isNotEmpty()) {
                        Text("${state.activeMatch}/${state.totalMatches}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            IconButton(onClick = onPrev, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous") }
            IconButton(onClick = onNext, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next") }
            IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.Close, contentDescription = "Close find") }
        }
    }
}

@Composable
fun ExternalAppBanner(
    uri: Uri?,
    isPersianUi: Boolean,
    onOpenExternally: (Uri) -> Unit,
    onDismiss: () -> Unit
) {
    AnimatedVisibility(visible = uri != null, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
        if (uri != null) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, CometCyan.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = CometCyan, modifier = Modifier.size(18.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(if (isPersianUi) "درخواست باز کردن برنامه دیگر مسدود شد" else "Blocked external app redirect", style = MaterialTheme.typography.labelLarge)
                        Text(uri.toString().take(60), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(onClick = { onOpenExternally(uri) }) { Text(if (isPersianUi) "باز کردن" else "Open", color = CometCyan) }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) { Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp)) }
                }
            }
        }
    }
}

@Composable
fun GestureFeedbackOverlay(pullProgress: Float, edgeSwipeDirection: Int, edgeSwipeProgress: Float) {
    Box(modifier = Modifier.fillMaxSize()) {
        if (pullProgress > 0.1f) {
            Surface(
                modifier = Modifier.align(Alignment.TopCenter).padding(top = (14 + pullProgress * 24).dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, CometCyan.copy(alpha = pullProgress.coerceIn(0.2f, 1f))),
                shadowElevation = 6.dp
            ) {
                Icon(
                    Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = if (pullProgress >= 0.9f) CometCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(10.dp).size(20.dp)
                )
            }
        }

        if (edgeSwipeDirection != 0 && edgeSwipeProgress > 0.1f) {
            val align = if (edgeSwipeDirection == -1) Alignment.CenterStart else Alignment.CenterEnd
            Surface(
                modifier = Modifier.align(align).padding(horizontal = 12.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.2.dp, CometCyan.copy(alpha = edgeSwipeProgress.coerceIn(0.2f, 1f))),
                shadowElevation = 8.dp
            ) {
                Icon(
                    imageVector = if (edgeSwipeDirection == -1) Icons.AutoMirrored.Rounded.ArrowBack else Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = if (edgeSwipeProgress >= 0.85f) CometCyan else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(12.dp).size(22.dp)
                )
            }
        }
    }
}
