package com.portfolio.remind.ui.theme

import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import com.portfolio.remind.model.ThemeMode

@Immutable
data class RemindColors(
    val isDark: Boolean,
    val background: Color,
    val surfaceLow: Color,
    val surfaceCard: Color,
    val surfaceElevated: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val error: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val success: Color,
    val successContainer: Color,
    val outlineVariant: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
)

private val LightRemindColors = RemindColors(
    isDark = false,
    background = Color(0xFFF7F8FC),
    surfaceLow = Color(0xFFEFF1F8),
    surfaceCard = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFFFFFFF),
    primary = Color(0xFF0037B0),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE4EAFF),
    error = Color(0xFFDC2626),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
    success = Color(0xFF15803D),
    successContainer = Color(0xFFDCFCE7),
    outlineVariant = Color(0xFFC9CDDC),
    onSurface = Color(0xFF111827),
    onSurfaceVariant = Color(0xFF4B5563),
)

private val DarkRemindColors = RemindColors(
    isDark = true,
    background = Color(0xFF000000),
    surfaceLow = Color(0xFF0D0E12),
    surfaceCard = Color(0xFF16171E),
    surfaceElevated = Color(0xFF1E202A),
    primary = Color(0xFFB7C4FF),
    onPrimary = Color(0xFF00216E),
    primaryContainer = Color(0xFF182A5E),
    error = Color(0xFFFF453A),
    errorContainer = Color(0xFF3B0A0A),
    onErrorContainer = Color(0xFFFFB4AB),
    success = Color(0xFF4ADE80),
    successContainer = Color(0xFF0B2E19),
    outlineVariant = Color(0xFF2C2E3A),
    onSurface = Color(0xFFF8FAFC),
    onSurfaceVariant = Color(0xFF9CA3AF),
)

val LocalRemindColors = staticCompositionLocalOf { LightRemindColors }

object RemindMotion {
    fun pressScaleSpring() = spring<Float>(dampingRatio = 0.46f, stiffness = 380f)
    fun sheetOffsetSpring() = spring<IntOffset>(dampingRatio = 1.0f, stiffness = 700f)
    fun fadeSpring() = spring<Float>(dampingRatio = 1.0f, stiffness = 600f)
}

fun TextStyle.tabularNums(): TextStyle = copy(fontFeatureSettings = "tnum")

@Composable
fun RemindTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit,
) {
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM_ADAPTIVE -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.OLED_DARK -> true
    }
    val palette = if (useDark) DarkRemindColors else LightRemindColors
    val m3Scheme = if (useDark) {
        darkColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            primaryContainer = palette.primaryContainer,
            background = palette.background,
            surface = palette.surfaceCard,
            surfaceVariant = palette.surfaceLow,
            onSurface = palette.onSurface,
            onSurfaceVariant = palette.onSurfaceVariant,
            error = palette.error,
            errorContainer = palette.errorContainer,
            onErrorContainer = palette.onErrorContainer,
            outlineVariant = palette.outlineVariant,
        )
    } else {
        lightColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            primaryContainer = palette.primaryContainer,
            background = palette.background,
            surface = palette.surfaceCard,
            surfaceVariant = palette.surfaceLow,
            onSurface = palette.onSurface,
            onSurfaceVariant = palette.onSurfaceVariant,
            error = palette.error,
            errorContainer = palette.errorContainer,
            onErrorContainer = palette.onErrorContainer,
            outlineVariant = palette.outlineVariant,
        )
    }

    CompositionLocalProvider(LocalRemindColors provides palette) {
        MaterialTheme(
            colorScheme = m3Scheme,
            content = content,
        )
    }
}

@Composable
fun remindColors(): RemindColors = LocalRemindColors.current
