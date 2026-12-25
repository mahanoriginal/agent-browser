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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mahanoriginal.agentbrowser.agent.AgentRunStatus
import com.mahanoriginal.agentbrowser.agent.AgentStepRecord
import com.mahanoriginal.agentbrowser.agent.AgentUiState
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
    val active = agentState.status == AgentRunStatus.RUNNING ||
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
            border = BorderStroke(1.2.dp, CometCyan.copy(alpha = 0.7f)),
            shadowElevation = 10.dp
        ) {
            Row(
                modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (agentState.status == AgentRunStatus.RUNNING) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = CometCyan)
                } else {
                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = CometAmber, modifier = Modifier.size(18.dp))
                }

                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = when (agentState.status) {
                            AgentRunStatus.WAITING_FOR_USER -> "Agent needs your reply"
                            AgentRunStatus.CONFIRMING_SUBMIT -> "Confirm final submit"
                            AgentRunStatus.BUDGET_REACHED -> "Step budget reached"
                            else -> agentState.currentActionLabel.ifBlank { agentState.streamingText.ifBlank { "Working…" } }
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Step ${agentState.stepCount}/${agentState.stepBudget} • ${formatElapsed(agentState.elapsedMs)}",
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
    expanded: Boolean,
    pageHints: PageHints,
    recentTasks: List<RecentTask>,
    voiceInputText: String?,
    isListeningVoice: Boolean,
    isPersianUi: Boolean,
    onVoiceConsumed: () -> Unit,
    onStartVoiceInput: () -> Unit,
    onRunTask: (String) -> Unit,
    onStop: () -> Unit,
    onResetNewTask: () -> Unit,
    onSubmitUserReply: (String) -> Unit,
    onResolveSubmitConfirm: (Boolean) -> Unit,
    onContinueBudget: () -> Unit,
    onCopySummary: (String) -> Unit,
    onShareSummary: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onToggleExpanded: () -> Unit,
    onCollapse: () -> Unit,
    onDeleteRecentTask: (Long) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var promptText by remember { mutableStateOf("") }
    var userReplyText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(voiceInputText) {
        if (!voiceInputText.isNullOrBlank()) {
            promptText = if (promptText.isBlank()) voiceInputText else "$promptText $voiceInputText"
            onVoiceConsumed()
        }
    }

    LaunchedEffect(agentState.steps.size) {
        if (agentState.steps.isNotEmpty()) listState.animateScrollToItem(agentState.steps.size - 1)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(if (expanded) 0.96f else 0.62f)
            .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
            .imePadding(),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = 18.dp
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onToggleExpanded).padding(top = 10.dp, bottom = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(modifier = Modifier.width(40.dp).height(4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outline))
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier.size(30.dp).clip(CircleShape).background(Brush.linearGradient(listOf(CometCyan, CometIndigo))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color(0xFF04111E), modifier = Modifier.size(17.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(if (isPersianUi) "دستیار هوشمند مرورگر" else "Comet Agent", style = MaterialTheme.typography.titleMedium)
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
                    }
                }

                if (agentState.status == AgentRunStatus.RUNNING ||
                    agentState.status == AgentRunStatus.WAITING_FOR_USER ||
                    agentState.status == AgentRunStatus.CONFIRMING_SUBMIT
                ) {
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
                        onPromptChange = { promptText = it },
                        pageHints = pageHints,
                        recentTasks = recentTasks,
                        isListeningVoice = isListeningVoice,
                        isPersianUi = isPersianUi,
                        onVoiceClick = onStartVoiceInput,
                        onSubmit = { task ->
                            if (task.isNotBlank()) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                promptText = ""
                                onRunTask(task)
                            }
                        },
                        onDeleteRecentTask = onDeleteRecentTask
                    )
                }

                else -> {
                    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = agentState.task,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }

                        if (agentState.status == AgentRunStatus.RUNNING) {
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, CometCyan.copy(alpha = 0.45f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.2.dp, color = CometCyan)
                                    Column(modifier = Modifier.weight(1f)) {
                                        if (agentState.currentActionLabel.isNotBlank()) {
                                            Text(agentState.currentActionLabel, style = MaterialTheme.typography.labelLarge, color = CometCyan)
                                        }
                                        if (agentState.streamingText.isNotBlank()) {
                                            Text(agentState.streamingText, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }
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
                                    Text(agentState.pendingQuestion, style = MaterialTheme.typography.bodyMedium)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        OutlinedTextField(
                                            value = userReplyText,
                                            onValueChange = { userReplyText = it },
                                            placeholder = { Text(if (isPersianUi) "پاسخ خود را بنویسید…" else "Type your reply…") },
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
                                    Text(agentState.pendingSubmitDescription.orEmpty(), style = MaterialTheme.typography.bodyMedium)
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
                                    Text(agentState.summary, style = MaterialTheme.typography.bodyMedium)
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
                                    SelectionContainer { Text(agentState.summary, style = MaterialTheme.typography.bodyMedium) }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        OutlinedButton(onClick = { onCopySummary(agentState.summary) }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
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
                                    Text(agentState.errorMessage ?: "Unknown error", style = MaterialTheme.typography.bodyMedium)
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
private fun IdleTaskComposer(
    promptText: String,
    onPromptChange: (String) -> Unit,
    pageHints: PageHints,
    recentTasks: List<RecentTask>,
    isListeningVoice: Boolean,
    isPersianUi: Boolean,
    onVoiceClick: () -> Unit,
    onSubmit: (String) -> Unit,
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

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 14.dp)
    ) {
        item {
            OutlinedTextField(
                value = promptText,
                onValueChange = onPromptChange,
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(18.dp),
                placeholder = {
                    Text(
                        if (isPersianUi) "بگویید دستیار در این صفحه چه کاری انجام دهد…" else "Tell the agent what to do on this page…",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CometCyan,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                trailingIcon = {
                    IconButton(onClick = onVoiceClick) {
                        Icon(Icons.Rounded.Mic, contentDescription = "Voice input", tint = if (isListeningVoice) CometRose else CometCyan)
                    }
                }
            )
        }

        item {
            Button(
                onClick = { onSubmit(promptText) },
                enabled = promptText.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CometCyan, contentColor = Color(0xFF04111E))
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isPersianUi) "اجرای وظیفه" else "Run Agent Task", style = MaterialTheme.typography.titleMedium)
            }
        }

        item {
            Text(if (isPersianUi) "پیشنهاد برای این صفحه" else "Suggested for this page", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                chips.forEach { chip ->
                    Surface(
                        onClick = { onSubmit(chip) },
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Text(chip, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp))
                    }
                }
            }
        }

        if (recentTasks.isNotEmpty()) {
            item {
                Spacer(Modifier.height(2.dp))
                Text(if (isPersianUi) "وظایف اخیر" else "Recent tasks", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(recentTasks.take(8), key = { it.id }) { item ->
                Surface(onClick = { onSubmit(item.prompt) }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        Text(item.prompt, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        IconButton(onClick = { onDeleteRecentTask(item.id) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepTimelineCard(step: AgentStepRecord) {
    val icon = when (step.actionTypes.firstOrNull()) {
        "click" -> Icons.Rounded.TouchApp
        "type", "select", "check" -> Icons.Rounded.Edit
        "done" -> Icons.Rounded.CheckCircle
        else -> Icons.Rounded.AutoAwesome
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(0.8.dp, if (step.success) MaterialTheme.colorScheme.outline else CometAmber.copy(alpha = 0.55f))
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier.size(28.dp).clip(CircleShape).background(if (step.success) CometCyan.copy(alpha = 0.14f) else CometAmber.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = if (step.success) CometCyan else CometAmber, modifier = Modifier.size(16.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Step ${step.stepNumber} • ${step.modelUsed.removePrefix("gemini-")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(String.format(Locale.US, "%.1fs", step.durationMs / 1000.0), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(step.actionDescriptions.joinToString(" → "), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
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
