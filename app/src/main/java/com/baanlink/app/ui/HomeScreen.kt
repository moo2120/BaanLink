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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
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
import com.baanlink.app.model.AppUpdateInfo
import com.baanlink.app.model.DeliverySource
import com.baanlink.app.model.FamilyConfig
import com.baanlink.app.model.FamilyMember
import com.baanlink.app.model.PacketType
import com.baanlink.app.model.PeerInfo
import com.baanlink.app.model.RadioHealth
import com.baanlink.app.model.RelayStatus
import com.baanlink.app.model.StoredMessage
import com.baanlink.app.service.UpdateCheckState
import com.baanlink.app.ui.theme.BaanColors
import com.baanlink.app.ui.theme.EmilMotion

private enum class MainTab(val label: String, val icon: ImageVector) {
    CHAT("แชท", Icons.AutoMirrored.Filled.Chat),
    RADIO("วิทยุ ว.2", Icons.Default.RecordVoiceOver),
    EMERGENCY("ฉุกเฉิน", Icons.Default.Shield)
}

@Composable
fun HomeScreen(
    config: FamilyConfig,
    messages: List<StoredMessage>,
    latestSafetyUpdates: List<StoredMessage>,
    members: List<FamilyMember>,
    selectedTargetId: String?,
    unreadCounts: Map<String, Int>,
    peers: List<PeerInfo>,
    relays: List<RelayStatus>,
    radioHealth: RadioHealth,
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
    onRequestPermissions: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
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
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var activeTab by remember { mutableStateOf(MainTab.CHAT) }
    var showSettings by remember { mutableStateOf(false) }
    var showSosDialog by remember { mutableStateOf(false) }
    var sosNote by remember { mutableStateOf("") }
    var fullscreenImageBase64 by remember { mutableStateOf<String?>(null) }
    var dismissedBatteryHint by remember { mutableStateOf(false) }

    val connectedPeers = peers.count { it.connected }
    val connectedRelays = relays.count { it.connected }
    val totalChatUnread = unreadCounts.values.sum()

    LaunchedEffect(statusBanner) {
        if (statusBanner != null) {
            snackbarHostState.showSnackbar(statusBanner)
            onClearBanner()
        }
    }

    Scaffold(
        containerColor = BaanColors.Canvas,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BaanColors.Surface)
                    .statusBarsPadding()
            ) {
                // Clean, calm, jargon-free top bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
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
                            style = MaterialTheme.typography.headlineSmall,
                            color = BaanColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        val (dotColor, humanStatus) = when {
                            !radioHealth.bluetoothOn && connectedRelays == 0 ->
                                BaanColors.SosRed to "บลูทูธปิดอยู่ • แตะเพื่อดูวิธีเปิด"
                            connectedPeers > 0 && connectedRelays > 0 ->
                                BaanColors.SafeGreen to "พร้อมสื่อสาร • ใกล้ตัว $connectedPeers เครื่อง + ออนไลน์"
                            connectedPeers > 0 ->
                                BaanColors.SafeGreen to "โหมดไร้เน็ต • เจอคนในบ้าน $connectedPeers เครื่อง"
                            connectedRelays > 0 ->
                                BaanColors.NostrBlue to "ออนไลน์ • พร้อมส่งข้อความข้ามพื้นที่"
                            else ->
                                BaanColors.RadioAmber to "กำลังหาสัญญาณคนในบ้านใกล้ตัว..."
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .background(dotColor, CircleShape)
                            )
                            Spacer(modifier = Modifier.width(7.dp))
                            Text(
                                text = humanStatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = BaanColors.TextSecondary,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    TactileCard(
                        onClick = { showSettings = true },
                        containerColor = BaanColors.SurfaceMuted,
                        shadowElevation = 0.dp,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "ตั้งค่าและ QR",
                                tint = BaanColors.TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "ตั้งค่า",
                                style = MaterialTheme.typography.labelLarge,
                                color = BaanColors.TextPrimary
                            )
                        }
                    }
                }

                // Hairline divider
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(BaanColors.Hairline)
                )

                // Live incoming Walkie-Talkie banner (shows on any tab!)
                AnimatedVisibility(
                    visible = incomingSpeaker != null,
                    enter = expandVertically(tween(EmilMotion.ENTER_MS, easing = EmilMotion.EaseOut)) + fadeIn(tween(180)),
                    exit = shrinkVertically(tween(180, easing = EmilMotion.EaseOut)) + fadeOut(tween(140))
                ) {
                    val speaker = incomingSpeaker
                    if (speaker != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(BaanColors.SafeGreen)
                                .clickable { activeTab = MainTab.RADIO }
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = Color.White)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "${speaker.senderName} กำลังพูดผ่านวิทยุ${if (speaker.isPrivate) " (ส่วนตัว)" else ""}...",
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleSmall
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

                // GitHub Auto-Update Banner (only shown when a newer release exists!)
                UpdateBanner(
                    state = updateState,
                    onDownload = onDownloadUpdate,
                    onInstall = onInstallDownloadedApk,
                    onDismiss = onDismissUpdate
                )

                // Permissions banner (only if missing)
                if (missingPermissions) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(BaanColors.RadioBg)
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "อนุญาตสิทธิ์บลูทูธและพิกัด เพื่อให้สื่อสารตอนไร้เน็ตได้",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF92400E),
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = onRequestPermissions,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = BaanColors.RadioAmber),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text("อนุญาต", fontWeight = FontWeight.Bold)
                        }
                    }
                } else if (!radioHealth.batteryUnrestricted && !dismissedBatteryHint) {
                    // 1-tap Battery Unrestricted banner so background Walkie-Talkie never gets frozen
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(BaanColors.TealSoft)
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "เปิดสิทธิ์รับเสียงวิทยุ ว.2 และ SOS ตอนปิดหน้าจอ",
                            style = MaterialTheme.typography.bodySmall,
                            color = BaanColors.TealDark,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Button(
                                onClick = onRequestBatteryExemption,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = BaanColors.TealPrimary),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("เปิดใช้งาน", fontWeight = FontWeight.Bold)
                            }
                            IconButton(
                                onClick = { dismissedBatteryHint = true },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "ซ่อน", tint = BaanColors.TealDark, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BaanColors.Surface)
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(BaanColors.Hairline)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MainTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        val accent = when (tab) {
                            MainTab.CHAT -> BaanColors.TealPrimary
                            MainTab.RADIO -> BaanColors.RadioAmber
                            MainTab.EMERGENCY -> BaanColors.SosRed
                        }
                        val softBg = when (tab) {
                            MainTab.CHAT -> BaanColors.TealSoft
                            MainTab.RADIO -> BaanColors.RadioBg
                            MainTab.EMERGENCY -> BaanColors.SosBg
                        }
                        val badge = if (tab == MainTab.CHAT && totalChatUnread > 0) totalChatUnread else 0

                        TactileCard(
                            onClick = { activeTab = tab },
                            modifier = Modifier
                                .weight(1f)
                                .height(62.dp),
                            containerColor = if (selected) softBg else Color.Transparent,
                            borderColor = if (selected) accent.copy(alpha = 0.25f) else Color.Transparent,
                            shadowElevation = 0.dp,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box {
                                        Icon(
                                            imageVector = tab.icon,
                                            contentDescription = tab.label,
                                            tint = if (selected) accent else BaanColors.TextSecondary,
                                            modifier = Modifier.size(26.dp)
                                        )
                                        if (badge > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .background(BaanColors.SosRed, CircleShape)
                                                    .padding(horizontal = 5.dp, vertical = 1.dp)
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
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = tab.label,
                                        color = if (selected) accent else BaanColors.TextSecondary,
                                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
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
                fadeIn(tween(180, easing = EmilMotion.EaseOut)) togetherWith
                    fadeOut(tween(130, easing = EmilMotion.EaseOut))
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

    if (showSosDialog) {
        AlertDialog(
            onDismissRequest = { showSosDialog = false },
            containerColor = BaanColors.Surface,
            shape = RoundedCornerShape(22.dp),
            icon = {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .background(BaanColors.SosBg, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = BaanColors.SosRed, modifier = Modifier.size(32.dp))
                }
            },
            title = {
                Text(
                    "ยืนยันส่งสัญญาณ SOS?",
                    color = BaanColors.SosRed,
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Column {
                    Text(
                        "ระบบจะส่งแจ้งเตือนเสียงดังพร้อมพิกัดและระดับแบตเตอรี่ไปหาทุกคนในบ้านทันที",
                        style = MaterialTheme.typography.bodyLarge,
                        color = BaanColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    OutlinedTextField(
                        value = sosNote,
                        onValueChange = { sosNote = it },
                        placeholder = { Text("บอกสั้นๆ เช่น หกล้ม, ไฟดับ (ไม่บังคับ)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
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
                    modifier = Modifier.height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BaanColors.SosRed)
                ) {
                    Text("ส่ง SOS ทันที", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSosDialog = false },
                    modifier = Modifier.height(50.dp)
                ) {
                    Text("ยกเลิก", fontSize = 16.sp)
                }
            }
        )
    }

    if (showSettings) {
        NetworkSettingsSheet(
            config = config,
            peers = peers,
            relays = relays,
            radioHealth = radioHealth,
            updateState = updateState,
            apkServerUrl = apkServerUrl,
            onSelectDirectChat = { deviceId ->
                onSelectChannel(deviceId)
                activeTab = MainTab.CHAT
            },
            onRequestBatteryExemption = onRequestBatteryExemption,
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
private fun UpdateBanner(
    state: UpdateCheckState,
    onDownload: (AppUpdateInfo) -> Unit,
    onInstall: () -> Unit,
    onDismiss: () -> Unit
) {
    when (state) {
        is UpdateCheckState.Available -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BaanColors.NostrBg)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = BaanColors.NostrBlue)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "มีเวอร์ชันใหม่ v${state.info.versionName} พร้อมแล้ว",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = BaanColors.NostrBlue
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { onDownload(state.info) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BaanColors.NostrBlue),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("อัปเดตเลย", fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "ปิด", tint = BaanColors.NostrBlue, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        is UpdateCheckState.Downloading -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BaanColors.NostrBg)
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "กำลังดาวน์โหลดเวอร์ชัน v${state.info.versionName}... ${state.progressPct}%",
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = BaanColors.NostrBlue
                )
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { state.progressPct / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = BaanColors.NostrBlue
                )
            }
        }

        is UpdateCheckState.ReadyToInstall -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BaanColors.SafeBg)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "ดาวน์โหลด v${state.info.versionName} เสร็จแล้ว",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = BaanColors.SafeGreen
                )
                Button(
                    onClick = onInstall,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BaanColors.SafeGreen)
                ) {
                    Text("ติดตั้งตอนนี้", fontWeight = FontWeight.Bold)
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
    onOpenLocation: (Double, Double, String) -> Unit
) {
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

    Column(modifier = Modifier.fillMaxSize()) {
        // Recipient selector strip (Big, friendly 46dp pills)
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .background(BaanColors.Surface)
                .padding(vertical = 10.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                val isSelected = selectedTargetId == null
                val unread = unreadCounts[BaanLinkViewModel.CHANNEL_GROUP] ?: 0
                TactileCard(
                    onClick = { onSelectChannel(null) },
                    containerColor = if (isSelected) BaanColors.TealPrimary else BaanColors.SurfaceMuted,
                    borderColor = Color.Transparent,
                    shadowElevation = if (isSelected) 2.dp else 0.dp,
                    shape = RoundedCornerShape(50)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Groups,
                            contentDescription = null,
                            tint = if (isSelected) Color.White else BaanColors.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (unread > 0) "ทั้งบ้าน ($unread)" else "ทั้งบ้าน",
                            color = if (isSelected) Color.White else BaanColors.TextPrimary,
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            items(members, key = { it.deviceId }) { member ->
                val isSelected = selectedTargetId == member.deviceId
                val unread = unreadCounts[member.deviceId] ?: 0
                TactileCard(
                    onClick = { onSelectChannel(member.deviceId) },
                    containerColor = if (isSelected) BaanColors.DmPurple else BaanColors.SurfaceMuted,
                    borderColor = Color.Transparent,
                    shadowElevation = if (isSelected) 2.dp else 0.dp,
                    shape = RoundedCornerShape(50)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MemberAvatar(
                            name = member.nickname,
                            size = 30.dp,
                            isOnline = member.isNearbyOnline
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (unread > 0) "${member.nickname} ($unread)" else member.nickname,
                            color = if (isSelected) Color.White else BaanColors.TextPrimary,
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Direct message indicator banner
        if (selectedMember != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BaanColors.DmBg)
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = BaanColors.DmPurple, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "แชทส่วนตัวกับ ${selectedMember.nickname}",
                        color = BaanColors.DmPurple,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "กลับไปห้องทั้งบ้าน",
                    color = BaanColors.DmPurple,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelectChannel(null) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        // Chat message list
        Box(modifier = Modifier.weight(1f)) {
            if (messages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = BaanColors.Surface,
                        shadowElevation = 2.dp,
                        border = BorderStroke(1.dp, BaanColors.Hairline)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (selectedMember != null) "เริ่มคุยส่วนตัวกับ ${selectedMember.nickname}"
                                else "ยินดีต้อนรับสู่ \"${config.familyName}\"",
                                style = MaterialTheme.typography.titleLarge,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = if (selectedMember != null)
                                    "ส่งข้อความ รูปภาพ หรือคลิปเสียงด้านล่างได้เลย\nข้อความนี้จะเห็นเฉพาะคุณกับ ${selectedMember.nickname} เท่านั้น"
                                else
                                    "1. กดปุ่ม \"ตั้งค่า\" มุมขวาบน เพื่อเปิด QR ให้คนในบ้านสแกน\n2. ส่งข้อความ รูป หรือคลิปเสียงได้ทั้งตอนมีเน็ตและไม่มีเน็ต\n3. กดแถบ \"วิทยุ ว.2\" ด้านล่าง เพื่อพูดสดเหมือนวิทยุสื่อสาร",
                                style = MaterialTheme.typography.bodyLarge,
                                color = BaanColors.TextSecondary,
                                textAlign = if (selectedMember != null) TextAlign.Center else TextAlign.Start
                            )
                            if (selectedMember == null) {
                                Spacer(modifier = Modifier.height(18.dp))
                                Button(
                                    onClick = onOpenSettings,
                                    modifier = Modifier.height(50.dp),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text("เปิด QR เชิญคนในบ้าน", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(messages, key = { it.packet.messageId }) { msg ->
                        ChatMessageBubble(
                            message = msg,
                            isDmMode = selectedMember != null,
                            isPlayingVoice = playingMessageId == msg.packet.messageId,
                            onPlayVoice = { b64 -> onTogglePlayVoice(msg.packet.messageId, b64) },
                            onOpenImage = onOpenImage,
                            onOpenLocation = onOpenLocation
                        )
                    }
                }
            }
        }

        // Clean spacious bottom composer
        Surface(
            color = BaanColors.Surface,
            shadowElevation = 3.dp,
            border = BorderStroke(1.dp, BaanColors.Hairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (isRecordingVoice) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BaanColors.SosBg)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .background(BaanColors.SosRed, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "กำลังอัดเสียง 0:%02d".format(recordingSeconds),
                            color = BaanColors.SosRed,
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum")
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onCancelVoiceRecord, shape = RoundedCornerShape(12.dp)) {
                            Text("ยกเลิก", fontSize = 15.sp)
                        }
                        Button(
                            onClick = onStopVoiceRecord,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = BaanColors.SosRed)
                        ) {
                            Text("ส่งเสียง", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                val accent = if (selectedMember != null) BaanColors.DmPurple else BaanColors.TealPrimary
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TactileCard(
                        onClick = { imagePicker.launch("image/*") },
                        modifier = Modifier.size(50.dp),
                        containerColor = BaanColors.SurfaceMuted,
                        shadowElevation = 0.dp,
                        shape = CircleShape
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Image, contentDescription = "แนบรูปภาพ", tint = accent, modifier = Modifier.size(24.dp))
                        }
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Text(
                                text = if (selectedMember != null) "พิมพ์ถึง ${selectedMember.nickname}..."
                                else "พิมพ์ข้อความ...",
                                fontSize = 16.sp
                            )
                        },
                        textStyle = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                        maxLines = 3,
                        shape = RoundedCornerShape(24.dp)
                    )

                    if (inputText.isBlank()) {
                        TactileCard(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context, Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) onStartVoiceRecord()
                                else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            modifier = Modifier.size(52.dp),
                            containerColor = accent,
                            borderColor = Color.Transparent,
                            shape = CircleShape
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Mic, contentDescription = "อัดคลิปเสียง", tint = Color.White, modifier = Modifier.size(25.dp))
                            }
                        }
                    } else {
                        TactileCard(
                            onClick = {
                                onSendText(inputText)
                                inputText = ""
                            },
                            modifier = Modifier.size(52.dp),
                            containerColor = accent,
                            borderColor = Color.Transparent,
                            shape = CircleShape
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "ส่งข้อความ", tint = Color.White, modifier = Modifier.size(24.dp))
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
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val activeTalking = isTransmitting || isFallbackRecording
    val selectedMember = members.firstOrNull { it.deviceId == selectedTargetId }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    val buttonScale by animateFloatAsState(
        targetValue = if (activeTalking) EmilMotion.PRESS_SCALE else 1f,
        animationSpec = tween(EmilMotion.PRESS_MS, easing = EmilMotion.EaseOut),
        label = "ptt_press_scale"
    )
    val haloScale by animateFloatAsState(
        targetValue = if (activeTalking) 1.06f + (audioLevel * 0.25f) else 1f,
        animationSpec = tween(140, easing = EmilMotion.EaseOut),
        label = "ptt_halo"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Channel selector
        Text(
            text = "เลือกผู้รับเสียงวิทยุ",
            style = MaterialTheme.typography.labelLarge,
            color = BaanColors.TextSecondary,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                val isSelected = selectedTargetId == null
                TactileCard(
                    onClick = { onSelectChannel(null) },
                    containerColor = if (isSelected) BaanColors.RadioAmber else BaanColors.Surface,
                    shape = RoundedCornerShape(50)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Groups,
                            contentDescription = null,
                            tint = if (isSelected) Color.White else BaanColors.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            "พูดกับทั้งบ้าน",
                            color = if (isSelected) Color.White else BaanColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            items(members, key = { it.deviceId }) { member ->
                val isSelected = selectedTargetId == member.deviceId
                TactileCard(
                    onClick = { onSelectChannel(member.deviceId) },
                    containerColor = if (isSelected) BaanColors.DmPurple else BaanColors.Surface,
                    shape = RoundedCornerShape(50)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MemberAvatar(member.nickname, size = 30.dp, isOnline = member.isNearbyOnline)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            member.nickname,
                            color = if (isSelected) Color.White else BaanColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Readiness pill
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (connectedNearbyCount > 0) BaanColors.SafeBg else BaanColors.RadioBg
        ) {
            Text(
                text = if (connectedNearbyCount > 0)
                    "พร้อมพูดสด • เจอคนในบ้านใกล้ตัว $connectedNearbyCount เครื่อง"
                else
                    "ยังไม่เจอเครื่องใกล้ตัว • กดพูดแล้วปล่อยจะส่งเป็นคลิปเสียงให้แทน",
                color = if (connectedNearbyCount > 0) BaanColors.SafeGreen else Color(0xFF92400E),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }

        Spacer(modifier = Modifier.height(26.dp))

        // GIANT tactile Push-to-Talk button
        Box(
            modifier = Modifier.size(250.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(220.dp)
                    .scale(haloScale)
                    .background(
                        color = when {
                            activeTalking -> BaanColors.SosRed.copy(alpha = 0.22f)
                            selectedMember != null -> BaanColors.DmPurple.copy(alpha = 0.14f)
                            else -> BaanColors.RadioAmber.copy(alpha = 0.18f)
                        },
                        shape = CircleShape
                    )
            )

            Surface(
                modifier = Modifier
                    .size(196.dp)
                    .scale(buttonScale)
                    .clip(CircleShape)
                    .pointerInput(selectedTargetId, connectedNearbyCount) {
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
                                onPressPtt()
                                try {
                                    tryAwaitRelease()
                                } finally {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onReleasePtt()
                                }
                            }
                        )
                    },
                shape = CircleShape,
                color = when {
                    activeTalking -> BaanColors.SosRed
                    selectedMember != null -> BaanColors.DmPurple
                    else -> BaanColors.RadioAmber
                },
                shadowElevation = if (activeTalking) 2.dp else 8.dp
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "กดค้างเพื่อพูด",
                        tint = Color.White,
                        modifier = Modifier.size(60.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (activeTalking) "0:%02d".format(elapsedSeconds) else "กดค้างเพื่อพูด",
                        color = Color.White,
                        style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (activeTalking) "ปล่อยมือเมื่อพูดจบ"
                        else if (selectedMember != null) "ถึง: ${selectedMember.nickname}"
                        else "ช่องรวมทั้งบ้าน",
                        color = Color.White.copy(alpha = 0.9f),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        if (incomingSpeaker != null) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = BaanColors.SafeBg,
                border = BorderStroke(1.5.dp, BaanColors.SafeGreen),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = BaanColors.SafeGreen)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${incomingSpeaker.senderName} กำลังพูดอยู่...",
                        color = BaanColors.SafeGreen,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        // Big Speaker Mute / Unmute toggle card
        TactileCard(
            onClick = { onToggleMute(!isMuted) },
            modifier = Modifier.fillMaxWidth(),
            containerColor = BaanColors.Surface
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(if (isMuted) BaanColors.SosBg else BaanColors.SafeBg, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = null,
                            tint = if (isMuted) BaanColors.SosRed else BaanColors.SafeGreen
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (isMuted) "ปิดเสียงรับวิทยุอยู่" else "เปิดลำโพงรับเสียงอัตโนมัติ",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = if (isMuted) "แตะเพื่อเปิดรับเสียงพูดจากคนในบ้าน"
                            else "รับเสียงได้แม้พับแอปหรือปิดหน้าจอ (ประหยัดแบต)",
                            style = MaterialTheme.typography.bodySmall,
                            color = BaanColors.TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmergencyTabContent(
    latestSafetyUpdates: List<StoredMessage>,
    onSendSafe: () -> Unit,
    onOpenSosConfirm: () -> Unit,
    onOpenLocation: (Double, Double, String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // HUGE Safe Check-In Button (92dp tall)
        TactileCard(
            onClick = onSendSafe,
            modifier = Modifier
                .fillMaxWidth()
                .height(94.dp),
            containerColor = BaanColors.SafeGreen,
            borderColor = Color.Transparent,
            shadowElevation = 4.dp,
            shape = RoundedCornerShape(20.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .background(Color.White.copy(alpha = 0.2f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column {
                    Text(
                        text = "ฉันปลอดภัยดี",
                        color = Color.White,
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "กด 1 ครั้ง แจ้งพิกัดและแบตให้ทุกคนสบายใจ",
                        color = Color.White.copy(alpha = 0.9f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        // HUGE SOS Button (94dp tall)
        TactileCard(
            onClick = onOpenSosConfirm,
            modifier = Modifier
                .fillMaxWidth()
                .height(94.dp),
            containerColor = BaanColors.SosRed,
            borderColor = Color.Transparent,
            shadowElevation = 4.dp,
            shape = RoundedCornerShape(20.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .background(Color.White.copy(alpha = 0.2f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column {
                    Text(
                        text = "ขอความช่วยเหลือ (SOS)",
                        color = Color.White,
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "ส่งแจ้งเตือนด่วนพร้อมพิกัดแม้ไม่มีอินเทอร์เน็ต",
                        color = Color.White.copy(alpha = 0.9f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "สถานะล่าสุดของคนในบ้าน",
            style = MaterialTheme.typography.titleMedium,
            color = BaanColors.TextPrimary
        )

        if (latestSafetyUpdates.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = BaanColors.Surface,
                border = BorderStroke(1.dp, BaanColors.Hairline)
            ) {
                Text(
                    text = "ยังไม่มีการแจ้งสถานะ ปลอดภัยดี หรือ SOS\nเมื่อคนในบ้านกดปุ่มด้านบน รายชื่อและพิกัดจะมาแสดงที่นี่ทันที",
                    style = MaterialTheme.typography.bodyMedium,
                    color = BaanColors.TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(22.dp)
                )
            }
        } else {
            latestSafetyUpdates.forEach { msg ->
                SafetyCard(message = msg, onOpenLocation = onOpenLocation)
            }
        }
    }
}

@Composable
private fun SafetyCard(
    message: StoredMessage,
    onOpenLocation: (Double, Double, String) -> Unit
) {
    val packet = message.packet
    val isSos = packet.type == PacketType.SOS
    val bg = if (isSos) BaanColors.SosBg else BaanColors.SafeBg
    val accent = if (isSos) BaanColors.SosRed else BaanColors.SafeGreen
    val timeText = remember(packet.timestampMs) { formatSmartThaiTime(packet.timestampMs) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = bg,
        border = BorderStroke(1.5.dp, accent.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MemberAvatar(packet.senderName, size = 36.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = packet.senderName,
                            style = MaterialTheme.typography.titleMedium,
                            color = BaanColors.TextPrimary
                        )
                        Text(
                            text = if (isSos) "ขอความช่วยเหลือด่วน (SOS)" else "ปลอดภัยดี",
                            style = MaterialTheme.typography.labelLarge,
                            color = accent,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = BaanColors.TextSecondary
                )
            }

            if (!packet.text.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(packet.text, style = MaterialTheme.typography.bodyLarge, color = BaanColors.TextPrimary)
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (packet.batteryPct != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.BatteryStd, contentDescription = null, modifier = Modifier.size(18.dp), tint = BaanColors.TextSecondary)
                            Text(
                                text = "${packet.batteryPct}%",
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                color = BaanColors.TextSecondary
                            )
                        }
                    }
                    if (packet.lat != null && packet.lng != null) {
                        OutlinedButton(
                            onClick = { onOpenLocation(packet.lat, packet.lng, packet.senderName) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Default.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp), tint = accent)
                            Spacer(modifier = Modifier.width(4.dp))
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
    isDmMode: Boolean,
    isPlayingVoice: Boolean,
    onPlayVoice: (String) -> Unit,
    onOpenImage: (String) -> Unit,
    onOpenLocation: (Double, Double, String) -> Unit
) {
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
        if (!message.isMine) {
            MemberAvatar(packet.senderName, size = 34.dp)
            Spacer(modifier = Modifier.width(8.dp))
        }

        val myBg = if (isDmMode) BaanColors.DmPurple else BaanColors.TealPrimary
        val bubbleBg = if (message.isMine) myBg else BaanColors.Surface
        val textColor = if (message.isMine) Color.White else BaanColors.TextPrimary
        val subColor = if (message.isMine) Color.White.copy(alpha = 0.82f) else BaanColors.TextSecondary

        Surface(
            modifier = Modifier.widthIn(max = 285.dp),
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = if (message.isMine) 20.dp else 6.dp,
                bottomEnd = if (message.isMine) 6.dp else 20.dp
            ),
            color = bubbleBg,
            shadowElevation = if (message.isMine) 1.dp else 2.dp,
            border = if (message.isMine) null else BorderStroke(1.dp, BaanColors.Hairline)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                if (!message.isMine) {
                    Text(
                        text = packet.senderName,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (isDmMode) BaanColors.DmPurple else BaanColors.TealPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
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
                                    .height(190.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { packet.mediaBase64?.let(onOpenImage) },
                                contentScale = ContentScale.Crop
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                        if (!packet.text.isNullOrBlank()) {
                            Text(packet.text, color = textColor, style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    PacketType.VOICE -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (message.isMine) Color.White.copy(alpha = 0.18f)
                                    else if (isDmMode) BaanColors.DmBg else BaanColors.TealSoft
                                )
                                .clickable { packet.mediaBase64?.let(onPlayVoice) }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = if (isPlayingVoice) Icons.Default.Stop else Icons.Default.PlayArrow,
                                contentDescription = "เล่นเสียง",
                                tint = if (message.isMine) Color.White else if (isDmMode) BaanColors.DmPurple else BaanColors.TealDark,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isPlayingVoice) "กำลังเล่นเสียง..." else "ฟังเสียง (${packet.durationSec ?: 1} วิ)",
                                color = if (message.isMine) Color.White else if (isDmMode) BaanColors.DmPurple else BaanColors.TealDark,
                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum")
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

                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = subColor
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    DeliveryLabel(message.deliverySource, lightOnDark = message.isMine)
                }
            }
        }
    }
}

@Composable
private fun DeliveryLabel(source: DeliverySource, lightOnDark: Boolean = false) {
    val label = when (source) {
        DeliverySource.LOCAL_PENDING -> "รอส่ง"
        DeliverySource.BLE_MESH -> "บลูทูธ"
        DeliverySource.GNC_MESH -> "ใกล้ตัว"
        DeliverySource.NOSTR_RELAY -> "ออนไลน์"
        DeliverySource.BOTH -> "ส่งครบแล้ว"
    }
    val tint = when {
        lightOnDark -> Color.White.copy(alpha = 0.85f)
        source == DeliverySource.LOCAL_PENDING -> BaanColors.RadioAmber
        source == DeliverySource.NOSTR_RELAY -> BaanColors.NostrBlue
        else -> BaanColors.SafeGreen
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (source == DeliverySource.LOCAL_PENDING) {
            Icon(Icons.Default.Schedule, contentDescription = null, tint = tint, modifier = Modifier.size(13.dp))
            Spacer(modifier = Modifier.width(2.dp))
        }
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = tint, fontWeight = FontWeight.SemiBold)
    }
}
