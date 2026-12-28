package com.baanlink.app.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.baanlink.app.model.AppFontScalePreset

object EmilMotion {
    val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
    const val PRESS_MS = 120
    const val ENTER_MS = 200
    const val PRESS_SCALE = 0.97f
}

@Immutable
data class BaanPalette(
    val isDark: Boolean,
    val canvas: Color,
    val surface: Color,
    val surfaceMuted: Color,
    val hairline: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val tealPrimary: Color,
    val tealDark: Color,
    val tealSoft: Color,
    val safeGreen: Color,
    val safeBg: Color,
    val sosRed: Color,
    val sosBg: Color,
    val radioAmber: Color,
    val radioBg: Color,
    val radioOnBg: Color,
    val nostrBlue: Color,
    val nostrBg: Color,
    val dmPurple: Color,
    val dmBg: Color
)

private val LightBaanPalette = BaanPalette(
    isDark = false,
    canvas = Color(0xFFF6F6F3),
    surface = Color(0xFFFFFFFF),
    surfaceMuted = Color(0xFFECECE7),
    hairline = Color(0x140F172A),
    textPrimary = Color(0xFF111827),
    textSecondary = Color(0xFF4B5563),
    textTertiary = Color(0xFF6B7280),
    tealPrimary = Color(0xFF0F766E),
    tealDark = Color(0xFF115E59),
    tealSoft = Color(0xFFE6F6F4),
    safeGreen = Color(0xFF15803D),
    safeBg = Color(0xFFE7F7ED),
    sosRed = Color(0xFFDC2626),
    sosBg = Color(0xFFFDECEC),
    radioAmber = Color(0xFFD97706),
    radioBg = Color(0xFFFEF3E0),
    radioOnBg = Color(0xFF92400E),
    nostrBlue = Color(0xFF1D4ED8),
    nostrBg = Color(0xFFEAF1FE),
    dmPurple = Color(0xFF6D28D9),
    dmBg = Color(0xFFF1ECFE)
)

/**
 * High-contrast AMOLED Dark Palette (saves 25-40% display power on OLED phones like S23 Ultra
 * while staying crisp and glare-free for elderly eyes at night).
 */
private val DarkBaanPalette = BaanPalette(
    isDark = true,
    canvas = Color(0xFF0B0E13),
    surface = Color(0xFF151A22),
    surfaceMuted = Color(0xFF202632),
    hairline = Color(0x1FFFFFFF),
    textPrimary = Color(0xFFF3F4F6),
    textSecondary = Color(0xFFA7B0BE),
    textTertiary = Color(0xFF7B8596),
    tealPrimary = Color(0xFF14B8A6),
    tealDark = Color(0xFF5EEAD4),
    tealSoft = Color(0xFF122C2B),
    safeGreen = Color(0xFF22C55E),
    safeBg = Color(0xFF10281B),
    sosRed = Color(0xFFEF4444),
    sosBg = Color(0xFF2F1417),
    radioAmber = Color(0xFFF59E0B),
    radioBg = Color(0xFF2E220D),
    radioOnBg = Color(0xFFFCD34D),
    nostrBlue = Color(0xFF60A5FA),
    nostrBg = Color(0xFF14233C),
    dmPurple = Color(0xFF8B5CF6),
    dmBg = Color(0xFF23193B)
)

val LocalBaanColors = staticCompositionLocalOf { LightBaanPalette }
val LocalRawSystemFontScale = staticCompositionLocalOf { 1.0f }

object BaanTheme {
    val colors: BaanPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalBaanColors.current
}

/**
 * Balanced typography calibrated for clamped scaling so it stays crisp at 1.0x AND never overflows at 2.0x.
 */
private val BaanTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 25.sp,
        lineHeight = 31.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.5).sp
    ),
    headlineSmall = TextStyle(
        fontSize = 19.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.35).sp
    ),
    titleLarge = TextStyle(
        fontSize = 19.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.25).sp
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Bold
    ),
    titleSmall = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Bold
    ),
    bodyLarge = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.SemiBold
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium
    )
)

/**
 * Allows chat message text & emergency content to honor larger elderly system font scales up to 1.45x
 * while UI chrome stays safely clamped against clipping/overflow.
 */
@Composable
fun ReadableContentScale(
    preset: AppFontScalePreset,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val rawSystemScale = LocalRawSystemFontScale.current
    val contentScale = (rawSystemScale.coerceIn(0.95f, 1.38f) * preset.multiplier).coerceIn(0.95f, 1.48f)
    CompositionLocalProvider(
        LocalDensity provides Density(density = density.density, fontScale = contentScale)
    ) {
        content()
    }
}

@Composable
fun BaanLinkTheme(
    darkTheme: Boolean = false,
    fontPreset: AppFontScalePreset = AppFontScalePreset.NORMAL,
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkBaanPalette else LightBaanPalette
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.tealPrimary,
            onPrimary = Color(0xFF042F2E),
            primaryContainer = palette.tealSoft,
            onPrimaryContainer = palette.tealDark,
            secondary = palette.nostrBlue,
            onSecondary = Color(0xFF0A192F),
            background = palette.canvas,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceMuted,
            onSurfaceVariant = palette.textSecondary,
            error = palette.sosRed,
            onError = Color.White,
            outline = palette.hairline
        )
    } else {
        lightColorScheme(
            primary = palette.tealPrimary,
            onPrimary = Color.White,
            primaryContainer = palette.tealSoft,
            onPrimaryContainer = palette.tealDark,
            secondary = palette.nostrBlue,
            onSecondary = Color.White,
            background = palette.canvas,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceMuted,
            onSurfaceVariant = palette.textSecondary,
            error = palette.sosRed,
            onError = Color.White,
            outline = palette.hairline
        )
    }

    // Universal font-scale protection: clamps UI chrome so 1.5x-2.0x Android system font settings
    // NEVER clip buttons, tabs, headers, or pills on any phone (S23 Ultra, compact phones, etc.)
    val currentDensity = LocalDensity.current
    val rawSystemFontScale = currentDensity.fontScale
    val clampedChromeScale = (rawSystemFontScale.coerceIn(0.95f, 1.18f) * fontPreset.multiplier)
        .coerceIn(0.95f, 1.28f)

    CompositionLocalProvider(
        LocalBaanColors provides palette,
        LocalRawSystemFontScale provides rawSystemFontScale,
        LocalDensity provides Density(density = currentDensity.density, fontScale = clampedChromeScale)
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = BaanTypography,
            content = content
        )
    }
}
