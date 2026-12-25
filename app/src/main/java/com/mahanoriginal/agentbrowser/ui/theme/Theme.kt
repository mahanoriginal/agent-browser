package com.mahanoriginal.agentbrowser.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.mahanoriginal.agentbrowser.R
import com.mahanoriginal.agentbrowser.data.ThemeMode

val ObsidianBg = Color(0xFF090B10)
val ObsidianSurface = Color(0xFF11151E)
val ObsidianCard = Color(0xFF171C28)
val ObsidianBorder = Color(0xFF262F42)
val CometCyan = Color(0xFF38BDF8)
val CometIndigo = Color(0xFF818CF8)
val CometMint = Color(0xFF34D399)
val CometAmber = Color(0xFFFBBF24)
val CometRose = Color(0xFFFB7185)
val IncognitoPurple = Color(0xFFA78BFA)

val TextPrimaryDark = Color(0xFFF1F5F9)
val TextSecondaryDark = Color(0xFF94A3B8)

val LightBg = Color(0xFFF6F8FC)
val LightSurface = Color(0xFFFFFFFF)
val LightCard = Color(0xFFEEF2F9)
val LightBorder = Color(0xFFD6DEEC)
val TextPrimaryLight = Color(0xFF0F172A)
val TextSecondaryLight = Color(0xFF475569)

private val DarkColors = darkColorScheme(
    primary = CometCyan,
    onPrimary = Color(0xFF04131E),
    primaryContainer = Color(0xFF12283F),
    onPrimaryContainer = Color(0xFFBAE6FD),
    secondary = CometIndigo,
    onSecondary = Color(0xFF0D1026),
    secondaryContainer = Color(0xFF1E2246),
    onSecondaryContainer = Color(0xFFE0E7FF),
    tertiary = CometMint,
    onTertiary = Color(0xFF032016),
    background = ObsidianBg,
    onBackground = TextPrimaryDark,
    surface = ObsidianSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = ObsidianCard,
    onSurfaceVariant = TextSecondaryDark,
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF1B2231),
    error = CometRose,
    onError = Color(0xFF2A040C)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF082F49),
    secondary = Color(0xFF4F46E5),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0E7FF),
    onSecondaryContainer = Color(0xFF1E1B4B),
    tertiary = Color(0xFF059669),
    onTertiary = Color.White,
    background = LightBg,
    onBackground = TextPrimaryLight,
    surface = LightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = LightCard,
    onSurfaceVariant = TextSecondaryLight,
    outline = LightBorder,
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFE11D48),
    onError = Color.White
)

val AgentFontFamily = FontFamily(
    Font(R.font.noto_sans_arabic_regular, FontWeight.Normal),
    Font(R.font.noto_sans_arabic_regular, FontWeight.Medium),
    Font(R.font.noto_sans_arabic_bold, FontWeight.SemiBold),
    Font(R.font.noto_sans_arabic_bold, FontWeight.Bold)
)

val AgentTypography = Typography(
    headlineMedium = TextStyle(fontFamily = AgentFontFamily, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontFamily = AgentFontFamily, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = AgentFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 21.sp),
    bodyLarge = TextStyle(fontFamily = AgentFontFamily, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = AgentFontFamily, fontWeight = FontWeight.Normal, fontSize = 13.5.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontFamily = AgentFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = AgentFontFamily, fontWeight = FontWeight.Medium, fontSize = 11.5.sp, lineHeight = 15.sp),
    labelSmall = TextStyle(fontFamily = AgentFontFamily, fontWeight = FontWeight.Medium, fontSize = 10.5.sp, lineHeight = 14.sp)
)

@Composable
fun AgentBrowserTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (useDark) DarkColors else LightColors,
        typography = AgentTypography,
        content = content
    )
}
