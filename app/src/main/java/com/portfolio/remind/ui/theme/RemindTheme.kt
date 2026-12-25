package com.portfolio.remind.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.core.view.WindowCompat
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
    val onPrimaryContainer: Color,
    val error: Color,
    val onError: Color,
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
    onPrimaryContainer = Color(0xFF001A5C),
    error = Color(0xFFB91C1C),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
    success = Color(0xFF166534),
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
    onPrimaryContainer = Color(0xFFDDE4FF),
    error = Color(0xFFFF6961),
    onError = Color(0xFF1C0000),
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

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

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
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context.findActivity() ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(activity.window, view)
            controller.isAppearanceLightStatusBars = !useDark
            controller.isAppearanceLightNavigationBars = !useDark
        }
    }

    val m3Scheme = if (useDark) {
        darkColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            primaryContainer = palette.primaryContainer,
            onPrimaryContainer = palette.onPrimaryContainer,
            secondary = palette.primary,
            onSecondary = palette.onPrimary,
            secondaryContainer = palette.primaryContainer,
            onSecondaryContainer = palette.onPrimaryContainer,
            tertiary = palette.success,
            onTertiary = Color(0xFF00210B),
            error = palette.error,
            onError = palette.onError,
            errorContainer = palette.errorContainer,
            onErrorContainer = palette.onErrorContainer,
            background = palette.background,
            onBackground = palette.onSurface,
            surface = palette.surfaceCard,
            onSurface = palette.onSurface,
            surfaceVariant = palette.surfaceLow,
            onSurfaceVariant = palette.onSurfaceVariant,
            outline = Color(0xFF4B5063),
            outlineVariant = palette.outlineVariant,
            surfaceContainerLowest = Color(0xFF000000),
            surfaceContainerLow = palette.surfaceLow,
            surfaceContainer = palette.surfaceCard,
            surfaceContainerHigh = palette.surfaceElevated,
            surfaceContainerHighest = Color(0xFF262936),
        )
    } else {
        lightColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            primaryContainer = palette.primaryContainer,
            onPrimaryContainer = palette.onPrimaryContainer,
            secondary = palette.primary,
            onSecondary = palette.onPrimary,
            secondaryContainer = palette.primaryContainer,
            onSecondaryContainer = palette.onPrimaryContainer,
            tertiary = palette.success,
            onTertiary = Color(0xFFFFFFFF),
            error = palette.error,
            onError = palette.onError,
            errorContainer = palette.errorContainer,
            onErrorContainer = palette.onErrorContainer,
            background = palette.background,
            onBackground = palette.onSurface,
            surface = palette.surfaceCard,
            onSurface = palette.onSurface,
            surfaceVariant = palette.surfaceLow,
            onSurfaceVariant = palette.onSurfaceVariant,
            outline = Color(0xFF7B8296),
            outlineVariant = palette.outlineVariant,
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = palette.surfaceLow,
            surfaceContainer = palette.surfaceCard,
            surfaceContainerHigh = Color(0xFFE9ECF5),
            surfaceContainerHighest = Color(0xFFE1E5F0),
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
