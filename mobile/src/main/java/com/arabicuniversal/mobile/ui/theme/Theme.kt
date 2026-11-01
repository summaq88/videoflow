package com.arabicuniversal.mobile.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight

val Ink = Color(0xFF0A0A0F)
val Panel = Color(0xFF15151D)
val PanelHigh = Color(0xFF20202B)
val Gold = Color(0xFFF0B43C)
val Teal = Color(0xFF2EC4B6)
val LiveRed = Color(0xFFE5383B)
val TextHigh = Color(0xFFF2F2F5)
val TextMid = Color(0xFFA8A8B6)

private val Scheme = darkColorScheme(
    primary = Gold,
    onPrimary = Color.Black,
    secondary = Teal,
    onSecondary = Color.Black,
    background = Ink,
    onBackground = TextHigh,
    surface = Panel,
    onSurface = TextHigh,
    surfaceVariant = PanelHigh,
    onSurfaceVariant = TextMid,
    surfaceContainer = Panel,
    surfaceContainerHigh = PanelHigh,
    error = LiveRed,
)

private val Base = Typography()
private val Type = Base.copy(
    headlineLarge = Base.headlineLarge.copy(fontWeight = FontWeight.Black),
    headlineMedium = Base.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.Bold),
)

@Composable
fun AutTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = Type, content = content)
}

@Composable
@ReadOnlyComposable
fun isArabicUi(): Boolean = LocalConfiguration.current.locales[0].language == "ar"
