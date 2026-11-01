package com.arabicuniversal.tvapp.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

val Ink = Color(0xFF0A0A0F)
val Panel = Color(0xFF15151D)
val PanelHigh = Color(0xFF22222E)
val Gold = Color(0xFFF0B43C)
val Teal = Color(0xFF2EC4B6)
val LiveRed = Color(0xFFE5383B)
val TextHigh = Color(0xFFF2F2F5)
val TextMid = Color(0xFFA8A8B6)

@Composable
fun TvTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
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
            inverseSurface = TextHigh,
            inverseOnSurface = Ink,
        ),
        content = content,
    )
}

@Composable
@ReadOnlyComposable
fun isArabicUi(): Boolean = LocalConfiguration.current.locales[0].language == "ar"
