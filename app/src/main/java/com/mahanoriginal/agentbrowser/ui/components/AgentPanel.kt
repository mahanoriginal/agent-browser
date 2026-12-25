package com.mahanoriginal.agentbrowser.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mahanoriginal.agentbrowser.agent.AgentRunStatus
import com.mahanoriginal.agentbrowser.agent.AgentStepRecord
import com.mahanoriginal.agentbrowser.agent.AgentUiState
import com.mahanoriginal.agentbrowser.data.AiChatDetector
import com.mahanoriginal.agentbrowser.data.BrowserTab
import com.mahanoriginal.agentbrowser.data.OracleRelayMode
import com.mahanoriginal.agentbrowser.data.PageHints
import com.mahanoriginal.agentbrowser.data.RecentTask
import com.mahanoriginal.agentbrowser.ui.theme.CometAmber
import com.mahanoriginal.agentbrowser.ui.theme.CometCyan
import com.mahanoriginal.agentbrowser.ui.theme.CometIndigo
import com.mahanoriginal.agentbrowser.ui.theme.CometMint
import com.mahanoriginal.agentbrowser.ui.theme.CometRose
import java.util.Locale

@Composable
fun FloatingAgentPill(
    agentState: AgentUiState,
    onExpand: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val active = agentState.isManualOracleRunning ||
        agentState.status == AgentRunStatus.RUNNING ||
        agentState.status == AgentRunStatus.WAITING_FOR_USER ||
        agentState.status == AgentRunStatus.CONFIRMING_SUBMIT ||
        agentState.status == AgentRunStatus.BUDGET_REACHED

    AnimatedVisibility(
        visible = active,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier
    ) {
        Surface(
            onClick = onExpand,
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            border = BorderStroke(
                1.2.dp,
                if (agentState.oracleRelayStatus.isNotBlank()) CometIndigo.copy(alpha = 0.85f)
                else CometCyan.copy(alpha = 0.7f)
            ),
            shadowElevation = 10.dp
        ) {
            Row(
                modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (agentState.status == AgentRunStatus.RUNNING || agentState.isManualOracleRunning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = if (agentState.oracleRelayStatus.isNotBlank()) CometIndigo else CometCyan
                    )
                } else {
                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = CometAmber, modifier = Modifier.size(18.dp))
                }

                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = when {
                            agentState.isManualOracleRunning -> agentState.oracleRelayStatus.ifBlank { "Asking Oracle…" }
                            agentState.status == AgentRunStatus.WAITING_FOR_USER -> "Agent needs your reply"
                            agentState.status == AgentRunStatus.CONFIRMING_SUBMIT -> "Confirm final submit"
                            agentState.status == AgentRunStatus.BUDGET_REACHED -> "Step budget reached"
                            else -> agentState.currentActionLabel.ifBlank { agentState.streamingText.ifBlank { "Working…" } }
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (agentState.isManualOracleRunning) {
                            "Oracle Tab Relay"
                        } else {
                            "Step ${agentState.stepCount}/${agentState.stepBudget} • ${formatElapsed(agentState.elapsedMs)}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(onClick = onStop, shape = CircleShape, color = CometRose.copy(alpha = 0.18f)) {
                    Icon(Icons.Rounded.Stop, contentDescription = "Stop", tint = CometRose, modifier = Modifier.padding(7.dp).size(16.dp))
                }
            }
        }
    }
}

@Composable
fun AgentBottomPanel(
    agentState: AgentUiState,
    promptText: String,
    onPromptChange: (String) -> Unit,
    expanded: Boolean,
    tabs: List<BrowserTab>,
    oracleTab: BrowserTab?,
    oracleTabIndex: Int?,
    oracleRelayMode: OracleRelayMode,
    pageHints: PageHints,
    recentTasks: List<RecentTask>,
    isListeningVoice: Boolean,
    isPersianUi: Boolean,
    onSelectOracleTab: (String?) -> Unit,
    onStartVoiceInput: () -> Unit,
    onRunTask: (String) -> Unit,
    onAskOracleManual: (String) -> Unit,
    onClearOracleResult: () -> Unit,
    onStop: () -> Unit,
    onResetNewTask: () -> Unit,
    onSubmitUserReply: (String) -> Unit,
    onResolveSubmitConfirm: (Boolean) -> Unit,
    onContinueBudget: () -> Unit,
    onCopyText: (String) -> Unit,
    onShareSummary: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onToggleExpanded: () -> Unit,
    onCollapse: () -> Unit,
    onDeleteRecentTask: (Long) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var userReplyText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val density = LocalDensity.current
    val isImeOpen = WindowInsets.ime.getBottom(density) > 0

    LaunchedEffect(agentState.steps.size) {
        if (agentState.steps.isNotEmpty()) listState.animateScrollToItem(agentState.steps.size - 1)
    }

    // When IME keyboard is open, expand to fill available space above keyboard cleanly so the input box is never crushed
    val heightFraction = when {
        expanded -> 0.96f
        isImeOpen -> 0.92f
        else -> 0.68f
    }

    val isAnythingRunning = agentState.isManualOracleRunning ||
        agentState.status == AgentRunStatus.RUNNING ||
        agentState.status == AgentRunStatus.WAITING_FOR_USER ||
        agentState.status == AgentRunStatus.CONFIRMING_SUBMIT

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .navigationBarsPadding()
            .imePadding()
            .fillMaxHeight(heightFraction)
            .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow)),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = 18.dp
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Drag handle
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpanded)
                    .padding(top = 10.dp, bottom = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(40.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.outline)
                )
            }

            // Header bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(CometCyan, CometIndigo))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color(0xFF04111E), modifier = Modifier.size(17.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isPersianUi) "دستیار هوشمند مرورگر" else "Comet Agent",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (agentState.status != AgentRunStatus.IDLE) {
                        val modelTag = agentState.activeModel.removePrefix("gemini-")
                        Text(
                            text = "${formatElapsed(agentState.elapsedMs)} • ${agentState.stepCount}/${agentState.stepBudget} • $modelTag" +
                                if (agentState.tokensThisRun > 0) " • ${formatTokens(agentState.tokensThisRun)} tok" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (agentState.escalated) CometIndigo else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else if (agentState.isManualOracleRunning) {
                        Text(
                            text = agentState.oracleRelayStatus.ifBlank { "Oracle Tab Relay…" },
                            style = MaterialTheme.typography.labelSmall,
                            color = CometIndigo,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (isAnythingRunning) {
                    Button(
                        onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onStop() },
                        colors = ButtonDefaults.buttonColors(containerColor = CometRose, contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isPersianUi) "توقف" else "Stop", style = MaterialTheme.typography.labelLarge)
                    }
                }

                IconButton(onClick = onToggleExpanded, modifier = Modifier.size(34.dp)) {
                    Icon(if (expanded) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull, contentDescription = "Expand", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onCollapse, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Collapse", modifier = Modifier.size(22.dp))
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Oracle Tab Selector Bar (always accessible in panel)
            OracleTabBar(
                tabs = tabs,
                oracleTab = oracleTab,
                oracleTabIndex = oracleTabIndex,
                oracleRelayMode = oracleRelayMode,
                isPersianUi = isPersianUi,
                onSelectOracleTab = onSelectOracleTab
            )

            // Quota notice
            if (!agentState.quotaNotice.isNullOrBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = CometAmber.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, CometAmber.copy(alpha = 0.4f))
                ) {
                    Text(agentState.quotaNotice, style = MaterialTheme.typography.labelMedium, color = CometAmber, modifier = Modifier.padding(10.dp))
                }
            }

            when (agentState.status) {
                AgentRunStatus.IDLE -> {
                    IdleTaskComposer(
                        promptText = promptText,
                        onPromptChange = onPromptChange,
                        agentState = agentState,
                        hasOracleTab = oracleTab != null,
                        pageHints = pageHints,
                        recentTasks = recentTasks,
                        isListeningVoice = isListeningVoice,
                        isPersianUi = isPersianUi,
                        onVoiceClick = onStartVoiceInput,
                        onSubmitTask = { task ->
                            if (task.isNotBlank()) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onRunTask(task)
                            }
                        },
                        onAskOracleManual = { q ->
                            if (q.isNotBlank()) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onAskOracleManual(q)
                            }
                        },
                        onCopyOracleAnswer = onCopyText,
                        onClearOracleResult = onClearOracleResult,
                        onDeleteRecentTask = onDeleteRecentTask
                    )
                }

                else -> {
                    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = agentState.task,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }

                        if (agentState.status == AgentRunStatus.RUNNING) {
                            val isOraclePhase = agentState.oracleRelayStatus.isNotBlank() &&
                                (agentState.currentActionLabel.contains("Oracle", ignoreCase = true) ||
                                    agentState.currentActionLabel.contains("Continue", ignoreCase = true))
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                shape = RoundedCornerShape(16.dp),
                                color = if (isOraclePhase) CometIndigo.copy(alpha = 0.16f)
                                else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                border = BorderStroke(
                                    1.dp,
                                    if (isOraclePhase) CometIndigo.copy(alpha = 0.65f) else CometCyan.copy(alpha = 0.45f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.2.dp,
                                        color = if (isOraclePhase) CometIndigo else CometCyan
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        if (agentState.currentActionLabel.isNotBlank()) {
                                            Text(
                                                text = agentState.currentActionLabel,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (isOraclePhase) CometIndigo else CometCyan
                                            )
                                        }
                                        if (agentState.streamingText.isNotBlank()) {
                                            Text(
                                                text = agentState.streamingText,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Expandable Oracle Answer inspector card during/after agent run
                        if (agentState.lastOracleAnswer.isNotBlank()) {
                            OracleAnswerCard(
                                statusLine = agentState.oracleRelayStatus.ifBlank {
                                    if (isPersianUi) "آخرین پاسخ اوراکل" else "Latest Oracle Answer"
                                },
                                answer = agentState.lastOracleAnswer,
                                partial = agentState.oracleAnswerPartial,
                                isPersianUi = isPersianUi,
                                initiallyExpanded = false,
                                onCopy = { onCopyText(agentState.lastOracleAnswer) },
                                onDismiss = null
                            )
                            Spacer(Modifier.height(8.dp))
                        }

                        if (!agentState.oracleError.isNullOrBlank()) {
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                shape = RoundedCornerShape(12.dp),
                                color = CometAmber.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, CometAmber.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = "Oracle: ${agentState.oracleError}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CometAmber,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        if (agentState.status == AgentRunStatus.WAITING_FOR_USER && !agentState.pendingQuestion.isNullOrBlank()) {
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                shape = RoundedCornerShape(16.dp),
                                color = CometAmber.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, CometAmber.copy(alpha = 0.55f))
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(if (isPersianUi) "دستیار به پاسخ شما نیاز دارد" else "Agent needs your input", style = MaterialTheme.typography.labelLarge, color = CometAmber)
                                    Text(agentState.pendingQuestion, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        OutlinedTextField(
                                            value = userReplyText,
                                            onValueChange = { userReplyText = it },
                                            placeholder = {
                                                Text(
                                                    if (isPersianUi) "پاسخ خود را بنویسید…" else "Type your reply…",
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            },
                                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                                cursorColor = CometCyan,
                                                focusedContainerColor = MaterialTheme.colorScheme.surface,
                                                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                                focusedBorderColor = CometCyan,
                                                unfocusedBorderColor = MaterialTheme.colorScheme.outline
                                            ),
                                            singleLine = true,
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        Button(
                                            onClick = {
                                                if (userReplyText.isNotBlank()) {
                                                    val r = userReplyText
                                                    userReplyText = ""
                                                    onSubmitUserReply(r)
                                                }
                                            },
                                            shape = RoundedCornerShape(12.dp)
                                        ) { Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Reply") }
                                    }
                                }
                            }
                        }

                        if (agentState.status == AgentRunStatus.CONFIRMING_SUBMIT) {
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                shape = RoundedCornerShape(16.dp),
                                color = CometAmber.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, CometAmber.copy(alpha = 0.6f))
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(if (isPersianUi) "تأیید قبل از ثبت نهایی" else "Confirm final submit", style = MaterialTheme.typography.titleMedium, color = CometAmber)
                                    Text(agentState.pendingSubmitDescription.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Button(
                                            onClick = { onResolveSubmitConfirm(true) },
                                            colors = ButtonDefaults.buttonColors(containerColor = CometMint, contentColor = Color(0xFF041C13)),
                                            modifier = Modifier.weight(1f)
                                        ) { Text(if (isPersianUi) "تأیید و ادامه" else "Approve") }
                                        OutlinedButton(onClick = { onResolveSubmitConfirm(false) }, modifier = Modifier.weight(1f)) {
                                            Text(if (isPersianUi) "لغو" else "Cancel")
                                        }
                                    }
                                }
                            }
                        }

                        if (agentState.status == AgentRunStatus.BUDGET_REACHED) {
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                shape = RoundedCornerShape(16.dp),
                                color = CometIndigo.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, CometIndigo.copy(alpha = 0.55f))
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(if (isPersianUi) "سقف گام‌ها به پایان رسید" else "Step budget reached", style = MaterialTheme.typography.titleMedium, color = CometIndigo)
                                    Text(agentState.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Button(onClick = onContinueBudget, modifier = Modifier.weight(1f)) { Text(if (isPersianUi) "ادامه (+۲۰ گام)" else "Continue (+20 steps)") }
                                        OutlinedButton(onClick = onResetNewTask, modifier = Modifier.weight(1f)) { Text(if (isPersianUi) "پایان" else "Stop") }
                                    }
                                }
                            }
                        }

                        if (agentState.status == AgentRunStatus.COMPLETED) {
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                                shape = RoundedCornerShape(18.dp),
                                color = CometMint.copy(alpha = 0.10f),
                                border = BorderStroke(1.2.dp, CometMint.copy(alpha = 0.5f))
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = CometMint, modifier = Modifier.size(20.dp))
                                        Text(if (isPersianUi) "انجام شد" else "Task Completed", style = MaterialTheme.typography.titleMedium, color = CometMint, modifier = Modifier.weight(1f))
                                        Text("${agentState.requestsThisRun} req • ${formatElapsed(agentState.elapsedMs)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    SelectionContainer { Text(agentState.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface) }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        OutlinedButton(onClick = { onCopyText(agentState.summary) }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(5.dp))
                                            Text(if (isPersianUi) "کپی" else "Copy")
                                        }
                                        OutlinedButton(onClick = { onShareSummary(agentState.summary) }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(5.dp))
                                            Text(if (isPersianUi) "اشتراک" else "Share")
                                        }
                                        Spacer(Modifier.weight(1f))
                                        Button(onClick = onResetNewTask, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                                            Text(if (isPersianUi) "کار جدید" else "New Task")
                                        }
                                    }
                                }
                            }
                        }

                        if (agentState.status == AgentRunStatus.ERROR) {
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                                shape = RoundedCornerShape(16.dp),
                                color = CometRose.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, CometRose.copy(alpha = 0.5f))
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = CometRose)
                                        Text(if (isPersianUi) "خطا در اجرای وظیفه" else "Unable to complete task", style = MaterialTheme.typography.titleMedium, color = CometRose)
                                    }
                                    Text(agentState.errorMessage ?: "Unknown error", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (agentState.errorMessage.orEmpty().contains("API key", ignoreCase = true) ||
                                            agentState.errorMessage.orEmpty().contains("Model", ignoreCase = true)
                                        ) {
                                            Button(onClick = onOpenSettings) {
                                                Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(if (isPersianUi) "تنظیمات" else "Open Settings")
                                            }
                                        } else {
                                            Button(onClick = { onRunTask(agentState.task) }) { Text(if (isPersianUi) "تلاش مجدد" else "Retry") }
                                        }
                                        OutlinedButton(onClick = onResetNewTask) { Text(if (isPersianUi) "بازگشت" else "New Task") }
                                    }
                                }
                            }
                        }

                        LazyColumn(
                            state = listState,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 16.dp)
                        ) {
                            items(agentState.steps, key = { it.stepNumber }) { step -> StepTimelineCard(step) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OracleTabBar(
    tabs: List<BrowserTab>,
    oracleTab: BrowserTab?,
    oracleTabIndex: Int?,
    oracleRelayMode: OracleRelayMode,
    isPersianUi: Boolean,
    onSelectOracleTab: (String?) -> Unit
) {
    var pickerExpanded by remember { mutableStateOf(false) }
    val suggestedTab = remember(tabs) {
        tabs.firstOrNull { AiChatDetector.isLikelyAiChatUrl(it.url) } ?: tabs.firstOrNull()
    }
    val suggestedIndex = remember(tabs, suggestedTab) {
        if (suggestedTab != null) tabs.indexOfFirst { it.id == suggestedTab.id } + 1 else 1
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                Icons.Rounded.Psychology,
                contentDescription = null,
                tint = if (oracleTab != null) CometIndigo else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp)
            )
            Text(
                text = if (oracleTab != null && oracleTabIndex != null) {
                    val name = AiChatDetector.shortLabelForUrl(oracleTab.url, oracleTab.title)
                    if (isPersianUi) "اوراکل: تب #${oracleTabIndex + 1} ($name) • ${oracleRelayMode.label}"
                    else "Oracle: Tab #${oracleTabIndex + 1} ($name) • ${oracleRelayMode.label}"
                } else {
                    if (isPersianUi) "تب اوراکل تنظیم نشده" else "No Oracle tab marked"
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (oracleTab != null) CometIndigo else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box {
            Surface(
                onClick = { pickerExpanded = true },
                shape = RoundedCornerShape(10.dp),
                color = if (oracleTab != null) CometIndigo.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, if (oracleTab != null) CometIndigo.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline)
            ) {
                Text(
                    text = if (oracleTab != null) {
                        if (isPersianUi) "تغییر" else "Change"
                    } else {
                        if (isPersianUi) "استفاده از تب #$suggestedIndex" else "Use tab #$suggestedIndex"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (oracleTab != null) CometIndigo else CometCyan,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }

            DropdownMenu(expanded = pickerExpanded, onDismissRequest = { pickerExpanded = false }) {
                tabs.forEachIndexed { idx, t ->
                    val label = AiChatDetector.shortLabelForUrl(t.url, t.title)
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Tab #${idx + 1}: $label" + if (t.isOracle) " ✓" else "",
                                color = if (t.isOracle) CometIndigo else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        onClick = {
                            pickerExpanded = false
                            onSelectOracleTab(t.id)
                        }
                    )
                }
                if (oracleTab != null) {
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (isPersianUi) "حذف انتخاب اوراکل" else "Unmark Oracle tab",
                                color = CometRose
                            )
                        },
                        onClick = {
                            pickerExpanded = false
                            onSelectOracleTab(null)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun OracleAnswerCard(
    statusLine: String,
    answer: String,
    partial: Boolean,
    isPersianUi: Boolean,
    initiallyExpanded: Boolean,
    onCopy: () -> Unit,
    onDismiss: (() -> Unit)?
) {
    var expanded by remember(answer) { mutableStateOf(initiallyExpanded) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = CometIndigo.copy(alpha = 0.11f),
        border = BorderStroke(1.dp, if (partial) CometAmber.copy(alpha = 0.65f) else CometIndigo.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Psychology, contentDescription = null, tint = CometIndigo, modifier = Modifier.size(18.dp))
                Text(
                    text = statusLine,
                    style = MaterialTheme.typography.labelLarge,
                    color = CometIndigo,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onCopy, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy Oracle answer", tint = CometCyan, modifier = Modifier.size(16.dp))
                }
                if (onDismiss != null) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = "Toggle expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            SelectionContainer {
                Text(
                    text = answer,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (expanded) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun IdleTaskComposer(
    promptText: String,
    onPromptChange: (String) -> Unit,
    agentState: AgentUiState,
    hasOracleTab: Boolean,
    pageHints: PageHints,
    recentTasks: List<RecentTask>,
    isListeningVoice: Boolean,
    isPersianUi: Boolean,
    onVoiceClick: () -> Unit,
    onSubmitTask: (String) -> Unit,
    onAskOracleManual: (String) -> Unit,
    onCopyOracleAnswer: (String) -> Unit,
    onClearOracleResult: () -> Unit,
    onDeleteRecentTask: (Long) -> Unit
) {
    val usePersianChips = isPersianUi || pageHints.isPersian
    val chips = remember(pageHints, usePersianChips) {
        buildList {
            if (usePersianChips) {
                add("این صفحه را خلاصه کن")
                if (pageHints.hasPrices) { add("همه قیمت‌ها را استخراج کن"); add("ارزان‌ترین گزینه را پیدا کن") }
                if (pageHints.hasForm) add("این فرم را بررسی و آماده پر کردن کن")
                add("نکات کلیدی این صفحه چیست؟")
            } else {
                add("Summarize this page")
                if (pageHints.hasPrices) { add("Extract all prices"); add("Find the cheapest option") }
                if (pageHints.hasForm) add("Fill this form")
                add("Extract key links and takeaways")
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Pinned Task Input + Action Buttons — NEVER covered or crushed by keyboard!
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = promptText,
                onValueChange = onPromptChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp, max = 148.dp),
                minLines = 2,
                maxLines = 5,
                singleLine = false,
                shape = RoundedCornerShape(18.dp),
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface
                ),
                placeholder = {
                    Text(
                        text = if (isPersianUi) "بگویید دستیار در این صفحه چه کاری انجام دهد…"
                        else "Tell the agent what to do on this page…",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    cursorColor = CometCyan,
                    focusedBorderColor = CometCyan,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                trailingIcon = {
                    IconButton(onClick = onVoiceClick) {
                        Icon(
                            Icons.Rounded.Mic,
                            contentDescription = "Voice input",
                            tint = if (isListeningVoice) CometRose else CometCyan
                        )
                    }
                }
            )

            // Action Buttons: Run Agent Task + Manual Ask Oracle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onSubmitTask(promptText) },
                    enabled = promptText.isNotBlank() && !agentState.isManualOracleRunning,
                    modifier = Modifier
                        .weight(1.35f)
                        .height(46.dp),
                    shape = RoundedCornerShape(15.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CometCyan, contentColor = Color(0xFF04111E))
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (isPersianUi) "اجرای وظیفه" else "Run Agent",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = { onAskOracleManual(promptText) },
                    enabled = promptText.isNotBlank() && !agentState.isManualOracleRunning,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp),
                    shape = RoundedCornerShape(15.dp),
                    border = BorderStroke(
                        1.2.dp,
                        if (hasOracleTab) CometIndigo else MaterialTheme.colorScheme.outline
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(
                        Icons.Rounded.Psychology,
                        contentDescription = null,
                        tint = if (hasOracleTab) CometIndigo else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (isPersianUi) "پرسش از اوراکل" else "Ask Oracle",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (hasOracleTab) CometIndigo else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }

        // Scrollable bottom area: manual Oracle status/answer + suggested chips + recent tasks
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            if (agentState.isManualOracleRunning) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = CometIndigo.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, CometIndigo.copy(alpha = 0.6f))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = CometIndigo)
                            Text(
                                text = agentState.oracleRelayStatus.ifBlank { "Waiting for Oracle answer…" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            if (!agentState.oracleError.isNullOrBlank()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = CometRose.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, CometRose.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = CometRose, modifier = Modifier.size(18.dp))
                            Text(
                                text = agentState.oracleError,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = onClearOracleResult, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            if (agentState.lastOracleAnswer.isNotBlank() && !agentState.isManualOracleRunning) {
                item {
                    OracleAnswerCard(
                        statusLine = agentState.oracleRelayStatus.ifBlank {
                            if (isPersianUi) "پاسخ اوراکل" else "Oracle Answer"
                        },
                        answer = agentState.lastOracleAnswer,
                        partial = agentState.oracleAnswerPartial,
                        isPersianUi = isPersianUi,
                        initiallyExpanded = true,
                        onCopy = { onCopyOracleAnswer(agentState.lastOracleAnswer) },
                        onDismiss = onClearOracleResult
                    )
                }
            }

            item {
                Text(
                    text = if (isPersianUi) "پیشنهاد برای این صفحه" else "Suggested for this page",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    chips.forEach { chip ->
                        Surface(
                            onClick = { onSubmitTask(chip) },
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Text(
                                text = chip,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp)
                            )
                        }
                    }
                }
            }

            if (recentTasks.isNotEmpty()) {
                item {
                    Text(
                        text = if (isPersianUi) "وظایف اخیر" else "Recent tasks",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(recentTasks.take(8), key = { it.id }) { item ->
                    Surface(
                        onClick = { onSubmitTask(item.prompt) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                            Text(
                                text = item.prompt,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { onDeleteRecentTask(item.id) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepTimelineCard(step: AgentStepRecord) {
    val firstType = step.actionTypes.firstOrNull()
    val isOracle = firstType == "ask_oracle"
    val icon = when (firstType) {
        "ask_oracle" -> Icons.Rounded.Psychology
        "click" -> Icons.Rounded.TouchApp
        "type", "select", "check" -> Icons.Rounded.Edit
        "done" -> Icons.Rounded.CheckCircle
        else -> Icons.Rounded.AutoAwesome
    }
    val tint = when {
        !step.success -> CometAmber
        isOracle -> CometIndigo
        else -> CometCyan
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(0.8.dp, if (step.success) (if (isOracle) CometIndigo.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline) else CometAmber.copy(alpha = 0.55f))
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier.size(28.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Step ${step.stepNumber} • ${step.modelUsed.removePrefix("gemini-")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(String.format(Locale.US, "%.1fs", step.durationMs / 1000.0), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(step.actionDescriptions.joinToString(" → "), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurface)
                if (step.outcome.isNotBlank() && step.outcome != "Done") {
                    Text(step.outcome, style = MaterialTheme.typography.labelSmall, color = if (step.success) MaterialTheme.colorScheme.onSurfaceVariant else CometAmber, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private fun formatElapsed(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    return String.format(Locale.US, "%02d:%02d", totalSec / 60L, totalSec % 60L)
}

private fun formatTokens(tokens: Long): String =
    if (tokens >= 1000L) String.format(Locale.US, "%.1fk", tokens / 1000.0) else "$tokens"
