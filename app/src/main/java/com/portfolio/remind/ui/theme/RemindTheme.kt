package com.portfolio.remind.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.core.view.WindowCompat
import com.portfolio.remind.model.ThemeMode

@Immutable
data class RemindColors(
    val resolvedTheme: ThemeMode,
    val isDark: Boolean,
    val background: Color,
    val backgroundGradientTop: Color,
    val backgroundGradientBottom: Color,
    val ambientGlowPrimary: Color,
    val ambientGlowSecondary: Color,
    val surfaceLow: Color,
    val surfaceCard: Color,
    val surfaceElevated: Color,
    val specularHighlight: Color,
    val outlineVariant: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val accentGlow: Color,
    val ctaPillBackground: Color,
    val ctaPillContent: Color,
    val ctaPillGradientEnd: Color,
    val error: Color,
    val onError: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
)

private val DunelightColors = RemindColors(
    resolvedTheme = ThemeMode.DUNELIGHT,
    isDark = true,
    background = Color(0xFF000000),
    backgroundGradientTop = Color(0xFF000000),
    backgroundGradientBottom = Color(0xFF0A0614),
    ambientGlowPrimary = Color(0xFFD946EF),
    ambientGlowSecondary = Color(0xFF7C3AED),
    surfaceLow = Color(0xFF0C0C11),
    surfaceCard = Color(0xFF14141B),
    surfaceElevated = Color(0xFF1D1D27),
    specularHighlight = Color.White.copy(alpha = 0.16f),
    outlineVariant = Color(0xFF2B2B3A),
    primary = Color(0xFFE8B4FF),
    onPrimary = Color(0xFF1A0826),
    primaryContainer = Color(0xFF2A163D),
    onPrimaryContainer = Color(0xFFF5E1FF),
    accentGlow = Color(0xFFF472B6),
    ctaPillBackground = Color(0xFFFFFFFF),
    ctaPillContent = Color(0xFF111116),
    ctaPillGradientEnd = Color(0xFFF3E8FF),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF240000),
    errorContainer = Color(0xFF3B0E12),
    onErrorContainer = Color(0xFFFFD2D2),
    success = Color(0xFF4ADE80),
    successContainer = Color(0xFF0C2E1B),
    warning = Color(0xFFFBBF24),
    warningContainer = Color(0xFF382807),
    onSurface = Color(0xFFFAFAFC),
    onSurfaceVariant = Color(0xFF9E9EB0),
)

private val DriftColors = RemindColors(
    resolvedTheme = ThemeMode.DRIFT,
    isDark = true,
    background = Color(0xFF16130E),
    backgroundGradientTop = Color(0xFF181510),
    backgroundGradientBottom = Color(0xFF292318),
    ambientGlowPrimary = Color(0xFFE89D6B),
    ambientGlowSecondary = Color(0xFF9A8752),
    surfaceLow = Color(0xFF1F1B14),
    surfaceCard = Color(0xFF272219),
    surfaceElevated = Color(0xFF332C20),
    specularHighlight = Color(0xFFFFF4E0).copy(alpha = 0.15f),
    outlineVariant = Color(0xFF3E3628),
    primary = Color(0xFFF2B880),
    onPrimary = Color(0xFF241709),
    primaryContainer = Color(0xFF3E2E1D),
    onPrimaryContainer = Color(0xFFFDE5CC),
    accentGlow = Color(0xFFE07A5F),
    ctaPillBackground = Color(0xFFFAF5EC),
    ctaPillContent = Color(0xFF1C1710),
    ctaPillGradientEnd = Color(0xFFF4E8D6),
    error = Color(0xFFF87171),
    onError = Color(0xFF290A0A),
    errorContainer = Color(0xFF3E1818),
    onErrorContainer = Color(0xFFFECACA),
    success = Color(0xFF86CFA0),
    successContainer = Color(0xFF163022),
    warning = Color(0xFFF5C26B),
    warningContainer = Color(0xFF3B2D14),
    onSurface = Color(0xFFF8F4EC),
    onSurfaceVariant = Color(0xFFB8AE9D),
)

private val HavenColors = RemindColors(
    resolvedTheme = ThemeMode.HAVEN,
    isDark = true,
    background = Color(0xFF131817),
    backgroundGradientTop = Color(0xFF171E1C),
    backgroundGradientBottom = Color(0xFF222B27),
    ambientGlowPrimary = Color(0xFF7EE8D0),
    ambientGlowSecondary = Color(0xFFD9F99D),
    surfaceLow = Color(0xFF1B2320),
    surfaceCard = Color(0xFF232D29),
    surfaceElevated = Color(0xFF2D3934),
    specularHighlight = Color.White.copy(alpha = 0.24f),
    outlineVariant = Color(0xFF36453F),
    primary = Color(0xFF7EE8D0),
    onPrimary = Color(0xFF06241E),
    primaryContainer = Color(0xFF173A32),
    onPrimaryContainer = Color(0xFFD6FCF2),
    accentGlow = Color(0xFF3CC4B4),
    ctaPillBackground = Color(0xFFD9F99D),
    ctaPillContent = Color(0xFF0E1F18),
    ctaPillGradientEnd = Color(0xFF7EE8D0),
    error = Color(0xFFFF7A7A),
    onError = Color(0xFF2B0808),
    errorContainer = Color(0xFF3F1619),
    onErrorContainer = Color(0xFFFFD4D4),
    success = Color(0xFF7EE8D0),
    successContainer = Color(0xFF12362E),
    warning = Color(0xFFFDE047),
    warningContainer = Color(0xFF363110),
    onSurface = Color(0xFFF3F8F6),
    onSurfaceVariant = Color(0xFFA7B7B1),
)

private val NexarColors = RemindColors(
    resolvedTheme = ThemeMode.NEXAR,
    isDark = false,
    background = Color(0xFFEEF4FB),
    backgroundGradientTop = Color(0xFFE4EFFC),
    backgroundGradientBottom = Color(0xFFF8FAFE),
    ambientGlowPrimary = Color(0xFF60A5FA),
    ambientGlowSecondary = Color(0xFFFCD34D),
    surfaceLow = Color(0xFFE3ECF8),
    surfaceCard = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFFFFFFF),
    specularHighlight = Color.White.copy(alpha = 0.92f),
    outlineVariant = Color(0xFFCBD7EA),
    primary = Color(0xFF1D4ED8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    accentGlow = Color(0xFF3B82F6),
    ctaPillBackground = Color(0xFF111318),
    ctaPillContent = Color(0xFFFFFFFF),
    ctaPillGradientEnd = Color(0xFF1F2430),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
    success = Color(0xFF15803D),
    successContainer = Color(0xFFDCFCE7),
    warning = Color(0xFFB45309),
    warningContainer = Color(0xFFFEF3C7),
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF475569),
)

private val NexarAlarmNightColors = RemindColors(
    resolvedTheme = ThemeMode.NEXAR,
    isDark = true,
    background = Color(0xFF070B14),
    backgroundGradientTop = Color(0xFF091022),
    backgroundGradientBottom = Color(0xFF04060B),
    ambientGlowPrimary = Color(0xFF3B82F6),
    ambientGlowSecondary = Color(0xFF38BDF8),
    surfaceLow = Color(0xFF0C1322),
    surfaceCard = Color(0xFF11192C),
    surfaceElevated = Color(0xFF19243D),
    specularHighlight = Color.White.copy(alpha = 0.18f),
    outlineVariant = Color(0xFF263554),
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF071A38),
    primaryContainer = Color(0xFF172D54),
    onPrimaryContainer = Color(0xFFDBEAFE),
    accentGlow = Color(0xFF38BDF8),
    ctaPillBackground = Color(0xFFFFFFFF),
    ctaPillContent = Color(0xFF0B1120),
    ctaPillGradientEnd = Color(0xFFE0ECFF),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF240000),
    errorContainer = Color(0xFF3B0E12),
    onErrorContainer = Color(0xFFFFD2D2),
    success = Color(0xFF4ADE80),
    successContainer = Color(0xFF0C2E1B),
    warning = Color(0xFFFBBF24),
    warningContainer = Color(0xFF382807),
    onSurface = Color(0xFFF8FAFC),
    onSurfaceVariant = Color(0xFF94A3B8),
)

fun paletteFor(
    themeMode: ThemeMode,
    systemDark: Boolean,
    forceDarkForAlarm: Boolean = false,
): RemindColors {
    val resolved = when (themeMode) {
        ThemeMode.SYSTEM_ADAPTIVE -> if (systemDark) ThemeMode.DUNELIGHT else ThemeMode.NEXAR
        else -> themeMode
    }
    return when (resolved) {
        ThemeMode.DUNELIGHT -> DunelightColors
        ThemeMode.DRIFT -> DriftColors
        ThemeMode.HAVEN -> HavenColors
        ThemeMode.NEXAR -> if (forceDarkForAlarm) NexarAlarmNightColors else NexarColors
        ThemeMode.SYSTEM_ADAPTIVE -> if (systemDark) DunelightColors else NexarColors
    }
}

val LocalRemindColors = staticCompositionLocalOf { DunelightColors }

fun TextStyle.tabularNums(): TextStyle = copy(fontFeatureSettings = "tnum")

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun RemindTheme(
    themeMode: ThemeMode,
    forceDarkForAlarm: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val target = paletteFor(
        themeMode = themeMode,
        systemDark = systemDark,
        forceDarkForAlarm = forceDarkForAlarm,
    )

    val animSpec = tween<Color>(durationMillis = 340, easing = FastOutSlowInEasing)
    val bg by animateColorAsState(target.background, animSpec, label = "themeBg")
    val bgTop by animateColorAsState(target.backgroundGradientTop, animSpec, label = "themeBgTop")
    val bgBottom by animateColorAsState(target.backgroundGradientBottom, animSpec, label = "themeBgBottom")
    val glowPrimary by animateColorAsState(target.ambientGlowPrimary, animSpec, label = "themeGlow1")
    val glowSecondary by animateColorAsState(target.ambientGlowSecondary, animSpec, label = "themeGlow2")
    val surfaceLow by animateColorAsState(target.surfaceLow, animSpec, label = "themeSurfaceLow")
    val surfaceCard by animateColorAsState(target.surfaceCard, animSpec, label = "themeSurfaceCard")
    val surfaceElevated by animateColorAsState(target.surfaceElevated, animSpec, label = "themeSurfaceElevated")
    val primary by animateColorAsState(target.primary, animSpec, label = "themePrimary")
    val primaryContainer by animateColorAsState(target.primaryContainer, animSpec, label = "themePrimaryContainer")
    val accentGlow by animateColorAsState(target.accentGlow, animSpec, label = "themeAccentGlow")
    val ctaBg by animateColorAsState(target.ctaPillBackground, animSpec, label = "themeCtaBg")
    val ctaContent by animateColorAsState(target.ctaPillContent, animSpec, label = "themeCtaContent")
    val ctaGradEnd by animateColorAsState(target.ctaPillGradientEnd, animSpec, label = "themeCtaEnd")
    val onSurface by animateColorAsState(target.onSurface, animSpec, label = "themeOnSurface")
    val onSurfaceVariant by animateColorAsState(target.onSurfaceVariant, animSpec, label = "themeOnSurfaceVariant")
    val outlineVariant by animateColorAsState(target.outlineVariant, animSpec, label = "themeOutline")
    val specular by animateColorAsState(target.specularHighlight, animSpec, label = "themeSpecular")

    val palette = target.copy(
        background = bg,
        backgroundGradientTop = bgTop,
        backgroundGradientBottom = bgBottom,
        ambientGlowPrimary = glowPrimary,
        ambientGlowSecondary = glowSecondary,
        surfaceLow = surfaceLow,
        surfaceCard = surfaceCard,
        surfaceElevated = surfaceElevated,
        primary = primary,
        primaryContainer = primaryContainer,
        accentGlow = accentGlow,
        ctaPillBackground = ctaBg,
        ctaPillContent = ctaContent,
        ctaPillGradientEnd = ctaGradEnd,
        onSurface = onSurface,
        onSurfaceVariant = onSurfaceVariant,
        outlineVariant = outlineVariant,
        specularHighlight = specular,
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context.findActivity() ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(activity.window, view)
            controller.isAppearanceLightStatusBars = !target.isDark
            controller.isAppearanceLightNavigationBars = !target.isDark
        }
    }

    val m3Scheme = if (target.isDark) {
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
            outline = palette.onSurfaceVariant.copy(alpha = 0.55f),
            outlineVariant = palette.outlineVariant,
            surfaceContainerLowest = palette.background,
            surfaceContainerLow = palette.surfaceLow,
            surfaceContainer = palette.surfaceCard,
            surfaceContainerHigh = palette.surfaceElevated,
            surfaceContainerHighest = palette.surfaceElevated,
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
            outline = palette.onSurfaceVariant.copy(alpha = 0.55f),
            outlineVariant = palette.outlineVariant,
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = palette.surfaceLow,
            surfaceContainer = palette.surfaceCard,
            surfaceContainerHigh = palette.surfaceLow,
            surfaceContainerHighest = palette.outlineVariant.copy(alpha = 0.55f),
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
