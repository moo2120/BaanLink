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
    val offlineIcon: Color,
    val offlineDot: Color,
    val offlineText: Color,
    val offlineBg: Color,
    val dmPurple: Color,
    val dmBg: Color
)

/**
 * Serene "Warm Linen & Calm Sage" macOS Liquid Glass Light Palette:
 * Soft warm porcelain backdrop with frosted glass surfaces, soothing botanical sage accent,
 * and unmistakable green/blue/muted-rose connection states designed to feel warm & reassuring.
 */
private val LightBaanPalette = BaanPalette(
    isDark = false,
    canvas = Color(0xFFF3F1EC),
    canvasTop = Color(0xFFF9F7F3),
    canvasBottom = Color(0xFFEBEFF2),
    canvasGlow = Color(0x141E7068),
    surface = Color(0xF0FFFFFF),
    surfaceMuted = Color(0xD9E8ECE9),
    glassBar = Color(0xF5FCFBFA),
    glassHighlightTop = Color(0xFFFFFFFF),
    glassBorderBottom = Color(0x1F18222F),
    glassSheenTop = Color(0x55FFFFFF),
    hairline = Color(0x1818222F),
    textPrimary = Color(0xFF18222F),
    textSecondary = Color(0xFF526071),
    textTertiary = Color(0xFF748294),
    tealPrimary = Color(0xFF1E7068),
    tealDark = Color(0xFF15544E),
    tealSoft = Color(0xE6E0F2EE),
    safeGreen = Color(0xFF1E8758),
    safeBg = Color(0xE8E1F4EA),
    sosRed = Color(0xFFD63B3B),
    sosBg = Color(0xEBFCEAEA),
    radioAmber = Color(0xFFC87918),
    radioBg = Color(0xEBFDF2E0),
    radioOnBg = Color(0xFF8C4C0A),
    nostrBlue = Color(0xFF2864C7),
    nostrBg = Color(0xE8E4EEFC),
    offlineIcon = Color(0xFF949DAA),
    offlineDot = Color(0xFFD66B6B),
    offlineText = Color(0xFFB54949),
    offlineBg = Color(0xE8F6EAEA),
    dmPurple = Color(0xFF6B53B5),
    dmBg = Color(0xE8EFEBF9)
)

/**
 * Serene "Calm Twilight Slate & Soft Seafoam" Liquid Glass Dark Palette:
 * Gentle midnight slate with velvety smoked glass and soft seafoam/mint/sky accents
 * (OLED power-friendly while feeling warm, restful, and glare-free at night).
 */
private val DarkBaanPalette = BaanPalette(
    isDark = true,
    canvas = Color(0xFF0E131B),
    canvasTop = Color(0xFF131922),
    canvasBottom = Color(0xFF0A0E14),
    canvasGlow = Color(0x1642B5A6),
    surface = Color(0xE018212D),
    surfaceMuted = Color(0xD4222D3C),
    glassBar = Color(0xED151D28),
    glassHighlightTop = Color(0x36FFFFFF),
    glassBorderBottom = Color(0x14FFFFFF),
    glassSheenTop = Color(0x16FFFFFF),
    hairline = Color(0x20FFFFFF),
    textPrimary = Color(0xFFF1F4F8),
    textSecondary = Color(0xFFA7B3C4),
    textTertiary = Color(0xFF7E8C9F),
    tealPrimary = Color(0xFF47BFA9),
    tealDark = Color(0xFF8CE0D0),
    tealSoft = Color(0xDE163532),
    safeGreen = Color(0xFF3CC283),
    safeBg = Color(0xDE133022),
    sosRed = Color(0xFFEF6464),
    sosBg = Color(0xE0361A1E),
    radioAmber = Color(0xFFEFA94A),
    radioBg = Color(0xE0322614),
    radioOnBg = Color(0xFFFAD08A),
    nostrBlue = Color(0xFF6BA3F7),
    nostrBg = Color(0xDE162844),
    offlineIcon = Color(0xFF667385),
    offlineDot = Color(0xFFE57B7B),
    offlineText = Color(0xFFEA9393),
    offlineBg = Color(0xDE2C1F24),
    dmPurple = Color(0xFFA58CEB),
    dmBg = Color(0xDE271E3E)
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
