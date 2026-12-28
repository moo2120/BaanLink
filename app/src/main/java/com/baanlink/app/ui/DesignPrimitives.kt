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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Elderly
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baanlink.app.model.FamilyMember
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

data class MemberIconOption(
    val key: String,
    val label: String,
    val icon: ImageVector?
)

val MEMBER_ICON_OPTIONS: List<MemberIconOption> = listOf(
    MemberIconOption("", "ตัวอักษรย่อ", null),
    MemberIconOption("FACE", "ใบหน้า", Icons.Default.Face),
    MemberIconOption("ELDERLY", "ผู้ใหญ่", Icons.Default.Elderly),
    MemberIconOption("HOME", "เจ้าบ้าน", Icons.Default.Home),
    MemberIconOption("FAVORITE", "หัวใจ", Icons.Default.Favorite),
    MemberIconOption("STAR", "ดาว", Icons.Default.Star),
    MemberIconOption("PETS", "สัตว์เลี้ยง", Icons.Default.Pets),
    MemberIconOption("FLORIST", "ดอกไม้", Icons.Default.LocalFlorist),
    MemberIconOption("SHIELD", "ผู้ดูแล", Icons.Default.Shield),
    MemberIconOption("CAR", "เดินทาง", Icons.Default.DirectionsCar),
    MemberIconOption("MEDICAL", "สุขภาพ", Icons.Default.MedicalServices),
    MemberIconOption("SUNNY", "ตะวัน", Icons.Default.WbSunny)
)

fun resolveMemberIcon(iconKey: String?): ImageVector? {
    if (iconKey.isNullOrBlank()) return null
    return MEMBER_ICON_OPTIONS.firstOrNull { it.key.equals(iconKey.trim(), ignoreCase = true) }?.icon
}

@Composable
fun MemberAvatar(
    name: String,
    size: Dp = 32.dp,
    isOnline: Boolean? = null,
    onlineStatus: MemberOnlineStatus? = null,
    iconKey: String = ""
) {
    val colors = BaanTheme.colors
    val initial = name.trim().firstOrNull()?.uppercase() ?: "ส"
    val dotSize = (size.value * 0.36f).coerceIn(9f, 12f).dp
    val effectiveStatus = onlineStatus ?: isOnline?.let {
        if (it) MemberOnlineStatus.NEARBY else MemberOnlineStatus.OFFLINE
    }
    val customVector = resolveMemberIcon(iconKey)

    // Status-coded icon fill so seniors immediately see connected (Green/Blue) vs disconnected (Muted Slate)
    val bg = when (effectiveStatus) {
        MemberOnlineStatus.NEARBY -> colors.safeGreen
        MemberOnlineStatus.INTERNET -> colors.nostrBlue
        MemberOnlineStatus.OFFLINE -> colors.offlineIcon
        null -> {
            val palette = listOf(
                colors.tealPrimary,
                colors.nostrBlue,
                colors.dmPurple,
                colors.radioAmber,
                colors.safeGreen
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
            if (customVector != null) {
                Icon(
                    imageVector = customVector,
                    contentDescription = name,
                    tint = Color.White,
                    modifier = Modifier.size((size.value * 0.56f).dp)
                )
            } else {
                Text(
                    text = initial,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.value * 0.42f).sp
                )
            }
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

/**
 * Shared 2-line group channel chip ("ทั้งบ้าน" / "พูดกับทั้งบ้าน") whose height, corner radius,
 * and icon badge match [MemberStatusChip] pixel-for-pixel across both Chat and Walkie-Talkie tabs.
 */
@Composable
fun GroupChannelChip(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    selectedColor: Color,
    unreadCount: Int = 0,
    avatarSize: Dp = 30.dp,
    onClick: () -> Unit
) {
    val colors = BaanTheme.colors
    TactileCard(
        onClick = onClick,
        modifier = Modifier.heightIn(min = 50.dp),
        containerColor = if (isSelected) selectedColor else colors.surface,
        borderColor = if (isSelected) Color.Transparent else colors.hairline,
        shadowElevation = 0.dp,
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 7.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(avatarSize)
                    .clip(CircleShape)
                    .background(if (isSelected) Color.White.copy(alpha = 0.22f) else colors.surfaceMuted),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Groups,
                    contentDescription = null,
                    tint = if (isSelected) Color.White else colors.textPrimary,
                    modifier = Modifier.size((avatarSize.value * 0.58f).dp)
                )
            }
            Spacer(modifier = Modifier.width(7.dp))
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        color = if (isSelected) Color.White else colors.textPrimary,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (unreadCount > 0) {
                        Spacer(modifier = Modifier.width(5.dp))
                        Box(
                            modifier = Modifier
                                .background(
                                    if (isSelected) Color.White.copy(alpha = 0.25f) else colors.sosRed,
                                    CircleShape
                                )
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = if (unreadCount > 99) "99+" else "$unreadCount",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Text(
                    text = subtitle,
                    color = if (isSelected) Color.White.copy(alpha = 0.88f) else colors.textSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * Shared 2-line member status chip whose label width is anchored proportionally to [avatarSize]
 * so very long user nicknames gracefully ellipsize without distorting chip balance.
 */
@Composable
fun MemberStatusChip(
    member: FamilyMember,
    isSelected: Boolean,
    unreadCount: Int = 0,
    avatarSize: Dp = 30.dp,
    onClick: () -> Unit
) {
    val colors = BaanTheme.colors
    val statusLabel = memberStatusShortLabel(member.onlineStatus)
    val statusColor = when (member.onlineStatus) {
        MemberOnlineStatus.NEARBY -> colors.safeGreen
        MemberOnlineStatus.INTERNET -> colors.nostrBlue
        MemberOnlineStatus.OFFLINE -> colors.offlineText
    }
    val chipBg = when {
        isSelected -> colors.dmPurple
        member.onlineStatus == MemberOnlineStatus.OFFLINE -> colors.offlineBg
        else -> colors.surface
    }
    val chipBorder = when {
        isSelected -> Color.Transparent
        member.onlineStatus == MemberOnlineStatus.NEARBY -> colors.safeGreen.copy(alpha = 0.35f)
        member.onlineStatus == MemberOnlineStatus.INTERNET -> colors.nostrBlue.copy(alpha = 0.35f)
        else -> colors.offlineDot.copy(alpha = 0.32f)
    }
    // Anchor name width proportionally to avatar icon size so long names stay balanced
    val maxLabelWidth = (avatarSize.value * 2.6f).dp

    TactileCard(
        onClick = onClick,
        modifier = Modifier.heightIn(min = 50.dp),
        containerColor = chipBg,
        borderColor = chipBorder,
        shadowElevation = 0.dp,
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 7.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MemberAvatar(
                name = member.nickname,
                size = avatarSize,
                onlineStatus = member.onlineStatus,
                iconKey = member.avatarIcon
            )
            Spacer(modifier = Modifier.width(7.dp))
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = member.nickname,
                        color = if (isSelected) Color.White else colors.textPrimary,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = maxLabelWidth)
                    )
                    if (unreadCount > 0) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Box(
                            modifier = Modifier
                                .background(
                                    if (isSelected) Color.White.copy(alpha = 0.25f) else colors.sosRed,
                                    CircleShape
                                )
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = if (unreadCount > 99) "99+" else "$unreadCount",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Text(
                    text = statusLabel,
                    color = if (isSelected) Color.White.copy(alpha = 0.90f) else statusColor,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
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
