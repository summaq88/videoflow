package com.videoflow.pro.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.videoflow.pro.data.Accent
import com.videoflow.pro.data.ThemeMode

val Purple = Color(0xFF7C3AED)
val ElectricBlue = Color(0xFF2563EB)
val Turquoise = Color(0xFF14B8A6)
val Pink = Color(0xFFEC4899)

data class Brand(val primary: Color, val gradient: List<Color>) {
    val brush get() = Brush.linearGradient(gradient)
    val hBrush get() = Brush.horizontalGradient(gradient)
}

fun brandFor(a: Accent) = when (a) {
    Accent.PURPLE -> Brand(Purple, listOf(Purple, ElectricBlue, Turquoise))
    Accent.BLUE -> Brand(ElectricBlue, listOf(ElectricBlue, Color(0xFF06B6D4), Turquoise))
    Accent.TURQUOISE -> Brand(Color(0xFF0D9488), listOf(Turquoise, Color(0xFF0EA5E9), ElectricBlue))
    Accent.PINK -> Brand(Pink, listOf(Pink, Purple, ElectricBlue))
}

val LocalBrand = staticCompositionLocalOf { brandFor(Accent.PURPLE) }

private val type = Typography(
    headlineLarge = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 34.sp),
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
)

private val shapes = Shapes(
    small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun VideoFlowTheme(mode: ThemeMode, accent: Accent, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.DARK -> true; ThemeMode.LIGHT -> false; ThemeMode.SYSTEM -> isSystemInDarkTheme() }
    val brand = brandFor(accent)
    val scheme = if (dark) darkColorScheme(
        primary = brand.gradient[0].copy(alpha = 1f).let { if (accent == Accent.PURPLE) Color(0xFFA78BFA) else it },
        onPrimary = Color.White, secondary = Turquoise, tertiary = ElectricBlue,
        background = Color(0xFF0B0B1A), surface = Color(0xFF12122A), surfaceVariant = Color(0xFF1D1D3A),
        surfaceContainer = Color(0xFF16163A), surfaceContainerHigh = Color(0xFF1C1C40), surfaceContainerLow = Color(0xFF111127),
        onBackground = Color(0xFFEDEBFF), onSurface = Color(0xFFEDEBFF), onSurfaceVariant = Color(0xFFB4B2D6),
        outline = Color(0xFF3A3A66), outlineVariant = Color(0xFF2A2A50), error = Color(0xFFFF6B81),
    ) else lightColorScheme(
        primary = brand.primary, onPrimary = Color.White, secondary = Color(0xFF0D9488), tertiary = ElectricBlue,
        background = Color(0xFFF7F6FF), surface = Color.White, surfaceVariant = Color(0xFFEFEDFB),
        surfaceContainer = Color(0xFFF2F0FD), surfaceContainerHigh = Color(0xFFEBE8FA), surfaceContainerLow = Color(0xFFFAF9FF),
        onBackground = Color(0xFF15132B), onSurface = Color(0xFF15132B), onSurfaceVariant = Color(0xFF5D5A7A),
        outline = Color(0xFFD5D2EA), outlineVariant = Color(0xFFE6E3F5), error = Color(0xFFD92D4B),
    )
    CompositionLocalProvider(LocalBrand provides brand) {
        MaterialTheme(colorScheme = scheme, typography = type, shapes = shapes, content = content)
    }
}
