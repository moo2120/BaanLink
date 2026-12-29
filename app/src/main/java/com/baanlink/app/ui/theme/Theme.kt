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
import com.baanlink.app.model.AppFontFamilyPreset
import com.baanlink.app.model.AppFontScalePreset

object EmilMotion {
    val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
    const val PRESS_MS = 120
    const val ENTER_MS = 200
    const val PRESS_SCALE = 0.97f
}

/**
 * Bundled OFL Thai + Latin font families so typography looks 100% consistent and senior-legible
 * across Samsung, HONOR, Xiaomi, OPPO, Vivo, and Pixel — completely offline.
 */
private fun twoWeightFamily(regularRes: Int, boldRes: Int): FontFamily = FontFamily(
    Font(regularRes, FontWeight.Normal),
    Font(regularRes, FontWeight.Medium),
    Font(boldRes, FontWeight.SemiBold),
    Font(boldRes, FontWeight.Bold),
    Font(boldRes, FontWeight.ExtraBold)
)

val SarabunFontFamily = twoWeightFamily(R.font.sarabun_regular, R.font.sarabun_bold)
val NotoSansThaiFontFamily = twoWeightFamily(R.font.noto_sans_thai_regular, R.font.noto_sans_thai_bold)
val MaliFontFamily = twoWeightFamily(R.font.mali_regular, R.font.mali_bold)
val KohoFontFamily = twoWeightFamily(R.font.koho_regular, R.font.koho_bold)
val MaitreeFontFamily = twoWeightFamily(R.font.maitree_regular, R.font.maitree_bold)
val ItimFontFamily = twoWeightFamily(R.font.itim_regular, R.font.itim_regular)
val KanitFontFamily = twoWeightFamily(R.font.kanit_regular, R.font.kanit_bold)
val BaiJamjureeFontFamily = twoWeightFamily(R.font.bai_jamjuree_regular, R.font.bai_jamjuree_bold)
val K2dFontFamily = twoWeightFamily(R.font.k2d_regular, R.font.k2d_bold)

fun resolveBaanFontFamily(preset: AppFontFamilyPreset): FontFamily = when (preset) {
    AppFontFamilyPreset.SARABUN -> SarabunFontFamily
    AppFontFamilyPreset.NOTO_SANS_THAI -> NotoSansThaiFontFamily
    AppFontFamilyPreset.MALI -> MaliFontFamily
    AppFontFamilyPreset.KOHO -> KohoFontFamily
    AppFontFamilyPreset.MAITREE -> MaitreeFontFamily
    AppFontFamilyPreset.ITIM -> ItimFontFamily
    AppFontFamilyPreset.KANIT -> KanitFontFamily
    AppFontFamilyPreset.BAI_JAMJUREE -> BaiJamjureeFontFamily
    AppFontFamilyPreset.K2D -> K2dFontFamily
}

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
 * Light Mode — "Sunlit Porcelain & Trustworthy Royal Sapphire":
 * Bright, airy warm-ivory daytime atmosphere with crisp Royal Sapphire primary accent,
 * Botanical Emerald for Nearby, Ocean Cyan for Internet, Marigold for Radio, and Signal Crimson for SOS.
 * Every status color is distinct, meaningful, and effortlessly legible in daylight.
 */
private val LightBaanPalette = BaanPalette(
    isDark = false,
    canvas = Color(0xFFF4F6F9),
    canvasTop = Color(0xFFFCFBF8),
    canvasBottom = Color(0xFFEAF0F6),
    canvasGlow = Color(0x141E54B7),
    surface = Color(0xF2FFFFFF),
    surfaceMuted = Color(0xDCE7EDF5),
    glassBar = Color(0xF5FDFDFE),
    glassHighlightTop = Color(0xFFFFFFFF),
    glassBorderBottom = Color(0x1F111827),
    glassSheenTop = Color(0x58FFFFFF),
    hairline = Color(0x18111827),
    textPrimary = Color(0xFF111827),
    textSecondary = Color(0xFF4B5563),
    textTertiary = Color(0xFF6B7280),
    tealPrimary = Color(0xFF1E54B7),
    tealDark = Color(0xFF163D87),
    tealSoft = Color(0xE8E4EEFC),
    safeGreen = Color(0xFF15803D),
    safeBg = Color(0xE8E2F5EA),
    sosRed = Color(0xFFDC2626),
    sosBg = Color(0xEBFDECEC),
    radioAmber = Color(0xFFD97706),
    radioBg = Color(0xEBFEF3DF),
    radioOnBg = Color(0xFF92400E),
    nostrBlue = Color(0xFF0E7490),
    nostrBg = Color(0xE8E0F4F8),
    offlineIcon = Color(0xFF8D96A5),
    offlineDot = Color(0xFFC94B5E),
    offlineText = Color(0xFFB53E52),
    offlineBg = Color(0xE8F9ECEF),
    dmPurple = Color(0xFF6D28D9),
    dmBg = Color(0xE8EFEAFE)
)

/**
 * Dark Mode — "Warm Midnight Graphite & Serene Luminous Jade":
 * Purposefully distinct night-time atmosphere: warm charcoal-graphite canvas (zero cold blue cast),
 * restorative Deep Jade primary accent, Mint for Nearby, Periwinkle Sky for Internet,
 * Warm Lantern Gold for Radio, and Soft Coral-Red for SOS — restful for eyes before sleep & OLED-friendly.
 */
private val DarkBaanPalette = BaanPalette(
    isDark = true,
    canvas = Color(0xFF101116),
    canvasTop = Color(0xFF16171E),
    canvasBottom = Color(0xFF0B0C10),
    canvasGlow = Color(0x181B8572),
    surface = Color(0xE61C1E26),
    surfaceMuted = Color(0xD9272A34),
    glassBar = Color(0xF0171920),
    glassHighlightTop = Color(0x38FFFDF7),
    glassBorderBottom = Color(0x14FFFFFF),
    glassSheenTop = Color(0x16FFFDF7),
    hairline = Color(0x22FFFFFF),
    textPrimary = Color(0xFFF3F4F6),
    textSecondary = Color(0xFFA8AFB9),
    textTertiary = Color(0xFF7D8592),
    tealPrimary = Color(0xFF1B8572),
    tealDark = Color(0xFF7FE3CE),
    tealSoft = Color(0xDE14322C),
    safeGreen = Color(0xFF34D399),
    safeBg = Color(0xDE132F23),
    sosRed = Color(0xFFF26464),
    sosBg = Color(0xE0381A1E),
    radioAmber = Color(0xFFE5A038),
    radioBg = Color(0xE0332512),
    radioOnBg = Color(0xFFFCD28A),
    nostrBlue = Color(0xFF6AA8FF),
    nostrBg = Color(0xDE152642),
    offlineIcon = Color(0xFF5D6472),
    offlineDot = Color(0xFFEF7B7B),
    offlineText = Color(0xFFF29999),
    offlineBg = Color(0xDE2D1E22),
    dmPurple = Color(0xFF9B7BEA),
    dmBg = Color(0xDE261E3D)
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
 * Builds balanced Thai typography with generous Thai tone-mark line heights for the chosen bundled font.
 */
private fun baanTypographyFor(fontFamily: FontFamily): Typography = Typography(
    displayLarge = TextStyle(
        fontFamily = fontFamily,
        fontSize = 34.sp,
        lineHeight = 42.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp
    ),
    headlineLarge = TextStyle(
        fontFamily = fontFamily,
        fontSize = 26.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = fontFamily,
        fontSize = 22.sp,
        lineHeight = 29.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = fontFamily,
        fontSize = 19.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.25).sp
    ),
    titleLarge = TextStyle(
        fontFamily = fontFamily,
        fontSize = 19.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = fontFamily,
        fontSize = 16.sp,
        lineHeight = 23.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleSmall = TextStyle(
        fontFamily = fontFamily,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyLarge = TextStyle(
        fontFamily = fontFamily,
        fontSize = 16.sp,
        lineHeight = 23.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontFamily = fontFamily,
        fontSize = 14.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = TextStyle(
        fontFamily = fontFamily,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontFamily = fontFamily,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold
    ),
    labelMedium = TextStyle(
        fontFamily = fontFamily,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.SemiBold
    ),
    labelSmall = TextStyle(
        fontFamily = fontFamily,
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
    fontFamilyPreset: AppFontFamilyPreset = AppFontFamilyPreset.SARABUN,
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

    val activeTypography = baanTypographyFor(resolveBaanFontFamily(fontFamilyPreset))

    CompositionLocalProvider(
        LocalBaanColors provides palette,
        LocalRawSystemFontScale provides rawSystemFontScale,
        LocalDensity provides Density(density = currentDensity.density, fontScale = clampedChromeScale)
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = activeTypography,
            content = content
        )
    }
}
