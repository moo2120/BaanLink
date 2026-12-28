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
import com.baanlink.app.model.MemberOnlineStatus
import com.baanlink.app.ui.theme.BaanTheme
import com.baanlink.app.ui.theme.EmilMotion
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun TactileCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = BaanTheme.colors.surface,
    borderColor: Color = BaanTheme.colors.hairline,
    borderWidth: Dp = 1.dp,
    shape: Shape = RoundedCornerShape(16.dp),
    shadowElevation: Dp = 1.dp,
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
        shadowElevation = if (BaanTheme.colors.isDark) 0.dp else shadowElevation,
        border = BorderStroke(borderWidth, borderColor)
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
    val dotSize = (size.value * 0.34f).coerceIn(8f, 11f).dp
    val effectiveStatus = onlineStatus ?: isOnline?.let {
        if (it) MemberOnlineStatus.NEARBY else MemberOnlineStatus.OFFLINE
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
                MemberOnlineStatus.OFFLINE -> Color(0xFF9CA3AF)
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
