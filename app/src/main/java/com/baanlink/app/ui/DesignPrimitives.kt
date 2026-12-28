package com.baanlink.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baanlink.app.ui.theme.BaanColors
import com.baanlink.app.ui.theme.EmilMotion
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Tactile pressable surface following Emil Kowalski's UI rules:
 * - Scales smoothly to 0.97 on active press (120ms, strong ease-out)
 * - Soft shadow + translucent hairline border
 * - Crisp haptic feedback so elderly users feel every tap
 */
@Composable
fun TactileCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = BaanColors.Surface,
    borderColor: Color = BaanColors.Hairline,
    borderWidth: Dp = 1.dp,
    shape: Shape = RoundedCornerShape(18.dp),
    shadowElevation: Dp = 2.dp,
    content: @Composable () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) EmilMotion.PRESS_SCALE else 1f,
        animationSpec = tween(durationMillis = EmilMotion.PRESS_MS, easing = EmilMotion.EaseOut),
        label = "tactile_scale"
    )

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
        shadowElevation = shadowElevation,
        border = BorderStroke(borderWidth, borderColor)
    ) {
        content()
    }
}

/**
 * Non-squishing fixed circular avatar with warm deterministic color per family member.
 */
@Composable
fun MemberAvatar(
    name: String,
    size: Dp = 36.dp,
    isOnline: Boolean? = null
) {
    val palette = listOf(
        Color(0xFF0F766E),
        Color(0xFF1D4ED8),
        Color(0xFF6D28D9),
        Color(0xFFB45309),
        Color(0xFFBE185D),
        Color(0xFF15803D)
    )
    val bg = palette[(name.hashCode() and 0x7FFFFFFF) % palette.size]
    val initial = name.trim().firstOrNull()?.uppercase() ?: "ส"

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
        if (isOnline != null) {
            Box(
                modifier = Modifier
                    .size(11.dp)
                    .align(Alignment.BottomEnd)
                    .background(Color.White, CircleShape)
                    .paddingDot(1.5.dp)
                    .background(
                        if (isOnline) BaanColors.SafeGreen else Color(0xFF9CA3AF),
                        CircleShape
                    )
            )
        }
    }
}

private fun Modifier.paddingDot(dp: Dp): Modifier = this.padding(dp)

/**
 * Human-readable Thai timestamps following ui-cheatsheet.md:
 * - Today -> "14:30"
 * - Yesterday -> "เมื่อวาน 14:30"
 * - Older -> "28 ธ.ค. 14:30"
 */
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
