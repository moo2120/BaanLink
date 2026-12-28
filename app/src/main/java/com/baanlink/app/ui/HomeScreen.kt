package com.baanlink.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.baanlink.app.media.IncomingSpeaker
import com.baanlink.app.media.MediaHelper
import com.baanlink.app.model.AppFontScalePreset
import com.baanlink.app.model.AppUpdateInfo
import com.baanlink.app.model.DeliverySource
import com.baanlink.app.model.FamilyConfig
import com.baanlink.app.model.FamilyMember
import com.baanlink.app.model.MemberOnlineStatus
import com.baanlink.app.model.PacketType
import com.baanlink.app.model.PeerInfo
import com.baanlink.app.model.RadioHealth
import com.baanlink.app.model.RelayStatus
import com.baanlink.app.model.StoredMessage
import com.baanlink.app.service.UpdateCheckState
import com.baanlink.app.ui.theme.BaanTheme
import com.baanlink.app.ui.theme.EmilMotion
import com.baanlink.app.ui.theme.ReadableContentScale

private enum class MainTab(val label: String, val icon: ImageVector) {
    CHAT("แชท", Icons.AutoMirrored.Filled.Chat),
    RADIO("วิทยุ ว.2", Icons.Default.RecordVoiceOver),
    EMERGENCY("ฉุกเฉิน", Icons.Default.Shield)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    config: FamilyConfig,
    darkMode: Boolean,
    messages: List<StoredMessage>,
    latestSafetyUpdates: List<StoredMessage>,
    members: List<FamilyMember>,
    selectedTargetId: String?,
    unreadCounts: Map<String, Int>,
    peers: List<PeerInfo>,
    relays: List<RelayStatus>,
    radioHealth: RadioHealth,
    oemWizardCompleted: Boolean,
    updateState: UpdateCheckState,
    isRecordingVoice: Boolean,
    recordingSeconds: Int,
    playingMessageId: String?,
    isTransmittingPtt: Boolean,
    isPttVoiceFallback: Boolean,
    pttElapsedSeconds: Int,
    pttAudioLevel: Float,
    incomingSpeaker: IncomingSpeaker?,
    isPttMuted: Boolean,
    statusBanner: String?,
    apkServerUrl: String?,
    missingPermissions: Boolean,
    onToggleDarkMode: () -> Unit,
    onSetFontPreset: (AppFontScalePreset) -> Unit,
    onRemoveMember: (FamilyMember) -> Unit,
    onClearAllMessages: () -> Unit,
    onClaimAdmin: () -> Unit,
    onRotateFamilyKey: () -> Unit,
    onRequestPermissions: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onOpenOemStandbySettings: () -> Unit,
    onCompleteOemWizard: () -> Unit,
    onDismissKillWarning: () -> Unit,
    onSetAlwaysActiveStandby: (Boolean) -> Unit,
    onSelectChannel: (String?) -> Unit,
    onSendText: (String) -> Unit,
    onSendSafe: () -> Unit,
    onSendSos: (String) -> Unit,
    onSendImage: (Uri) -> Unit,
    onStartVoiceRecord: () -> Unit,
    onStopVoiceRecord: () -> Unit,
    onCancelVoiceRecord: () -> Unit,
    onTogglePlayVoice: (String, String) -> Unit,
    onPressWalkieTalkie: () -> Unit,
    onReleaseWalkieTalkie: () -> Unit,
    onTogglePttMute: (Boolean) -> Unit,
    onSetBatterySaver: (Boolean) -> Unit,
    onUpdateRelays: (String) -> Unit,
    onReconnectAll: () -> Unit,
    onToggleApkHttpServer: () -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadUpdate: (AppUpdateInfo) -> Unit,
    onInstallDownloadedApk: () -> Unit,
    onDismissUpdate: () -> Unit,
    onLeaveFamily: () -> Unit,
    onClearBanner: () -> Unit
) {
    val colors = BaanTheme.colors
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val imeVisible = WindowInsets.isImeVisible

    var activeTab by remember { mutableStateOf(MainTab.CHAT) }
    var showSettings by remember { mutableStateOf(false) }
    var showOemWizard by remember { mutableStateOf(false) }
    var showSosDialog by remember { mutableStateOf(false) }
    var showClearAllDialog by remember { mutableStateOf(false) }
    var sosNote by remember { mutableStateOf("") }
    var fullscreenImageBase64 by remember { mutableStateOf<String?>(null) }

    // First-run OEM Smart Setup Wizard: auto-prompt once after runtime permissions are granted
    LaunchedEffect(oemWizardCompleted, missingPermissions, config.alwaysActiveStandby) {
        if (!oemWizardCompleted &&
            !missingPermissions &&
            config.alwaysActiveStandby &&
            (!radioHealth.batteryUnrestricted || radioHealth.needsOemBackgroundSetup)
        ) {
            showOemWizard = true
        }
    }

    val connectedPeers = peers.count { it.connected }
    val connectedRelays = relays.count { it.connected }
    val nearbyMemberCount = members.count { it.onlineStatus == MemberOnlineStatus.NEARBY }
    val onlineMemberCount = members.count { it.onlineStatus == MemberOnlineStatus.INTERNET }
    val offlineMemberCount = members.count { it.onlineStatus == MemberOnlineStatus.OFFLINE }
    val displayNearbyCount = if (members.isEmpty() && connectedPeers > 0) connectedPeers else nearbyMemberCount
    val totalChatUnread = unreadCounts.values.sum()
    val hasSettingsAttention =
        updateState is UpdateCheckState.Available ||
            updateState is UpdateCheckState.ReadyToInstall ||
            radioHealth.wasUnexpectedlyKilled ||
            (config.alwaysActiveStandby && !radioHealth.batteryUnrestricted)

    LaunchedEffect(statusBanner) {
        if (statusBanner != null) {
            snackbarHostState.showSnackbar(statusBanner)
            onClearBanner()
        }
    }

    LiquidGlassBackground {
    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.glassBar)
                    .statusBarsPadding()
            ) {
                // Compact 1-row Top Bar (~52dp) with Dark/Light shortcut + Settings
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { showSettings = true }
                    ) {
                        Text(
                            text = config.familyName,
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        // Always show explicit numbers for all 3 mutually-exclusive states (sum == total members)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            HeaderStatusCountChip(
                                dotColor = colors.safeGreen,
                                textColor = if (displayNearbyCount > 0) colors.safeGreen else colors.textSecondary,
                                label = "ใกล้ตัว $displayNearbyCount"
                            )
                            HeaderStatusCountChip(
                                dotColor = colors.nostrBlue,
                                textColor = if (onlineMemberCount > 0) colors.nostrBlue else colors.textSecondary,
                                label = "ออนไลน์ $onlineMemberCount"
                            )
                            HeaderStatusCountChip(
                                dotColor = colors.offlineDot,
                                textColor = if (offlineMemberCount > 0) colors.offlineText else colors.textSecondary,
                                label = "เชื่อมไม่ได้ $offlineMemberCount"
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // 1-Tap Dark / Light Mode Shortcut
                    TactileCard(
                        onClick = onToggleDarkMode,
                        modifier = Modifier.size(40.dp),
                        containerColor = colors.surfaceMuted,
                        shadowElevation = 0.dp,
                        shape = CircleShape
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (darkMode) Icons.Default.LightMode else Icons.Default.DarkMode,
                                contentDescription = if (darkMode) "โหมดสว่าง" else "โหมดมืด",
                                tint = if (darkMode) colors.radioAmber else colors.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // Compact Settings / QR Button with subtle attention dot
                    TactileCard(
                        onClick = { showSettings = true },
                        modifier = Modifier.size(40.dp),
                        containerColor = colors.surfaceMuted,
                        shadowElevation = 0.dp,
                        shape = CircleShape
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "ตั้งค่าและ QR",
                                tint = colors.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                            if (hasSettingsAttention) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .align(Alignment.TopEnd)
                                        .padding(1.dp)
                                        .background(colors.sosRed, CircleShape)
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.hairline)
                )

                // Live incoming Walkie-Talkie banner
                AnimatedVisibility(
                    visible = incomingSpeaker != null,
                    enter = expandVertically(tween(EmilMotion.ENTER_MS, easing = EmilMotion.EaseOut)) + fadeIn(tween(160)),
                    exit = shrinkVertically(tween(160, easing = EmilMotion.EaseOut)) + fadeOut(tween(120))
                ) {
                    val speaker = incomingSpeaker
                    if (speaker != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.safeGreen)
                                .clickable { activeTab = MainTab.RADIO }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${speaker.senderName} กำลังพูด${if (speaker.isPrivate) " (ส่วนตัว)" else ""}...",
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(onClick = { onTogglePttMute(!isPttMuted) }) {
                                Text(
                                    text = if (isPttMuted) "เปิดเสียง" else "ปิดเสียง",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                // GitHub Auto-Update Banner (only when newer release exists or downloading)
                UpdateBanner(
                    state = updateState,
                    onDownload = onDownloadUpdate,
                    onInstall = onInstallDownloadedApk,
                    onDismiss = onDismissUpdate
                )

                // Missing permissions compact banner
                if (missingPermissions) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.radioBg)
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "อนุญาตสิทธิ์บลูทูธ/พิกัด เพื่อใช้ตอนไร้เน็ต",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.radioOnBg,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onRequestPermissions,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.radioAmber),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text("อนุญาต", fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }

                // Bluetooth-off notice (shown without hiding the 3 member status counts above)
                if (!missingPermissions && !radioHealth.bluetoothOn && connectedRelays == 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.sosBg)
                            .clickable { showSettings = true }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(colors.sosRed, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "บลูทูธปิดอยู่และไม่มีเน็ต • กรุณาเปิดบลูทูธเพื่อใช้โหมดไร้เน็ต",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.sosRed,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Self-Kill Detector banner: alerts user only if OEM power manager forcibly killed standby service
                if (!missingPermissions && config.alwaysActiveStandby && radioHealth.wasUnexpectedlyKilled) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.radioBg)
                            .clickable { showOemWizard = true }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "ระบบเครื่อง ${radioHealth.oemBrandName.ifBlank { "นี้" }} เพิ่งปิดแอปเบื้องหลัง แตะเพื่อตั้งค่ากันหลับ",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.radioOnBg,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Button(
                            onClick = { showOemWizard = true },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.radioAmber),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("แก้ไข", fontWeight = FontWeight.Bold, color = Color.White)
                        }
                        IconButton(onClick = onDismissKillWarning, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "ปิด", tint = colors.radioOnBg, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        },
        bottomBar = {
            // Auto-hide Floating Liquid Glass Dock while keyboard is open to maximize Chat reading space (+68dp!)
            if (!imeVisible || activeTab != MainTab.CHAT) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    LiquidGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(26.dp),
                        containerColor = colors.glassBar,
                        shadowElevation = 6.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MainTab.entries.forEach { tab ->
                                val selected = activeTab == tab
                                val accent = when (tab) {
                                    MainTab.CHAT -> colors.tealPrimary
                                    MainTab.RADIO -> colors.radioAmber
                                    MainTab.EMERGENCY -> colors.sosRed
                                }
                                val softBg = when (tab) {
                                    MainTab.CHAT -> colors.tealSoft
                                    MainTab.RADIO -> colors.radioBg
                                    MainTab.EMERGENCY -> colors.sosBg
                                }
                                val badge = if (tab == MainTab.CHAT && totalChatUnread > 0) totalChatUnread else 0

                                TactileCard(
                                    onClick = { activeTab = tab },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 52.dp),
                                    containerColor = if (selected) softBg else Color.Transparent,
                                    borderColor = if (selected) accent.copy(alpha = 0.28f) else Color.Transparent,
                                    shadowElevation = 0.dp,
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 6.dp, horizontal = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Box {
                                            Icon(
                                                imageVector = tab.icon,
                                                contentDescription = tab.label,
                                                tint = if (selected) accent else colors.textSecondary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            if (badge > 0) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .background(colors.sosRed, CircleShape)
                                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                                ) {
                                                    Text(
                                                        text = if (badge > 9) "9+" else "$badge",
                                                        color = Color.White,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
                                                    )
                                                }
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = tab.label,
                                            color = if (selected) accent else colors.textSecondary,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        AnimatedContent(
            targetState = activeTab,
            transitionSpec = {
                fadeIn(tween(160, easing = EmilMotion.EaseOut)) togetherWith
                    fadeOut(tween(120, easing = EmilMotion.EaseOut))
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            label = "main_tab_switch"
        ) { tab ->
            when (tab) {
                MainTab.CHAT -> ChatTabContent(
                    config = config,
                    messages = messages,
                    members = members,
                    selectedTargetId = selectedTargetId,
                    unreadCounts = unreadCounts,
                    isRecordingVoice = isRecordingVoice && !isPttVoiceFallback,
                    recordingSeconds = recordingSeconds,
                    playingMessageId = playingMessageId,
                    onSelectChannel = onSelectChannel,
                    onSendText = onSendText,
                    onSendImage = onSendImage,
                    onStartVoiceRecord = onStartVoiceRecord,
                    onStopVoiceRecord = onStopVoiceRecord,
                    onCancelVoiceRecord = onCancelVoiceRecord,
                    onTogglePlayVoice = onTogglePlayVoice,
                    onOpenImage = { fullscreenImageBase64 = it },
                    onOpenSettings = { showSettings = true },
                    onRequestClearAll = { showClearAllDialog = true },
                    onOpenLocation = { lat, lng, label ->
                        val geoUri = Uri.parse("geo:$lat,$lng?q=$lat,$lng(${Uri.encode(label)})")
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, geoUri))
                        } catch (_: Exception) {
                        }
                    }
                )

                MainTab.RADIO -> WalkieTalkieTabContent(
                    members = members,
                    selectedTargetId = selectedTargetId,
                    connectedNearbyCount = connectedPeers,
                    isTransmitting = isTransmittingPtt,
                    isFallbackRecording = isPttVoiceFallback,
                    elapsedSeconds = if (isPttVoiceFallback) recordingSeconds else pttElapsedSeconds,
                    audioLevel = pttAudioLevel,
                    incomingSpeaker = incomingSpeaker,
                    isMuted = isPttMuted,
                    onSelectChannel = onSelectChannel,
                    onPressPtt = onPressWalkieTalkie,
                    onReleasePtt = onReleaseWalkieTalkie,
                    onToggleMute = onTogglePttMute
                )

                MainTab.EMERGENCY -> EmergencyTabContent(
                    fontPreset = config.fontScalePreset,
                    latestSafetyUpdates = latestSafetyUpdates,
                    onSendSafe = onSendSafe,
                    onOpenSosConfirm = { showSosDialog = true },
                    onOpenLocation = { lat, lng, label ->
                        val geoUri = Uri.parse("geo:$lat,$lng?q=$lat,$lng(${Uri.encode(label)})")
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, geoUri))
                        } catch (_: Exception) {
                        }
                    }
                )
            }
        }
    }
    }

    if (showClearAllDialog) {
        AlertDialog(
            onDismissRequest = { showClearAllDialog = false },
            containerColor = colors.surface,
            shape = RoundedCornerShape(22.dp),
            icon = {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(colors.sosBg, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = colors.sosRed, modifier = Modifier.size(26.dp))
                }
            },
            title = {
                Text(
                    "ลบข้อความทั้งหมดในวง?",
                    color = colors.sosRed,
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Text(
                    "ข้อความแชท รูปภาพ คลิปเสียง รวมถึงประวัติปลอดภัยและ SOS ทุกรูปแบบในวงครอบครัวจะถูกลบออกทั้งหมดทั้งบนเครื่องนี้และส่งคำสั่งลบไปยังเครื่องสมาชิกทุกคน (ไม่สามารถกู้คืนได้)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textPrimary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearAllDialog = false
                        onClearAllMessages()
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.sosRed)
                ) {
                    Text("ยืนยันลบทั้งหมด", fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllDialog = false }) {
                    Text("ยกเลิก")
                }
            }
        )
    }

    if (showSosDialog) {
        AlertDialog(
            onDismissRequest = { showSosDialog = false },
            containerColor = colors.surface,
            shape = RoundedCornerShape(20.dp),
            icon = {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .background(colors.sosBg, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = colors.sosRed, modifier = Modifier.size(30.dp))
                }
            },
            title = {
                Text(
                    "ยืนยันส่งสัญญาณ SOS?",
                    color = colors.sosRed,
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Column {
                    Text(
                        "ส่งแจ้งเตือนเสียงดังพร้อมพิกัดและระดับแบตเตอรี่ไปหาทุกคนในบ้านทันที",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.textPrimary
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = sosNote,
                        onValueChange = { sosNote = it },
                        placeholder = { Text("บอกสั้นๆ เช่น หกล้ม, ไฟดับ (ไม่บังคับ)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSendSos(sosNote)
                        sosNote = ""
                        showSosDialog = false
                    },
                    modifier = Modifier.heightIn(min = 46.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.sosRed)
                ) {
                    Text("ส่ง SOS ทันที", fontWeight = FontWeight.ExtraBold, color = Color.White)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSosDialog = false },
                    modifier = Modifier.heightIn(min = 46.dp)
                ) {
                    Text("ยกเลิก")
                }
            }
        )
    }

    if (showSettings) {
        NetworkSettingsSheet(
            config = config,
            darkMode = darkMode,
            members = members,
            peers = peers,
            relays = relays,
            radioHealth = radioHealth,
            updateState = updateState,
            apkServerUrl = apkServerUrl,
            onToggleDarkMode = onToggleDarkMode,
            onSetFontPreset = onSetFontPreset,
            onRemoveMember = onRemoveMember,
            onClearAllMessages = onClearAllMessages,
            onClaimAdmin = onClaimAdmin,
            onRotateFamilyKey = onRotateFamilyKey,
            onSelectDirectChat = { deviceId ->
                onSelectChannel(deviceId)
                activeTab = MainTab.CHAT
            },
            onRequestBatteryExemption = onRequestBatteryExemption,
            onOpenOemStandbyWizard = { showOemWizard = true },
            onSetAlwaysActiveStandby = onSetAlwaysActiveStandby,
            onSetBatterySaver = onSetBatterySaver,
            onUpdateRelays = onUpdateRelays,
            onReconnectAll = onReconnectAll,
            onToggleApkHttpServer = onToggleApkHttpServer,
            onCheckUpdates = onCheckUpdates,
            onDownloadUpdate = onDownloadUpdate,
            onInstallDownloadedApk = onInstallDownloadedApk,
            onLeaveFamily = onLeaveFamily,
            onDismiss = { showSettings = false }
        )
    }

    if (showOemWizard) {
        OemStandbyWizardDialog(
            batteryUnrestricted = radioHealth.batteryUnrestricted,
            onRequestBatteryExemption = onRequestBatteryExemption,
            onOpenOemSettings = onOpenOemStandbySettings,
            onComplete = {
                onCompleteOemWizard()
                showOemWizard = false
            },
            onDismiss = {
                onCompleteOemWizard()
                showOemWizard = false
            }
        )
    }

    if (fullscreenImageBase64 != null) {
        val bitmap = remember(fullscreenImageBase64) {
            MediaHelper.decodeBase64ToBitmap(fullscreenImageBase64!!)
        }
        Dialog(onDismissRequest = { fullscreenImageBase64 = null }) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black)
                    .padding(12.dp)
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "รูปเต็มจอ",
                        modifier = Modifier.fillMaxWidth(),
                        contentScale = ContentScale.Fit
                    )
                }
                IconButton(
                    onClick = { fullscreenImageBase64 = null },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "ปิด", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun HeaderStatusCountChip(
    dotColor: Color,
    textColor: Color,
    label: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(dotColor, CircleShape)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = textColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun UpdateBanner(
    state: UpdateCheckState,
    onDownload: (AppUpdateInfo) -> Unit,
    onInstall: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = BaanTheme.colors
    when (state) {
        is UpdateCheckState.Available -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.nostrBg)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = colors.nostrBlue, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "มีเวอร์ชันใหม่ v${state.info.versionName}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.nostrBlue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { onDownload(state.info) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.nostrBlue),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text("อัปเดต", fontWeight = FontWeight.Bold, color = Color.White)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "ปิด", tint = colors.nostrBlue, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        is UpdateCheckState.Downloading -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.nostrBg)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "กำลังดาวน์โหลด v${state.info.versionName}... ${state.progressPct}%",
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = colors.nostrBlue
                )
                Spacer(modifier = Modifier.height(5.dp))
                LinearProgressIndicator(
                    progress = { state.progressPct / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = colors.nostrBlue
                )
            }
        }

        is UpdateCheckState.ReadyToInstall -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.safeBg)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "โหลด v${state.info.versionName} เสร็จแล้ว",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.safeGreen,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = onInstall,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.safeGreen),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text("ติดตั้ง", fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }

        else -> Unit
    }
}

@Composable
private fun ChatTabContent(
    config: FamilyConfig,
    messages: List<StoredMessage>,
    members: List<FamilyMember>,
    selectedTargetId: String?,
    unreadCounts: Map<String, Int>,
    isRecordingVoice: Boolean,
    recordingSeconds: Int,
    playingMessageId: String?,
    onSelectChannel: (String?) -> Unit,
    onSendText: (String) -> Unit,
    onSendImage: (Uri) -> Unit,
    onStartVoiceRecord: () -> Unit,
    onStopVoiceRecord: () -> Unit,
    onCancelVoiceRecord: () -> Unit,
    onTogglePlayVoice: (String, String) -> Unit,
    onOpenImage: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onRequestClearAll: () -> Unit,
    onOpenLocation: (Double, Double, String) -> Unit
) {
    val colors = BaanTheme.colors
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var inputText by remember { mutableStateOf("") }
    val selectedMember = members.firstOrNull { it.deviceId == selectedTargetId }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onSendImage(uri)
    }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onStartVoiceRecord()
    }

    LaunchedEffect(messages.size, selectedTargetId) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        // Recipient Selector Strip with status-coded member icons + tiny status badge under each name
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.glassBar)
                .padding(vertical = 7.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item {
                val isSelected = selectedTargetId == null
                val unread = unreadCounts[BaanLinkViewModel.CHANNEL_GROUP] ?: 0
                TactileCard(
                    onClick = { onSelectChannel(null) },
                    containerColor = if (isSelected) colors.tealPrimary else colors.surface,
                    borderColor = if (isSelected) Color.Transparent else colors.hairline,
                    shadowElevation = 0.dp,
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Groups,
                            contentDescription = null,
                            tint = if (isSelected) Color.White else colors.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text(
                                text = if (unread > 0) "ทั้งบ้าน ($unread)" else "ทั้งบ้าน",
                                color = if (isSelected) Color.White else colors.textPrimary,
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                text = "ห้องรวม",
                                color = if (isSelected) Color.White.copy(alpha = 0.85f) else colors.textSecondary,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            items(members, key = { it.deviceId }) { member ->
                val isSelected = selectedTargetId == member.deviceId
                val unread = unreadCounts[member.deviceId] ?: 0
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
                    else -> colors.offlineDot.copy(alpha = 0.30f)
                }
                TactileCard(
                    onClick = { onSelectChannel(member.deviceId) },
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
                            size = 30.dp,
                            onlineStatus = member.onlineStatus
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                        Column {
                            Text(
                                text = if (unread > 0) "${member.nickname} ($unread)" else member.nickname,
                                color = if (isSelected) Color.White else colors.textPrimary,
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 110.dp)
                            )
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

            if (config.isAdmin && messages.isNotEmpty()) {
                item {
                    TactileCard(
                        onClick = onRequestClearAll,
                        containerColor = colors.sosBg,
                        borderColor = colors.sosRed.copy(alpha = 0.25f),
                        shadowElevation = 0.dp,
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.DeleteSweep,
                                contentDescription = "ลบข้อความทั้งหมด",
                                tint = colors.sosRed,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "ล้างแชท",
                                color = colors.sosRed,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.hairline)
        )

        // Maximized Chat Feed Area
        BoxWithConstraints(modifier = Modifier.weight(1f)) {
            val bubbleMaxWidth = (maxWidth * 0.82f).coerceAtLeast(220.dp)

            if (messages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.hairline)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (selectedMember != null) "แชทส่วนตัวกับ ${selectedMember.nickname}"
                                else "ห้องแชท \"${config.familyName}\"",
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.textPrimary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = if (selectedMember != null)
                                    "ส่งข้อความ รูป หรือเสียงด้านล่างได้เลย — เห็นเฉพาะคุณกับ ${selectedMember.nickname}"
                                else
                                    "กดปุ่ม ⚙️ มุมขวาบนเพื่อเปิด QR เชิญคนในบ้าน หรือพิมพ์ข้อความด้านล่างเพื่อเริ่มคุยได้เลย",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                                textAlign = TextAlign.Center
                            )
                            if (selectedMember == null) {
                                Spacer(modifier = Modifier.height(14.dp))
                                Button(
                                    onClick = onOpenSettings,
                                    modifier = Modifier.heightIn(min = 44.dp),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("เปิด QR เชิญคนในบ้าน", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            } else {
                ReadableContentScale(preset = config.fontScalePreset) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        itemsIndexed(messages, key = { _, m -> m.packet.messageId }) { index, msg ->
                            val prev = if (index > 0) messages[index - 1] else null
                            val sameGroupAsPrev = prev != null &&
                                prev.packet.senderId == msg.packet.senderId &&
                                prev.packet.type != PacketType.SOS &&
                                prev.packet.type != PacketType.SAFE &&
                                msg.packet.type != PacketType.SOS &&
                                msg.packet.type != PacketType.SAFE &&
                                (msg.packet.timestampMs - prev.packet.timestampMs) in 0..180_000L

                            if (index > 0) {
                                Spacer(modifier = Modifier.height(if (sameGroupAsPrev) 3.dp else 9.dp))
                            }

                            ChatMessageBubble(
                                message = msg,
                                maxBubbleWidth = bubbleMaxWidth,
                                isDmMode = selectedMember != null,
                                hideSenderHeader = sameGroupAsPrev || selectedMember != null,
                                showAvatar = !msg.isMine && !sameGroupAsPrev && selectedMember == null,
                                isPlayingVoice = playingMessageId == msg.packet.messageId,
                                onPlayVoice = { b64 -> onTogglePlayVoice(msg.packet.messageId, b64) },
                                onOpenImage = onOpenImage,
                                onOpenLocation = onOpenLocation
                            )
                        }
                    }
                }
            }
        }

        // Compact Spacious Liquid Glass Composer Bar
        Surface(
            color = colors.glassBar,
            border = BorderStroke(1.dp, colors.hairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (isRecordingVoice) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.sosBg)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(colors.sosRed, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "อัดเสียง 0:%02d".format(recordingSeconds),
                            color = colors.sosRed,
                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                            maxLines = 1
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = onCancelVoiceRecord,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text("ยกเลิก")
                        }
                        Button(
                            onClick = onStopVoiceRecord,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.sosRed),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text("ส่งเสียง", fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }
            } else {
                val accent = if (selectedMember != null) colors.dmPurple else colors.tealPrimary
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TactileCard(
                        onClick = { imagePicker.launch("image/*") },
                        modifier = Modifier.size(42.dp),
                        containerColor = colors.surfaceMuted,
                        shadowElevation = 0.dp,
                        shape = CircleShape
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Image, contentDescription = "แนบรูปภาพ", tint = accent, modifier = Modifier.size(22.dp))
                        }
                    }

                    // Compact custom pill BasicTextField (42dp tall, grows up to 4 lines cleanly)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(colors.surfaceMuted)
                            .border(1.dp, colors.hairline, RoundedCornerShape(22.dp))
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (inputText.isEmpty()) {
                            Text(
                                text = if (selectedMember != null) "พิมพ์ส่วนตัวถึง ${selectedMember.nickname}..."
                                else "พิมพ์ข้อความ...",
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.textTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
                            cursorBrush = SolidColor(accent),
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (inputText.isBlank()) {
                        TactileCard(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context, Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) onStartVoiceRecord()
                                else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            modifier = Modifier.size(44.dp),
                            containerColor = accent,
                            borderColor = Color.Transparent,
                            shape = CircleShape
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Mic, contentDescription = "อัดคลิปเสียง", tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                        }
                    } else {
                        TactileCard(
                            onClick = {
                                onSendText(inputText)
                                inputText = ""
                            },
                            modifier = Modifier.size(44.dp),
                            containerColor = accent,
                            borderColor = Color.Transparent,
                            shape = CircleShape
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "ส่งข้อความ", tint = Color.White, modifier = Modifier.size(21.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WalkieTalkieTabContent(
    members: List<FamilyMember>,
    selectedTargetId: String?,
    connectedNearbyCount: Int,
    isTransmitting: Boolean,
    isFallbackRecording: Boolean,
    elapsedSeconds: Int,
    audioLevel: Float,
    incomingSpeaker: IncomingSpeaker?,
    isMuted: Boolean,
    onSelectChannel: (String?) -> Unit,
    onPressPtt: () -> Unit,
    onReleasePtt: () -> Unit,
    onToggleMute: (Boolean) -> Unit
) {
    val colors = BaanTheme.colors
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val activeTalking = isTransmitting || isFallbackRecording
    val selectedMember = members.firstOrNull { it.deviceId == selectedTargetId }

    val currentOnPressPtt by rememberUpdatedState(onPressPtt)
    val currentOnReleasePtt by rememberUpdatedState(onReleasePtt)

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    val buttonScale by animateFloatAsState(
        targetValue = if (activeTalking) EmilMotion.PRESS_SCALE else 1f,
        animationSpec = tween(EmilMotion.PRESS_MS, easing = EmilMotion.EaseOut),
        label = "ptt_press_scale"
    )
    val haloScale by animateFloatAsState(
        targetValue = if (activeTalking) 1.06f + (audioLevel * 0.24f) else 1f,
        animationSpec = tween(140, easing = EmilMotion.EaseOut),
        label = "ptt_halo"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                val isSelected = selectedTargetId == null
                TactileCard(
                    onClick = { onSelectChannel(null) },
                    containerColor = if (isSelected) colors.radioAmber else colors.surface,
                    shape = RoundedCornerShape(50)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Groups,
                            contentDescription = null,
                            tint = if (isSelected) Color.White else colors.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            "พูดกับทั้งบ้าน",
                            color = if (isSelected) Color.White else colors.textPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
            items(members, key = { it.deviceId }) { member ->
                val isSelected = selectedTargetId == member.deviceId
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
                    else -> colors.offlineDot.copy(alpha = 0.30f)
                }
                TactileCard(
                    onClick = { onSelectChannel(member.deviceId) },
                    containerColor = chipBg,
                    borderColor = chipBorder,
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 7.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MemberAvatar(member.nickname, size = 30.dp, onlineStatus = member.onlineStatus)
                        Spacer(modifier = Modifier.width(7.dp))
                        Column {
                            Text(
                                member.nickname,
                                color = if (isSelected) Color.White else colors.textPrimary,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 110.dp)
                            )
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
        }

        Spacer(modifier = Modifier.height(16.dp))

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (connectedNearbyCount > 0) colors.safeBg else colors.radioBg,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = if (connectedNearbyCount > 0)
                    "พร้อมพูดสด • เจอคนในบ้านใกล้ตัว $connectedNearbyCount เครื่อง"
                else
                    "ยังไม่เจอเครื่องใกล้ตัว • กดพูดแล้วปล่อยจะส่งเป็นคลิปเสียงแทน",
                color = if (connectedNearbyCount > 0) colors.safeGreen else colors.radioOnBg,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Overflow-proof Tactile Push-to-Talk Circle
        Box(
            modifier = Modifier.size(246.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(220.dp)
                    .scale(haloScale)
                    .background(
                        color = when {
                            activeTalking -> colors.sosRed.copy(alpha = 0.22f)
                            selectedMember != null -> colors.dmPurple.copy(alpha = 0.16f)
                            else -> colors.radioAmber.copy(alpha = 0.18f)
                        },
                        shape = CircleShape
                    )
            )

            Surface(
                modifier = Modifier
                    .size(204.dp)
                    .scale(buttonScale)
                    .clip(CircleShape)
                    .pointerInput(selectedTargetId) {
                        detectTapGestures(
                            onPress = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context, Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (!granted) {
                                    micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    return@detectTapGestures
                                }
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                currentOnPressPtt()
                                try {
                                    tryAwaitRelease()
                                } finally {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentOnReleasePtt()
                                }
                            }
                        )
                    },
                shape = CircleShape,
                color = when {
                    activeTalking -> colors.sosRed
                    selectedMember != null -> colors.dmPurple
                    else -> colors.radioAmber
                },
                shadowElevation = if (activeTalking || colors.isDark) 2.dp else 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "กดค้างเพื่อพูด",
                        tint = Color.White,
                        modifier = Modifier.size(52.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (activeTalking) "0:%02d".format(elapsedSeconds) else "กดค้างเพื่อพูด",
                        color = Color.White,
                        style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = if (activeTalking) "ปล่อยมือเมื่อจบ"
                        else if (selectedMember != null) "ถึง: ${selectedMember.nickname}"
                        else "ช่องรวมทั้งบ้าน",
                        color = Color.White.copy(alpha = 0.92f),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        if (incomingSpeaker != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.safeBg,
                border = BorderStroke(1.5.dp, colors.safeGreen),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = colors.safeGreen)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${incomingSpeaker.senderName} กำลังพูดอยู่...",
                        color = colors.safeGreen,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        TactileCard(
            onClick = { onToggleMute(!isMuted) },
            modifier = Modifier.fillMaxWidth(),
            containerColor = colors.surface
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .background(if (isMuted) colors.sosBg else colors.safeBg, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = null,
                        tint = if (isMuted) colors.sosRed else colors.safeGreen
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isMuted) "ปิดเสียงรับวิทยุอยู่" else "เปิดลำโพงรับเสียงอัตโนมัติ",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary
                    )
                    Text(
                        text = if (isMuted) "แตะเพื่อเปิดรับเสียงพูดจากคนในบ้าน"
                        else "รับเสียงได้แม้พับแอปหรือปิดหน้าจอ",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun EmergencyTabContent(
    fontPreset: AppFontScalePreset,
    latestSafetyUpdates: List<StoredMessage>,
    onSendSafe: () -> Unit,
    onOpenSosConfirm: () -> Unit,
    onOpenLocation: (Double, Double, String) -> Unit
) {
    val colors = BaanTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Flexible-height Safe Card (heightIn min = 84dp -> NEVER clips at any font scale!)
        TactileCard(
            onClick = onSendSafe,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 84.dp),
            containerColor = colors.safeGreen,
            borderColor = Color.Transparent,
            shadowElevation = 3.dp,
            shape = RoundedCornerShape(18.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color.White.copy(alpha = 0.2f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ฉันปลอดภัยดี",
                        color = Color.White,
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "กด 1 ครั้ง แจ้งพิกัดและแบตให้ทุกคนสบายใจ",
                        color = Color.White.copy(alpha = 0.92f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        // Flexible-height SOS Card (heightIn min = 84dp -> NEVER clips!)
        TactileCard(
            onClick = onOpenSosConfirm,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 84.dp),
            containerColor = colors.sosRed,
            borderColor = Color.Transparent,
            shadowElevation = 3.dp,
            shape = RoundedCornerShape(18.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color.White.copy(alpha = 0.2f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ขอความช่วยเหลือ (SOS)",
                        color = Color.White,
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "ส่งแจ้งเตือนด่วนพร้อมพิกัดแม้ไม่มีอินเทอร์เน็ต",
                        color = Color.White.copy(alpha = 0.92f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = "สถานะล่าสุดของคนในบ้าน",
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary
        )

        ReadableContentScale(preset = fontPreset) {
            if (latestSafetyUpdates.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.hairline)
                ) {
                    Text(
                        text = "ยังไม่มีการแจ้งสถานะ ปลอดภัยดี หรือ SOS\nเมื่อคนในบ้านกดปุ่มด้านบน รายชื่อและพิกัดจะมาแสดงที่นี่",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    latestSafetyUpdates.forEach { msg ->
                        SafetyCard(message = msg, onOpenLocation = onOpenLocation)
                    }
                }
            }
        }
    }
}

@Composable
private fun SafetyCard(
    message: StoredMessage,
    onOpenLocation: (Double, Double, String) -> Unit
) {
    val colors = BaanTheme.colors
    val packet = message.packet
    val isSos = packet.type == PacketType.SOS
    val bg = if (isSos) colors.sosBg else colors.safeBg
    val accent = if (isSos) colors.sosRed else colors.safeGreen
    val timeText = remember(packet.timestampMs) { formatSmartThaiTime(packet.timestampMs) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = bg,
        border = BorderStroke(1.5.dp, accent.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    MemberAvatar(packet.senderName, size = 32.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = packet.senderName,
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isSos) "SOS ขอความช่วยเหลือ" else "ปลอดภัยดี",
                            style = MaterialTheme.typography.labelMedium,
                            color = accent,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = colors.textSecondary
                )
            }

            if (!packet.text.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(packet.text, style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary)
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (packet.batteryPct != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.BatteryStd, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.textSecondary)
                            Text(
                                text = "${packet.batteryPct}%",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = colors.textSecondary
                            )
                        }
                    }
                    if (packet.lat != null && packet.lng != null) {
                        OutlinedButton(
                            onClick = { onOpenLocation(packet.lat, packet.lng, packet.senderName) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.heightIn(min = 34.dp)
                        ) {
                            Icon(Icons.Default.LocationOn, contentDescription = null, modifier = Modifier.size(15.dp), tint = accent)
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("ดูแผนที่", color = accent, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                DeliveryLabel(message.deliverySource)
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: StoredMessage,
    maxBubbleWidth: androidx.compose.ui.unit.Dp,
    isDmMode: Boolean,
    hideSenderHeader: Boolean,
    showAvatar: Boolean,
    isPlayingVoice: Boolean,
    onPlayVoice: (String) -> Unit,
    onOpenImage: (String) -> Unit,
    onOpenLocation: (Double, Double, String) -> Unit
) {
    val colors = BaanTheme.colors
    val packet = message.packet
    if (packet.type == PacketType.SOS || packet.type == PacketType.SAFE) {
        SafetyCard(message = message, onOpenLocation = onOpenLocation)
        return
    }

    val timeText = remember(packet.timestampMs) { formatSmartThaiTime(packet.timestampMs) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.isMine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        if (!message.isMine && !isDmMode) {
            if (showAvatar) {
                MemberAvatar(packet.senderName, size = 28.dp)
            } else {
                Spacer(modifier = Modifier.width(28.dp))
            }
            Spacer(modifier = Modifier.width(6.dp))
        }

        val myBg = if (isDmMode) colors.dmPurple else colors.tealPrimary
        val bubbleBg = if (message.isMine) myBg else colors.surface
        val textColor = if (message.isMine) Color.White else colors.textPrimary
        val subColor = if (message.isMine) Color.White.copy(alpha = 0.80f) else colors.textSecondary

        Surface(
            modifier = Modifier.widthIn(max = maxBubbleWidth),
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (message.isMine) 18.dp else 5.dp,
                bottomEnd = if (message.isMine) 5.dp else 18.dp
            ),
            color = bubbleBg,
            shadowElevation = if (message.isMine || colors.isDark) 0.dp else 1.dp,
            border = if (message.isMine) null else BorderStroke(1.dp, colors.hairline)
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (!message.isMine && !hideSenderHeader) {
                    Text(
                        text = packet.senderName,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isDmMode) colors.dmPurple else colors.tealPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                }

                when (packet.type) {
                    PacketType.IMAGE -> {
                        val bmp = remember(packet.mediaBase64) {
                            packet.mediaBase64?.let { MediaHelper.decodeBase64ToBitmap(it) }
                        }
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "รูปภาพ",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(176.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { packet.mediaBase64?.let(onOpenImage) },
                                contentScale = ContentScale.Crop
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                        if (!packet.text.isNullOrBlank()) {
                            Text(packet.text, color = textColor, style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    PacketType.VOICE -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (message.isMine) Color.White.copy(alpha = 0.18f)
                                    else if (isDmMode) colors.dmBg else colors.tealSoft
                                )
                                .clickable { packet.mediaBase64?.let(onPlayVoice) }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Icon(
                                imageVector = if (isPlayingVoice) Icons.Default.Stop else Icons.Default.PlayArrow,
                                contentDescription = "เล่นเสียง",
                                tint = if (message.isMine) Color.White else if (isDmMode) colors.dmPurple else colors.tealDark,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isPlayingVoice) "กำลังเล่น..." else "ฟังเสียง (${packet.durationSec ?: 1} วิ)",
                                color = if (message.isMine) Color.White else if (isDmMode) colors.dmPurple else colors.tealDark,
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum")
                            )
                        }
                    }

                    else -> {
                        Text(
                            text = packet.text.orEmpty(),
                            color = textColor,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }

                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = subColor
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    DeliveryLabel(message.deliverySource, lightOnDark = message.isMine)
                }
            }
        }
    }
}

@Composable
private fun DeliveryLabel(source: DeliverySource, lightOnDark: Boolean = false) {
    val colors = BaanTheme.colors
    val label = when (source) {
        DeliverySource.LOCAL_PENDING -> "รอส่ง"
        DeliverySource.BLE_MESH -> "บลูทูธ"
        DeliverySource.GNC_MESH -> "ใกล้ตัว"
        DeliverySource.NOSTR_RELAY -> "ออนไลน์"
        DeliverySource.BOTH -> "ครบแล้ว"
    }
    val tint = when {
        lightOnDark -> Color.White.copy(alpha = 0.82f)
        source == DeliverySource.LOCAL_PENDING -> colors.radioAmber
        source == DeliverySource.NOSTR_RELAY -> colors.nostrBlue
        else -> colors.safeGreen
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (source == DeliverySource.LOCAL_PENDING) {
            Icon(Icons.Default.Schedule, contentDescription = null, tint = tint, modifier = Modifier.size(12.dp))
            Spacer(modifier = Modifier.width(2.dp))
        }
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = tint, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun OemStandbyWizardDialog(
    batteryUnrestricted: Boolean,
    onRequestBatteryExemption: () -> Unit,
    onOpenOemSettings: () -> Unit,
    onComplete: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = BaanTheme.colors
    val profile = remember { com.baanlink.app.service.OemPowerHelper.currentDeviceProfile() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        shape = RoundedCornerShape(22.dp),
        icon = {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .background(colors.tealSoft, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Shield,
                    contentDescription = null,
                    tint = colors.tealPrimary,
                    modifier = Modifier.size(28.dp)
                )
            }
        },
        title = {
            Text(
                text = "ตั้งค่ากันแอปหลับ (${profile.brandDisplayName})",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "เพื่อให้เครื่องนี้พร้อมรับวิทยุ ว.2, ข้อความ และ SOS ตลอดเวลาแม้พับแอปหรือเคลียร์แอป (ตั้งค่าเพียงครั้งเดียว)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )

                // Step 1: Standard Android Unrestricted Battery
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (batteryUnrestricted) colors.safeBg else colors.surfaceMuted,
                    border = BorderStroke(1.dp, if (batteryUnrestricted) colors.safeGreen.copy(alpha = 0.4f) else colors.hairline)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (batteryUnrestricted) "✓ ขั้นตอนที่ 1: อนุญาตทำงานเบื้องหลังแล้ว" else "ขั้นตอนที่ 1: อนุญาตทำงานเบื้องหลัง (Android)",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (batteryUnrestricted) colors.safeGreen else colors.textPrimary
                        )
                        if (!batteryUnrestricted) {
                            Button(
                                onClick = onRequestBatteryExemption,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = colors.tealPrimary)
                            ) {
                                Text("กดอนุญาตตอนนี้", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Step 2: Brand-specific OEM Power Killer Bypass (HONOR / Xiaomi / OPPO / vivo / Samsung)
                if (profile.needsExtraOemStep) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.radioBg,
                        border = BorderStroke(1.dp, colors.radioAmber.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "ขั้นตอนที่ 2: ตั้งค่าเฉพาะรุ่น ${profile.brandDisplayName}",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.radioOnBg
                            )
                            Text(
                                text = profile.summaryReason,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.radioOnBg
                            )
                            profile.stepsThai.forEachIndexed { idx, step ->
                                Text(
                                    text = "${idx + 1}) $step",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(
                                onClick = onOpenOemSettings,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = colors.radioAmber)
                            ) {
                                Text(
                                    text = profile.actionButtonLabel,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onComplete,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.safeGreen),
                modifier = Modifier.heightIn(min = 44.dp)
            ) {
                Text("ตั้งค่าเสร็จแล้ว", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("ไว้ทีหลัง")
            }
        }
    )
}

