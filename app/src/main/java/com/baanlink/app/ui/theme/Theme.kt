package com.baanlink.app.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Motion & visual tokens distilled from Emil Kowalski's design engineering skills:
 * - Strong custom ease-out curve (never ease-in, under 300ms for UI responsiveness)
 * - Soft translucent hairlines + warm paper surfaces instead of harsh solid borders
 * - Generous elderly-friendly typography with tighter display tracking (-0.02em)
 */
object EmilMotion {
    val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
    const val PRESS_MS = 120
    const val ENTER_MS = 220
    const val PRESS_SCALE = 0.97f
}

object BaanColors {
    val Canvas = Color(0xFFF6F6F3)        // Calm warm paper background (glare-free outdoors)
    val Surface = Color(0xFFFFFFFF)       // Crisp elevated card
    val SurfaceMuted = Color(0xFFECECE7)  // Subtle recessed pill
    val Hairline = Color(0x120F172A)      // 7% translucent ink shadow/border (Emil Kowalski rule)

    val TextPrimary = Color(0xFF111827)
    val TextSecondary = Color(0xFF4B5563)
    val TextTertiary = Color(0xFF6B7280)

    val TealPrimary = Color(0xFF0F766E)
    val TealDark = Color(0xFF115E59)
    val TealSoft = Color(0xFFE6F6F4)

    val SafeGreen = Color(0xFF15803D)
    val SafeBg = Color(0xFFE7F7ED)

    val SosRed = Color(0xFFDC2626)
    val SosBg = Color(0xFFFDECEC)

    val RadioAmber = Color(0xFFD97706)
    val RadioBg = Color(0xFFFEF3E0)

    val NostrBlue = Color(0xFF1D4ED8)
    val NostrBg = Color(0xFFEAF1FE)

    val DmPurple = Color(0xFF6D28D9)
    val DmBg = Color(0xFFF1ECFE)
}

private val BaanTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.56).sp // -0.02em optical tracking
    ),
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.44).sp
    ),
    titleLarge = TextStyle(
        fontSize = 21.sp,
        lineHeight = 27.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp
    ),
    titleMedium = TextStyle(
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Bold
    ),
    titleSmall = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Bold
    ),
    bodyLarge = TextStyle(
        fontSize = 17.sp, // Generous readable size for elderly family members
        lineHeight = 24.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold
    ),
    labelMedium = TextStyle(
        fontSize = 13.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.SemiBold
    ),
    labelSmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium
    )
)

private val BaanColorScheme = lightColorScheme(
    primary = BaanColors.TealPrimary,
    onPrimary = Color.White,
    primaryContainer = BaanColors.TealSoft,
    onPrimaryContainer = BaanColors.TealDark,
    secondary = BaanColors.NostrBlue,
    onSecondary = Color.White,
    background = BaanColors.Canvas,
    onBackground = BaanColors.TextPrimary,
    surface = BaanColors.Surface,
    onSurface = BaanColors.TextPrimary,
    surfaceVariant = BaanColors.SurfaceMuted,
    onSurfaceVariant = BaanColors.TextSecondary,
    error = BaanColors.SosRed,
    onError = Color.White,
    outline = BaanColors.Hairline
)

@Composable
fun BaanLinkTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BaanColorScheme,
        typography = BaanTypography,
        content = content
    )
}
