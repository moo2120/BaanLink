package com.baanlink.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baanlink.app.model.MemberOnlineStatus
import com.baanlink.app.ui.theme.BaanTheme
import com.baanlink.app.ui.theme.EmilMotion
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Calm macOS Liquid Glass ambient backdrop: gentle porcelain mist (light) or smoked obsidian (dark)
 * with a soft top-corner daylight tint — zero busy patterns or sci-fi neon so seniors read effortlessly.
 */
@Composable
fun LiquidGlassBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = BaanTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(colors.canvasTop, colors.canvas, colors.canvasBottom)
                )
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(colors.canvasGlow, Color.Transparent),
                        center = Offset(220f, 120f),
                        radius = 860f
                    )
                )
        )
        content()
    }
}

/**
 * macOS-inspired frosted Liquid Glass surface with subtle top specular rim highlight.
 * Uses pure Compose brushes (zero GPU blur jank on Android 8-16 budget phones) while keeping
 * high WCAG contrast for elderly readability.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    containerColor: Color = BaanTheme.colors.surface,
    shadowElevation: Dp = 4.dp,
    content: @Composable () -> Unit
) {
    val colors = BaanTheme.colors
    val rimBrush = Brush.verticalGradient(
        colors = listOf(colors.glassHighlightTop, colors.glassBorderBottom)
    )
    Surface(
        modifier = modifier,
        shape = shape,
        color = containerColor,
        shadowElevation = if (colors.isDark) 0.dp else shadowElevation,
        border = BorderStroke(1.dp, rimBrush)
    ) {
        Box(
            modifier = Modifier.background(
                Brush.verticalGradient(
                    0.0f to colors.glassSheenTop,
                    0.38f to Color.Transparent
                )
            )
        ) {
            content()
        }
    }
}

@Composable
fun TactileCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = BaanTheme.colors.surface,
    borderColor: Color = BaanTheme.colors.hairline,
    borderWidth: Dp = 1.dp,
    shape: Shape = RoundedCornerShape(18.dp),
    shadowElevation: Dp = 2.dp,
    content: @Composable () -> Unit
) {
    val colors = BaanTheme.colors
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) EmilMotion.PRESS_SCALE else 1f,
        animationSpec = tween(durationMillis = EmilMotion.PRESS_MS, easing = EmilMotion.EaseOut),
        label = "tactile_scale"
    )

    val borderStroke = when {
        borderColor == Color.Transparent -> null
        borderColor == colors.hairline -> BorderStroke(
            borderWidth,
            Brush.verticalGradient(listOf(colors.glassHighlightTop, colors.glassBorderBottom))
        )
        else -> BorderStroke(borderWidth, borderColor)
    }

    Surface(
        modifier = modifier
            .scale(scale)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        shape = shape,
        color = containerColor,
        shadowElevation = if (colors.isDark) 0.dp else shadowElevation,
        border = borderStroke
    ) {
        content()
    }
}

@Composable
fun MemberAvatar(
    name: String,
    size: Dp = 32.dp,
    isOnline: Boolean? = null,
    onlineStatus: MemberOnlineStatus? = null
) {
    val colors = BaanTheme.colors
    val initial = name.trim().firstOrNull()?.uppercase() ?: "ส"
    val dotSize = (size.value * 0.36f).coerceIn(9f, 12f).dp
    val effectiveStatus = onlineStatus ?: isOnline?.let {
        if (it) MemberOnlineStatus.NEARBY else MemberOnlineStatus.OFFLINE
    }

    // Status-coded icon fill so seniors immediately see connected (Green/Blue) vs disconnected (Muted Slate)
    val bg = when (effectiveStatus) {
        MemberOnlineStatus.NEARBY -> colors.safeGreen
        MemberOnlineStatus.INTERNET -> colors.nostrBlue
        MemberOnlineStatus.OFFLINE -> colors.offlineIcon
        null -> {
            val palette = listOf(
                Color(0xFF1E7068),
                Color(0xFF2864C7),
                Color(0xFF6B53B5),
                Color(0xFFB46916),
                Color(0xFF1E8758)
            )
            palette[(name.hashCode() and 0x7FFFFFFF) % palette.size]
        }
    }

    Box(modifier = Modifier.size(size)) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initial,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.42f).sp
            )
        }
        if (effectiveStatus != null) {
            val dotColor = when (effectiveStatus) {
                MemberOnlineStatus.NEARBY -> colors.safeGreen
                MemberOnlineStatus.INTERNET -> colors.nostrBlue
                MemberOnlineStatus.OFFLINE -> colors.offlineDot
            }
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .align(Alignment.BottomEnd)
                    .background(colors.surface, CircleShape)
                    .padding(1.5.dp)
                    .background(dotColor, CircleShape)
            )
        }
    }
}

fun memberStatusShortLabel(status: MemberOnlineStatus): String = when (status) {
    MemberOnlineStatus.NEARBY -> "ใกล้ตัว"
    MemberOnlineStatus.INTERNET -> "ออนไลน์"
    MemberOnlineStatus.OFFLINE -> "เชื่อมไม่ได้"
}

fun formatSmartThaiTime(timestampMs: Long): String {
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = timestampMs }
    val timePart = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestampMs))

    val sameYear = now.get(Calendar.YEAR) == target.get(Calendar.YEAR)
    val dayDiff = now.get(Calendar.DAY_OF_YEAR) - target.get(Calendar.DAY_OF_YEAR)

    return when {
        sameYear && dayDiff == 0 -> timePart
        sameYear && dayDiff == 1 -> "เมื่อวาน $timePart"
        else -> {
            val months = arrayOf(
                "ม.ค.", "ก.พ.", "มี.ค.", "เม.ย.", "พ.ค.", "มิ.ย.",
                "ก.ค.", "ส.ค.", "ก.ย.", "ต.ค.", "พ.ย.", "ธ.ค."
            )
            val d = target.get(Calendar.DAY_OF_MONTH)
            val m = months[target.get(Calendar.MONTH)]
            "$d $m $timePart"
        }
    }
}
