package com.mahanoriginal.agentbrowser.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mahanoriginal.agentbrowser.agent.ConnectionTestResult
import com.mahanoriginal.agentbrowser.data.AiChatDetector
import com.mahanoriginal.agentbrowser.data.AppLanguage
import com.mahanoriginal.agentbrowser.data.AppSettings
import com.mahanoriginal.agentbrowser.data.BrowserTab
import com.mahanoriginal.agentbrowser.data.InteractionSpeed
import com.mahanoriginal.agentbrowser.data.OracleRelayMode
import com.mahanoriginal.agentbrowser.data.QuotaStats
import com.mahanoriginal.agentbrowser.data.ScreenshotMode
import com.mahanoriginal.agentbrowser.data.SearchEngine
import com.mahanoriginal.agentbrowser.data.ThemeMode
import com.mahanoriginal.agentbrowser.ui.theme.CometCyan
import com.mahanoriginal.agentbrowser.ui.theme.CometIndigo
import com.mahanoriginal.agentbrowser.ui.theme.CometMint
import com.mahanoriginal.agentbrowser.ui.theme.CometRose
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    settings: AppSettings,
    quota: QuotaStats,
    oracleTab: BrowserTab?,
    oracleTabIndex: Int?,
    resetCountdown: String,
    initialApiKey: String,
    isPersianUi: Boolean,
    onSaveApiKey: (String) -> Unit,
    onClearOracleTab: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onTestConnection: suspend (apiKey: String, model: String) -> ConnectionTestResult,
    onOpenAiStudio: () -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var apiKey by remember { mutableStateOf(initialApiKey) }
    var showKey by remember { mutableStateOf(false) }
    var fastModel by remember { mutableStateOf(settings.fastModel) }
    var smartModel by remember { mutableStateOf(settings.smartModel) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<ConnectionTestResult?>(null) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .imePadding()
        ) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                Text(if (isPersianUi) "تنظیمات" else "Settings", style = MaterialTheme.typography.titleLarge)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. Gemini API Key
                SettingsCard(if (isPersianUi) "کلید API جمنای (Gemini)" else "Gemini API Key") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = CometMint, modifier = Modifier.size(14.dp))
                        Text(
                            if (isPersianUi) "ذخیره رمزنگاری‌شده با Android Keystore" else "Stored encrypted via Android Keystore. Sent only to Google Gemini.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it; onSaveApiKey(it) },
                        label = { Text("API Key") },
                        leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = "Toggle visibility")
                            }
                        },
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onOpenAiStudio, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(if (isPersianUi) "دریافت کلید" else "AI Studio")
                        }
                        Button(
                            onClick = {
                                onSaveApiKey(apiKey)
                                onUpdateSettings { it.copy(fastModel = fastModel.trim(), smartModel = smartModel.trim()) }
                                scope.launch {
                                    testing = true
                                    testResult = onTestConnection(apiKey, fastModel)
                                    testing = false
                                }
                            },
                            enabled = !testing,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = CometCyan, contentColor = Color(0xFF04111E))
                        ) {
                            if (testing) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF04111E))
                            else Text(if (isPersianUi) "تست اتصال" else "Test Connection")
                        }
                    }
                    testResult?.let { res ->
                        Surface(shape = RoundedCornerShape(12.dp), color = (if (res.success) CometMint else CometRose).copy(alpha = 0.14f)) {
                            Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (res.success) Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = CometMint, modifier = Modifier.size(18.dp))
                                Text(res.message, style = MaterialTheme.typography.labelMedium, color = if (res.success) CometMint else CometRose)
                            }
                        }
                    }
                }

                // 2. Oracle Tab Relay ("Brain Tab")
                SettingsCard(if (isPersianUi) "رله تب اوراکل (Brain Tab)" else "Oracle Tab Relay (Brain Tab)") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Psychology, contentDescription = null, tint = CometIndigo, modifier = Modifier.size(18.dp))
                        Text(
                            text = if (oracleTab != null && oracleTabIndex != null) {
                                val label = AiChatDetector.shortLabelForUrl(oracleTab.url, oracleTab.title)
                                if (isPersianUi) "تب اوراکل فعلی: تب #${oracleTabIndex + 1} ($label)"
                                else "Active Oracle: Tab #${oracleTabIndex + 1} ($label)"
                            } else {
                                if (isPersianUi) "تب اوراکلی انتخاب نشده (روی تب در لیست تب‌ها نگه دارید)"
                                else "No Oracle tab marked (long-press a tab in Tab Switcher)"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (oracleTab != null) CometIndigo else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (oracleTab != null) {
                            TextButton(onClick = onClearOracleTab) {
                                Text(if (isPersianUi) "حذف" else "Clear", color = CometRose)
                            }
                        }
                    }

                    Text(if (isPersianUi) "حالت رله اوراکل" else "Oracle relay mode", style = MaterialTheme.typography.labelLarge)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OracleRelayMode.entries.forEach { mode ->
                            val selected = settings.oracleRelayMode == mode
                            Surface(
                                onClick = { onUpdateSettings { it.copy(oracleRelayMode = mode) } },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) CometIndigo.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, if (selected) CometIndigo else MaterialTheme.colorScheme.outline)
                            ) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) CometIndigo else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                    Text(
                        text = when (settings.oracleRelayMode) {
                            OracleRelayMode.AUTO -> if (isPersianUi) "دستیار برای سوالات پیچیده، آزمون‌ها و متن‌نویسی از تب اوراکل کمک می‌گیرد."
                            else "Agent automatically delegates tough questions, quizzes, and writing to your Oracle tab."
                            OracleRelayMode.ALWAYS -> if (isPersianUi) "دستیار موظف است تمام سوالات اصلی را از تب اوراکل بپرسد."
                            else "Agent must route every substantive question through the Oracle tab."
                            OracleRelayMode.NEVER -> if (isPersianUi) "اکشن ask_oracle غیرفعال است."
                            else "Oracle relay action is disabled during autonomous runs."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isPersianUi) "رله اوراکل در پس‌زمینه" else "Background Oracle relay",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = if (isPersianUi) "بدون جابه‌جایی تب؛ در صفحه فعلی می‌مانید (در صورت خطا خودکار به تب اوراکل می‌رود)"
                                else "Keep your target tab on screen while Oracle runs behind it (auto-falls back to visible switch if a site stalls).",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.backgroundOracleRelay,
                            onCheckedChange = { c -> onUpdateSettings { it.copy(backgroundOracleRelay = c) } }
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (isPersianUi) "مهلت انتظار پاسخ اوراکل" else "Oracle response timeout", style = MaterialTheme.typography.bodyMedium)
                        Text("${settings.oracleTimeoutSec}s", style = MaterialTheme.typography.titleMedium, color = CometIndigo)
                    }
                    Slider(
                        value = settings.oracleTimeoutSec.toFloat(),
                        onValueChange = { v -> onUpdateSettings { it.copy(oracleTimeoutSec = v.toInt()) } },
                        valueRange = 30f..300f,
                        steps = 8
                    )
                }

                // 3. Model Routing
                SettingsCard(if (isPersianUi) "مسیریابی مدل‌ها" else "Model Routing") {
                    OutlinedTextField(
                        value = fastModel,
                        onValueChange = { fastModel = it; onUpdateSettings { s -> s.copy(fastModel = it) } },
                        label = { Text(if (isPersianUi) "مدل سریع پیش‌فرض (Fast)" else "Fast default model") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = smartModel,
                        onValueChange = { smartModel = it; onUpdateSettings { s -> s.copy(smartModel = it) } },
                        label = { Text(if (isPersianUi) "مدل ارتقا برای گام‌های پیچیده (Smart)" else "Escalation model (Smart)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(onClick = {
                        fastModel = AppSettings.DEFAULT_FAST_MODEL
                        smartModel = AppSettings.DEFAULT_SMART_MODEL
                        onUpdateSettings { it.copy(fastModel = AppSettings.DEFAULT_FAST_MODEL, smartModel = AppSettings.DEFAULT_SMART_MODEL) }
                    }) { Text(if (isPersianUi) "بازگشت به مدل‌های پیش‌فرض" else "Reset default model IDs", color = CometCyan) }
                }

                // 4. Quota Dashboard
                SettingsCard(if (isPersianUi) "مصرف سهمیه امروز" else "Today's API Quota Usage") {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (isPersianUi) "تعداد درخواست امروز" else "Total requests today", style = MaterialTheme.typography.bodyMedium)
                        Text("${quota.totalRequestsToday}", style = MaterialTheme.typography.titleMedium, color = CometCyan)
                    }
                    quota.requestsByModel.forEach { (model, count) ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(model, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("$count req", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (isPersianUi) "توکن مصرفی امروز" else "Tokens today", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${quota.totalTokensToday}", style = MaterialTheme.typography.labelMedium)
                    }
                    Text(
                        if (isPersianUi) "بازنشانی سهمیه رایگان: نیمه‌شب به وقت اقیانوس آرام ($resetCountdown دیگر)"
                        else "Free-tier quota resets at midnight Pacific (in $resetCountdown)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // 5. Agent Controls
                SettingsCard(if (isPersianUi) "کنترل‌های دستیار" else "Agent Controls") {
                    Text(if (isPersianUi) "ارسال اسکرین‌شات به مدل" else "Screenshot attachment", style = MaterialTheme.typography.labelLarge)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ScreenshotMode.entries.forEach { mode ->
                            val selected = settings.screenshotMode == mode
                            Surface(
                                onClick = { onUpdateSettings { it.copy(screenshotMode = mode) } },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) CometCyan.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, if (selected) CometCyan else MaterialTheme.colorScheme.outline)
                            ) {
                                Text(mode.label, style = MaterialTheme.typography.labelLarge, color = if (selected) CometCyan else MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(vertical = 10.dp), textAlign = TextAlign.Center)
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (isPersianUi) "سقف گام‌ها (Step Budget)" else "Step budget per task", style = MaterialTheme.typography.bodyMedium)
                        Text("${settings.stepBudget}", style = MaterialTheme.typography.titleMedium, color = CometCyan)
                    }
                    Slider(value = settings.stepBudget.toFloat(), onValueChange = { v -> onUpdateSettings { it.copy(stepBudget = v.toInt()) } }, valueRange = 10f..200f, steps = 18)

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isPersianUi) "تعامل طبیعی (Natural interaction)" else "Natural interaction",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = if (isPersianUi) "تایپ کاراکتر‌به‌کاراکتر، حرکت اشاره‌گر پیش از کلیک و مکث طبیعی برای سازگاری بهتر با فرم‌ها و اعتبارسنجی سایت‌ها"
                                else "Types character-by-character, moves pointer before clicks, and paces actions naturally. Improves reliability on sites that need real key/mouse events and feels less robotic.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.naturalInteraction,
                            onCheckedChange = { c -> onUpdateSettings { it.copy(naturalInteraction = c) } }
                        )
                    }

                    if (settings.naturalInteraction) {
                        Text(
                            text = if (isPersianUi) "سرعت تعامل طبیعی" else "Interaction speed",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InteractionSpeed.entries.forEach { spd ->
                                val selected = settings.interactionSpeed == spd
                                Surface(
                                    onClick = { onUpdateSettings { it.copy(interactionSpeed = spd) } },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) CometCyan.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, if (selected) CometCyan else MaterialTheme.colorScheme.outline)
                                ) {
                                    Text(
                                        text = spd.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) CometCyan else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(vertical = 10.dp),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(if (isPersianUi) "تأیید قبل از ثبت نهایی" else "Confirm before final submit", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                if (isPersianUi) "پیش‌فرض خاموش؛ پیش از کلیک روی پرداخت یا ارسال نهایی از شما می‌پرسد"
                                else "Defaults OFF. Pauses before clicking final submit/checkout/send buttons.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = settings.confirmBeforeSubmit, onCheckedChange = { c -> onUpdateSettings { it.copy(confirmBeforeSubmit = c) } })
                    }
                }

                // 6. Browser Preferences
                SettingsCard(if (isPersianUi) "مرورگر" else "Browser") {
                    Text(if (isPersianUi) "موتور جستجو" else "Search engine", style = MaterialTheme.typography.labelLarge)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SearchEngine.entries.forEach { engine ->
                            val selected = settings.searchEngine == engine
                            Surface(
                                onClick = { onUpdateSettings { it.copy(searchEngine = engine) } },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) CometCyan.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, if (selected) CometCyan else MaterialTheme.colorScheme.outline)
                            ) {
                                Text(engine.displayName, style = MaterialTheme.typography.labelMedium, color = if (selected) CometCyan else MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(vertical = 10.dp), textAlign = TextAlign.Center)
                            }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(if (isPersianUi) "مسدودکننده تبلیغات و پاپ‌آپ" else "Ad & pop-up blocker")
                            Text(if (isPersianUi) "کل مسدودشده‌ها: ${quota.totalAdsBlocked}" else "Total blocked: ${quota.totalAdsBlocked}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.adBlockEnabled, onCheckedChange = { c -> onUpdateSettings { it.copy(adBlockEnabled = c) } })
                    }

                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (isPersianUi) "حالت تیره پیش‌فرض صفحات وب" else "Dark mode for web pages by default")
                        Switch(checked = settings.darkWebPagesDefault, onCheckedChange = { c -> onUpdateSettings { it.copy(darkWebPagesDefault = c) } })
                    }
                }

                // 7. Theme & Language
                SettingsCard(if (isPersianUi) "ظاهر و زبان" else "Appearance & Language") {
                    Text(if (isPersianUi) "پوسته" else "Theme", style = MaterialTheme.typography.labelLarge)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            val selected = settings.themeMode == mode
                            Surface(
                                onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) CometCyan.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, if (selected) CometCyan else MaterialTheme.colorScheme.outline)
                            ) {
                                Text(mode.label, style = MaterialTheme.typography.labelLarge, color = if (selected) CometCyan else MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(vertical = 10.dp), textAlign = TextAlign.Center)
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text(if (isPersianUi) "زبان رابط کاربری" else "UI Language", style = MaterialTheme.typography.labelLarge)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppLanguage.entries.forEach { lang ->
                            val selected = settings.language == lang
                            Surface(
                                onClick = { onUpdateSettings { it.copy(language = lang) } },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) CometCyan.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, if (selected) CometCyan else MaterialTheme.colorScheme.outline)
                            ) {
                                Text(lang.label, style = MaterialTheme.typography.labelLarge, color = if (selected) CometCyan else MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(vertical = 10.dp), textAlign = TextAlign.Center)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            content()
        }
    }
}
