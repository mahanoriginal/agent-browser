package com.mahanoriginal.agentbrowser.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mahanoriginal.agentbrowser.agent.ConnectionTestResult
import com.mahanoriginal.agentbrowser.ui.theme.CometCyan
import com.mahanoriginal.agentbrowser.ui.theme.CometIndigo
import com.mahanoriginal.agentbrowser.ui.theme.CometMint
import com.mahanoriginal.agentbrowser.ui.theme.CometRose
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(
    defaultModel: String,
    isPersianUi: Boolean,
    onSaveApiKey: (String) -> Unit,
    onTestConnection: suspend (String, String) -> ConnectionTestResult,
    onOpenAiStudio: () -> Unit,
    onRunTestTask: () -> Unit,
    onContinueToBrowser: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var apiKey by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<ConnectionTestResult?>(null) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        // Outer non-scrolling container enforces safeDrawing top/cutout + bottom/IME insets so title is NEVER clipped
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .navigationBarsPadding()
                .imePadding()
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(CometCyan, CometIndigo))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color(0xFF04111E), modifier = Modifier.size(32.dp))
                }

                Text(
                    text = "Agent Browser",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = if (isPersianUi) "مرورگر سریع با دستیار هوشمند داخلی که صفحه را می‌بیند، کلیک می‌کند، فرم‌ها را پر می‌کند و کارهای چندمرحله‌ای را به‌صورت خودکار انجام می‌دهد."
                    else "A fast mobile browser with a built-in AI agent that sees live pages, clicks, types, navigates, and completes multi-step tasks autonomously.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OnboardingFeatureRow(
                    Icons.Rounded.Bolt,
                    if (isPersianUi) "سریع و هوشمند" else "Engineered for speed",
                    if (isPersianUi) "نقشه سبک DOM، اجرای دسته‌ای اکشن‌ها و مسیریابی خودکار مدل"
                    else "DOM-first observation, batched actions, and automatic Fast → Smart escalation."
                )
                OnboardingFeatureRow(
                    Icons.Rounded.Psychology,
                    if (isPersianUi) "رله تب اوراکل (Brain Tab)" else "Oracle Tab Relay",
                    if (isPersianUi) "هر تب چت هوش مصنوعی (DeepSeek، ChatGPT و...) را به عنوان مغز دستیار انتخاب کنید"
                    else "Mark any logged-in AI chat tab (DeepSeek, ChatGPT, Claude, Gemini) as the agent's brain."
                )
                OnboardingFeatureRow(
                    Icons.Rounded.Shield,
                    if (isPersianUi) "خصوصی و تحت کنترل شما" else "Private & under your control",
                    if (isPersianUi) "بدون ردیاب و تبلیغات؛ کلید API رمزنگاری‌شده در Android Keystore"
                    else "No analytics or trackers. Your API key stays encrypted in Android Keystore."
                )

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (isPersianUi) "تنظیم کلید Gemini API" else "Connect Gemini API", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { apiKey = it; onSaveApiKey(it) },
                            label = { Text("Gemini API Key") },
                            leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onOpenAiStudio, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(if (isPersianUi) "Google AI Studio" else "Get Free Key")
                            }
                            OutlinedButton(
                                onClick = {
                                    onSaveApiKey(apiKey)
                                    scope.launch {
                                        testing = true
                                        testResult = onTestConnection(apiKey, defaultModel)
                                        testing = false
                                    }
                                },
                                enabled = apiKey.isNotBlank() && !testing,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                if (testing) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                else Text(if (isPersianUi) "تست اتصال" else "Test Key")
                            }
                        }
                        testResult?.let { res ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (res.success) Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = CometMint, modifier = Modifier.size(16.dp))
                                Text(res.message, style = MaterialTheme.typography.labelMedium, color = if (res.success) CometMint else CometRose)
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Button(
                    onClick = { onSaveApiKey(apiKey); onRunTestTask() },
                    enabled = apiKey.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CometCyan, contentColor = Color(0xFF04111E))
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (isPersianUi) "اجرای وظیفه آزمایشی یک‌کلیکی" else "Try a One-Tap Live Test Task", style = MaterialTheme.typography.titleMedium)
                }

                TextButton(
                    onClick = { if (apiKey.isNotBlank()) onSaveApiKey(apiKey); onContinueToBrowser() },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text(if (isPersianUi) "ورود مستقیم به مرورگر" else "Continue to Browser", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun OnboardingFeatureRow(icon: ImageVector, title: String, subtitle: String) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = RoundedCornerShape(12.dp), color = CometCyan.copy(alpha = 0.14f)) {
            Icon(icon, contentDescription = null, tint = CometCyan, modifier = Modifier.padding(9.dp).size(20.dp))
        }
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onBackground)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
