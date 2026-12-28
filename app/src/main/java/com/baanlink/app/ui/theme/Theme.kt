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
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.baanlink.app.R
import com.baanlink.app.model.AppFontScalePreset

object EmilMotion {
    val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
    const val PRESS_MS = 120
    const val ENTER_MS = 200
    const val PRESS_SCALE = 0.97f
}

/**
 * Bundled OFL IBM Plex Sans Thai (Thai + Latin + numerals) so typography looks 100% consistent
 * and senior-legible across Samsung, HONOR, Xiaomi, OPPO, Vivo, and Pixel — completely offline.
 */
val BaanFontFamily = FontFamily(
    Font(R.font.ibm_plex_sans_thai_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_sans_thai_medium, FontWeight.Medium),
    Font(R.font.ibm_plex_sans_thai_semibold, FontWeight.SemiBold),
    Font(R.font.ibm_plex_sans_thai_bold, FontWeight.Bold),
    Font(R.font.ibm_plex_sans_thai_bold, FontWeight.ExtraBold)
)

@Immutable
data class BaanPalette(
    val isDark: Boolean,
    val canvas: Color,
    val canvasTop: Color,
    val canvasBottom: Color,
    val canvasGlow: Color,
    val surface: Color,
    val surfaceMuted: Color,
    val glassBar: Color,
    val glassHighlightTop: Color,
    val glassBorderBottom: Color,
    val glassSheenTop: Color,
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

/**
 * Calm macOS Liquid Glass Light Palette:
 * Luminous frosted porcelain surfaces with crisp specular rims and WCAG AAA ink contrast
 * designed for effortless elderly legibility (warm, clear, zero sci-fi glare).
 */
private val LightBaanPalette = BaanPalette(
    isDark = false,
    canvas = Color(0xFFEFF3F8),
    canvasTop = Color(0xFFF7FAFD),
    canvasBottom = Color(0xFFE7EEF6),
    canvasGlow = Color(0x160A7E74),
    surface = Color(0xEBFFFFFF),
    surfaceMuted = Color(0xCCE5ECF5),
    glassBar = Color(0xF2FAFDFE),
    glassHighlightTop = Color(0xFFFFFFFF),
    glassBorderBottom = Color(0x220F172A),
    glassSheenTop = Color(0x52FFFFFF),
    hairline = Color(0x1A0F172A),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    textTertiary = Color(0xFF64748B),
    tealPrimary = Color(0xFF0A7E74),
    tealDark = Color(0xFF0E5E58),
    tealSoft = Color(0xE0DFF4F1),
    safeGreen = Color(0xFF15803D),
    safeBg = Color(0xE5E3F6EA),
    sosRed = Color(0xFFDC2626),
    sosBg = Color(0xEBFCE8E8),
    radioAmber = Color(0xFFD97706),
    radioBg = Color(0xEBFEF2DB),
    radioOnBg = Color(0xFF92400E),
    nostrBlue = Color(0xFF1D4ED8),
    nostrBg = Color(0xE5E6EFFD),
    dmPurple = Color(0xFF6D28D9),
    dmBg = Color(0xE8EFE9FD)
)

/**
 * High-contrast Smoked Liquid Glass AMOLED Dark Palette:
 * Deep obsidian-slate backdrop with subtle frosted glass sheen and crisp high-contrast ink
 * (saves display power on OLED phones while staying gentle on elderly eyes at night).
 */
private val DarkBaanPalette = BaanPalette(
    isDark = true,
    canvas = Color(0xFF0A0E14),
    canvasTop = Color(0xFF111824),
    canvasBottom = Color(0xFF070A0F),
    canvasGlow = Color(0x1814B8A6),
    surface = Color(0xDB161D28),
    surfaceMuted = Color(0xCC212A39),
    glassBar = Color(0xEB131A24),
    glassHighlightTop = Color(0x3DFFFFFF),
    glassBorderBottom = Color(0x14FFFFFF),
    glassSheenTop = Color(0x18FFFFFF),
    hairline = Color(0x22FFFFFF),
    textPrimary = Color(0xFFF4F7FB),
    textSecondary = Color(0xFFA9B4C4),
    textTertiary = Color(0xFF7D889A),
    tealPrimary = Color(0xFF2DD4BF),
    tealDark = Color(0xFF5EEAD4),
    tealSoft = Color(0xD911302E),
    safeGreen = Color(0xFF22C55E),
    safeBg = Color(0xD9102A1C),
    sosRed = Color(0xFFF87171),
    sosBg = Color(0xE0341519),
    radioAmber = Color(0xFFF59E0B),
    radioBg = Color(0xE031230D),
    radioOnBg = Color(0xFFFCD34D),
    nostrBlue = Color(0xFF60A5FA),
    nostrBg = Color(0xD9142540),
    dmPurple = Color(0xFFA78BFA),
    dmBg = Color(0xD9251A3E)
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
 * Balanced IBM Plex Sans Thai typography with generous Thai tone-mark line heights,
 * calibrated for clamped scaling so it stays crisp at 1.0x AND never overflows at 2.0x.
 */
private val BaanTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = BaanFontFamily,
        fontSize = 34.sp,
        lineHeight = 42.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp
    ),
    headlineLarge = TextStyle(
        fontFamily = BaanFontFamily,
        fontSize = 26.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = BaanFontFamily,
        fontSize = 22.sp,
        lineHeight = 29.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = BaanFontFamily,
        fontSize = 19.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.25).sp
    ),
    titleLarge = TextStyle(
        fontFamily = BaanFontFamily,
        fontSize = 19.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = BaanFontFamily,
        fontSize = 16.sp,
        lineHeight = 23.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleSmall = TextStyle(
        fontFamily = BaanFontFamily,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyLarge = TextStyle(
        fontFamily = BaanFontFamily,
        fontSize = 16.sp,
        lineHeight = 23.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontFamily = BaanFontFamily,
        fontSize = 14.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = TextStyle(
        fontFamily = BaanFontFamily,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontFamily = BaanFontFamily,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold
    ),
    labelMedium = TextStyle(
        fontFamily = BaanFontFamily,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.SemiBold
    ),
    labelSmall = TextStyle(
        fontFamily = BaanFontFamily,
        fontSize = 11.sp,
        lineHeight = 16.sp,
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
