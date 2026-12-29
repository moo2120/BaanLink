package com.baanlink.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.baanlink.app.BuildConfig
import com.baanlink.app.crypto.FamilyCrypto
import com.baanlink.app.data.FamilyPrefs
import com.baanlink.app.media.QrCodeHelper
import com.baanlink.app.model.AppFontScalePreset
import com.baanlink.app.model.AppUpdateInfo
import com.baanlink.app.model.FamilyConfig
import com.baanlink.app.model.FamilyMember
import com.baanlink.app.model.PeerInfo
import com.baanlink.app.model.RadioHealth
import com.baanlink.app.model.RelayStatus
import com.baanlink.app.service.ApkShareHelper
import com.baanlink.app.service.AppUpdateManager
import com.baanlink.app.service.UpdateCheckState
import com.baanlink.app.ui.theme.BaanTheme

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NetworkSettingsSheet(
    config: FamilyConfig,
    darkMode: Boolean,
    members: List<FamilyMember>,
    peers: List<PeerInfo>,
    relays: List<RelayStatus>,
    radioHealth: RadioHealth,
    updateState: UpdateCheckState,
    apkServerUrl: String?,
    onToggleDarkMode: () -> Unit,
    onSetFontPreset: (AppFontScalePreset) -> Unit,
    onRemoveMember: (FamilyMember) -> Unit,
    onClearAllMessages: () -> Unit,
    onRenameFamily: (String) -> Unit,
    onUpdateMyIcon: (String) -> Unit,
    onClaimAdmin: () -> Unit,
    onRestoreAdminByInput: (String, (String?) -> Unit) -> Unit,
    onRestoreLegacyAdmin: () -> Boolean,
    onRotateFamilyKey: () -> Unit,
    onSelectDirectChat: (String) -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onOpenOemStandbyWizard: () -> Unit,
    onSetAlwaysActiveStandby: (Boolean) -> Unit,
    onSetBatterySaver: (Boolean) -> Unit,
    onUpdateRelays: (String) -> Unit,
    onReconnectAll: () -> Unit,
    onToggleApkHttpServer: () -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadUpdate: (AppUpdateInfo) -> Unit,
    onInstallDownloadedApk: () -> Unit,
    onLeaveFamily: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = BaanTheme.colors
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val inviteUri = remember(config) {
        FamilyCrypto.buildInviteUri(
            familyName = config.familyName,
            familyKeyBase64 = config.familyKeyBase64,
            adminDeviceId = config.adminDeviceId,
            adminSecretHash = config.adminSecretHash
        )
    }
    val qrBitmap = remember(inviteUri) { QrCodeHelper.generateQrBitmap(inviteUri, 520) }
    val adminRecoveryUri = remember(config) {
        if (config.isAdmin && config.adminSecretBase64.isNotBlank()) {
            FamilyCrypto.buildAdminRecoveryUri(
                familyName = config.familyName,
                familyKeyBase64 = config.familyKeyBase64,
                adminDeviceId = config.adminDeviceId,
                adminSecretBase64 = config.adminSecretBase64,
                nickname = config.nickname,
                avatarIcon = config.avatarIcon
            )
        } else null
    }
    val adminRecoveryQrBitmap = remember(adminRecoveryUri) {
        adminRecoveryUri?.let { QrCodeHelper.generateQrBitmap(it, 520) }
    }
    val apkQrBitmap = remember(apkServerUrl) {
        apkServerUrl?.let { QrCodeHelper.generateQrBitmap(it, 420) }
    }

    var editingRelays by remember { mutableStateOf(false) }
    var relaysDraft by remember(config.relays) { mutableStateOf(config.relays.joinToString("\n")) }
    var confirmLeave by remember { mutableStateOf(false) }
    var confirmRotateKey by remember { mutableStateOf(false) }
    var confirmClearAll by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showAdminRecoveryBackupDialog by remember { mutableStateOf(false) }
    var showAdminRecoveryRestoreDialog by remember { mutableStateOf(false) }
    var showRecoveryQrScanner by remember { mutableStateOf(false) }
    var recoveryInputDraft by remember { mutableStateOf("") }
    var recoveryError by remember { mutableStateOf<String?>(null) }
    var isRestoringAdmin by remember { mutableStateOf(false) }
    var legacyConfirmFamilyName by remember { mutableStateOf("") }
    var familyNameDraft by remember(config.familyName) { mutableStateOf(config.familyName) }
    var memberPendingRemove by remember { mutableStateOf<FamilyMember?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.canvas
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Overflow-proof Header with live avatar + Admin Rename shortcut
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    MemberAvatar(
                        name = config.nickname,
                        size = 40.dp,
                        iconKey = config.avatarIcon
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = config.familyName,
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (config.isAdmin) {
                                IconButton(
                                    onClick = {
                                        familyNameDraft = config.familyName
                                        showRenameDialog = true
                                    },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = "เปลี่ยนชื่อกลุ่ม",
                                        tint = colors.tealPrimary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = "${config.nickname} (${if (config.isAdmin) "เจ้าบ้าน" else "สมาชิก"}) • v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(onClick = onReconnectAll, shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("เชื่อมใหม่")
                }
            }

            // 0. Personal Avatar Icon Picker (available for EVERY user including Host Admin!)
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Face, contentDescription = null, tint = colors.tealPrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text("ไอคอนประจำตัวของฉัน", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                        Text("แตะเลือกเพื่อซิงก์ไอคอนไปยังทุกเครื่องในบ้านทันที", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MEMBER_ICON_OPTIONS.forEach { option ->
                        val selected = config.avatarIcon.equals(option.key, ignoreCase = true)
                        TactileCard(
                            onClick = { onUpdateMyIcon(option.key) },
                            containerColor = if (selected) colors.tealSoft else colors.surfaceMuted,
                            borderColor = if (selected) colors.tealPrimary else Color.Transparent,
                            borderWidth = if (selected) 1.5.dp else 1.dp,
                            shadowElevation = 0.dp,
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (option.icon != null) {
                                    Icon(
                                        imageVector = option.icon,
                                        contentDescription = option.label,
                                        tint = if (selected) colors.tealPrimary else colors.textPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                } else {
                                    Text(
                                        text = config.nickname.trim().firstOrNull()?.uppercase() ?: "ส",
                                        color = if (selected) colors.tealPrimary else colors.textPrimary,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = option.label,
                                    color = if (selected) colors.tealPrimary else colors.textPrimary,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            // 1. Display: Dark/Light Mode + In-App Font Scale Preset
            SettingsCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = if (darkMode) Icons.Default.DarkMode else Icons.Default.LightMode,
                            contentDescription = null,
                            tint = colors.radioAmber
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("โหมดมืด (Dark Mode)", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                            Text("สบายตาตอนกลางคืนและประหยัดแบตจอ AMOLED", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                        }
                    }
                    Switch(checked = darkMode, onCheckedChange = { onToggleDarkMode() })
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = colors.hairline)

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.FormatSize, contentDescription = null, tint = colors.tealPrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("ขนาดตัวอักษรในแอป", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                }
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AppFontScalePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = config.fontScalePreset == preset,
                            onClick = { onSetFontPreset(preset) },
                            label = { Text(preset.label, fontWeight = FontWeight.SemiBold) }
                        )
                    }
                }
            }

            // 2. Family Members & Host Admin Member Removal
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = colors.dmPurple)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (config.isAdmin) "จัดการสมาชิกในวง (เครื่องหลัก)" else "สมาชิกในวงครอบครัว",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))

                if (config.adminDeviceId.isBlank()) {
                    Text(
                        text = "วงนี้สร้างก่อนมีระบบเครื่องหลัก — หากเครื่องนี้คือเครื่องหัวหน้าครอบครัว สามารถกดรับสิทธิ์เพื่อจัดการสมาชิกได้",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(onClick = onClaimAdmin, shape = RoundedCornerShape(12.dp)) {
                        Text("ตั้งเครื่องนี้เป็นเครื่องหลัก")
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (members.isEmpty()) {
                    Text(
                        text = "ยังไม่มีรายชื่อสมาชิกอื่น (แชร์ QR ด้านล่างให้คนในบ้านสแกนเข้าร่วม)",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                } else {
                    members.forEach { member ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectDirectChat(member.deviceId)
                                    onDismiss()
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                MemberAvatar(
                                    name = member.nickname,
                                    size = 32.dp,
                                    onlineStatus = member.onlineStatus,
                                    iconKey = member.avatarIcon
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = member.nickname,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val (statusLabel, statusColor) = when (member.onlineStatus) {
                                        com.baanlink.app.model.MemberOnlineStatus.NEARBY ->
                                            "ใกล้ตัว (${member.transportLabel ?: "BLE"})" to colors.safeGreen
                                        com.baanlink.app.model.MemberOnlineStatus.INTERNET ->
                                            "ออนไลน์ผ่านอินเทอร์เน็ต" to colors.nostrBlue
                                        com.baanlink.app.model.MemberOnlineStatus.OFFLINE ->
                                            "เชื่อมไม่ได้ • ล่าสุด ${formatSmartThaiTime(member.lastSeenMs)}" to colors.offlineText
                                    }
                                    Text(
                                        text = statusLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = statusColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        onSelectDirectChat(member.deviceId)
                                        onDismiss()
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "แชทส่วนตัว", tint = colors.dmPurple, modifier = Modifier.size(19.dp))
                                }
                                if (config.isAdmin) {
                                    IconButton(
                                        onClick = { memberPendingRemove = member },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "เอาสมาชิกออก", tint = colors.sosRed, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                if (config.isAdmin) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = colors.hairline)
                    Button(
                        onClick = { showAdminRecoveryBackupDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.dmPurple)
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("สำรองสิทธิ์เจ้าบ้าน (Admin Recovery Link / QR)", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            familyNameDraft = config.familyName
                            showRenameDialog = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colors.tealPrimary)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, tint = colors.tealPrimary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("เปลี่ยนชื่อกลุ่มครอบครัว (ซิงก์ทุกเครื่อง)", color = colors.tealPrimary, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { confirmClearAll = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colors.sosRed)
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = colors.sosRed, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("ลบข้อความแชททั้งหมดในวง", color = colors.sosRed, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { confirmRotateKey = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colors.radioAmber)
                    ) {
                        Icon(Icons.Default.Key, contentDescription = null, tint = colors.radioAmber, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("รีเซ็ตคีย์วงใหม่ (กรณีมือถือหาย)", color = colors.radioAmber, fontWeight = FontWeight.SemiBold)
                    }
                } else if (config.adminDeviceId.isNotBlank()) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = colors.hairline)
                    OutlinedButton(
                        onClick = {
                            recoveryInputDraft = ""
                            recoveryError = null
                            legacyConfirmFamilyName = ""
                            showAdminRecoveryRestoreDialog = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colors.dmPurple)
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = colors.dmPurple, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("กู้คืนสิทธิ์เจ้าบ้าน (Admin Recovery)", color = colors.dmPurple, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // 3. Family QR Code
            SettingsCard {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("QR เชิญคนในครอบครัว (สูงสุด 10 เครื่อง)", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary, textAlign = TextAlign.Center)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "ให้เครื่องอื่นเปิด BaanLink แล้วสแกน QR นี้เพื่อเข้าวงเดียวกัน",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "Family QR Code",
                            modifier = Modifier
                                .size(196.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White)
                                .padding(8.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("BaanLink Invite", inviteUri))
                            Toast.makeText(context, "คัดลอกโค้ดเชิญแล้ว", Toast.LENGTH_SHORT).show()
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("คัดลอกโค้ดเชิญ")
                    }
                }
            }

            // 4. GitHub Auto-Update Card
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = colors.nostrBlue)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("อัปเดตเวอร์ชัน (GitHub Releases)", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "ปัจจุบัน: v${BuildConfig.VERSION_NAME} • ${AppUpdateManager.GITHUB_REPO}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
                Spacer(modifier = Modifier.height(8.dp))

                when (updateState) {
                    is UpdateCheckState.Checking -> Text("กำลังตรวจสอบเวอร์ชันใหม่...", color = colors.nostrBlue)
                    is UpdateCheckState.UpToDate -> Text("คุณใช้เวอร์ชันล่าสุดแล้ว (v${BuildConfig.VERSION_NAME})", color = colors.safeGreen, fontWeight = FontWeight.Bold)
                    is UpdateCheckState.Available -> {
                        Text("พบเวอร์ชันใหม่ v${updateState.info.versionName}!", color = colors.nostrBlue, fontWeight = FontWeight.Bold)
                        if (updateState.info.releaseNotes.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(updateState.info.releaseNotes.take(200), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = { onDownloadUpdate(updateState.info) },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.nostrBlue)
                        ) {
                            Text("ดาวน์โหลด v${updateState.info.versionName}", color = Color.White)
                        }
                    }
                    is UpdateCheckState.Downloading -> {
                        Text(
                            "กำลังดาวน์โหลด v${updateState.info.versionName}... ${updateState.progressPct}%",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            color = colors.nostrBlue
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(progress = { updateState.progressPct / 100f }, modifier = Modifier.fillMaxWidth())
                    }
                    is UpdateCheckState.ReadyToInstall -> {
                        Button(
                            onClick = onInstallDownloadedApk,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.safeGreen)
                        ) {
                            Text("ติดตั้ง v${updateState.info.versionName} ทันที", color = Color.White)
                        }
                    }
                    is UpdateCheckState.Error -> Text(updateState.message, color = colors.sosRed, style = MaterialTheme.typography.bodySmall)
                    UpdateCheckState.Idle -> Unit
                }

                if (updateState !is UpdateCheckState.Downloading && updateState !is UpdateCheckState.Available && updateState !is UpdateCheckState.ReadyToInstall) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(onClick = onCheckUpdates, shape = RoundedCornerShape(12.dp)) {
                        Text("ตรวจหาเวอร์ชันใหม่")
                    }
                }
            }

            // 5. Radio Diagnostics & Power
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.BluetoothConnected, contentDescription = null, tint = colors.tealPrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("สัญญาณใกล้ตัว & การประหยัดพลังงาน", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surfaceMuted, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "BT: ${if (radioHealth.bluetoothOn) "เปิด" else "ปิด"} • Wi-Fi: ${if (radioHealth.wifiOn) "เปิด" else "ปิด"} • พิกัด: ${if (radioHealth.locationOn) "เปิด" else "ปิด"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (radioHealth.bluetoothOn) colors.tealDark else colors.sosRed
                    )
                    Text("BLE-Direct: ${radioHealth.bleStatus}", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    Text("Nearby GNC: ${radioHealth.gncStatus}", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    Text(
                        text = "ตอนพับแอป: รับ ว.2 + SOS ทันที, พักส่งรูปใหญ่จนกว่าจะเปิดแอป",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.tealDark
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "เฝ้ารับสัญญาณตลอดเวลา (Standby)",
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary
                        )
                        Text(
                            if (config.alwaysActiveStandby)
                                "เปิดเป็นค่าเริ่มต้น • ปลุกตัวเองอัตโนมัติหลังรีสตาร์ทหรือพับแอป"
                            else
                                "ปิดอยู่ • จะรับส่งเฉพาะตอนเปิดหน้าแอปเท่านั้น",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                    Switch(checked = config.alwaysActiveStandby, onCheckedChange = onSetAlwaysActiveStandby)
                }

                Spacer(modifier = Modifier.height(10.dp))
                if (!radioHealth.batteryUnrestricted) {
                    Button(
                        onClick = onRequestBatteryExemption,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("1. อนุญาตทำงานเบื้องหลัง (Android)", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Text(
                        text = "✓ อนุญาตทำงานเบื้องหลัง (Android) เรียบร้อยแล้ว",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.safeGreen,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenOemStandbyWizard()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = if (radioHealth.needsOemBackgroundSetup)
                            "ตั้งค่ากันแอปหลับเฉพาะรุ่น (${radioHealth.oemBrandName})"
                        else
                            "คู่มือตั้งค่ากันแอปหลับของเครื่องนี้",
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = colors.hairline)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.BatterySaver, contentDescription = null, tint = colors.radioAmber)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("โหมดประหยัดแบตสูงสุด", fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                            Text("ลดรอบสแกนเมื่อไฟดับยาวหลายวัน", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                        }
                    }
                    Switch(checked = config.batterySaverMode, onCheckedChange = onSetBatterySaver)
                }
            }

            // 6. Nostr Relays
            SettingsCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Cloud, contentDescription = null, tint = colors.nostrBlue)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Nostr Relays (หลัก 3 + สำรอง 5)", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(onClick = { editingRelays = !editingRelays }) {
                        Text(if (editingRelays) "ปิด" else "แก้ไข")
                    }
                }
                Text(
                    text = "เปิดใช้งานพร้อมกันสูงสุด 3 แห่งเพื่อประหยัดแบต หากตัวหลักล่มจะสลับไปใช้ตัวสำรองให้อัตโนมัติ",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                relays.forEach { relay ->
                    val dotColor = when {
                        relay.connected -> colors.safeGreen
                        relay.isStandby -> colors.offlineIcon
                        else -> colors.offlineDot
                    }
                    val labelText = when {
                        relay.connected -> "ออนไลน์"
                        relay.isStandby -> "สำรอง (พัก)"
                        else -> relay.lastError?.take(18) ?: "ออฟไลน์"
                    }
                    val labelColor = when {
                        relay.connected -> colors.safeGreen
                        relay.isStandby -> colors.textTertiary
                        else -> colors.offlineText
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .background(dotColor, CircleShape)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = relay.url.removePrefix("wss://"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (relay.isStandby) colors.textSecondary else colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = labelText,
                            style = MaterialTheme.typography.labelMedium,
                            color = labelColor
                        )
                    }
                }
                if (editingRelays) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = relaysDraft,
                        onValueChange = { relaysDraft = it },
                        label = { Text("URL Relay บรรทัดละ 1 แห่ง") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onUpdateRelays(relaysDraft); editingRelays = false }) { Text("บันทึก") }
                        OutlinedButton(onClick = {
                            relaysDraft = FamilyPrefs.DEFAULT_RELAYS.joinToString("\n")
                            onUpdateRelays(relaysDraft)
                            editingRelays = false
                        }) { Text("ค่าเริ่มต้น") }
                    }
                }
            }

            // 7. Offline Self-APK Share (stacked full-width buttons -> ZERO text wrapping issues!)
            SettingsCard {
                Text("แชร์ไฟล์ติดตั้ง APK แบบไร้เน็ต", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                Text(
                    "ส่งแอปนี้ให้คนในบ้านติดตั้งได้ทันทีแม้ไม่มีอินเทอร์เน็ต",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val intent = ApkShareHelper.createShareIntent(context)
                            if (intent != null) {
                                context.startActivity(android.content.Intent.createChooser(intent, "แชร์ไฟล์ BaanLink.apk"))
                            } else {
                                Toast.makeText(context, "ไม่สามารถเตรียมไฟล์ APK ได้", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("ส่งไฟล์ APK (Bluetooth / Quick Share)")
                    }
                    Button(
                        onClick = onToggleApkHttpServer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (apkServerUrl != null) colors.sosRed else colors.tealPrimary
                        )
                    ) {
                        Icon(Icons.Default.WifiTethering, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (apkServerUrl != null) "ปิดลิงก์โหลดผ่าน Wi-Fi" else "เปิด QR โหลดผ่าน Wi-Fi ไร้เน็ต", color = Color.White)
                    }
                }
                if (apkServerUrl != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(apkServerUrl, style = MaterialTheme.typography.titleSmall, color = colors.tealPrimary)
                        Spacer(modifier = Modifier.height(8.dp))
                        if (apkQrBitmap != null) {
                            Image(
                                bitmap = apkQrBitmap.asImageBitmap(),
                                contentDescription = "APK QR",
                                modifier = Modifier
                                    .size(160.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White)
                                    .padding(6.dp)
                            )
                        }
                    }
                }
            }

            // 8. Leave Family
            OutlinedButton(
                onClick = { confirmLeave = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, colors.sosRed)
            ) {
                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, tint = colors.sosRed)
                Spacer(modifier = Modifier.width(8.dp))
                Text("ออกจากวงครอบครัวนี้", color = colors.sosRed, fontWeight = FontWeight.Bold)
            }
        }
    }

    // Confirm remove member dialog
    memberPendingRemove?.let { target ->
        AlertDialog(
            onDismissRequest = { memberPendingRemove = null },
            containerColor = colors.surface,
            title = { Text("นำ \"${target.nickname}\" ออกจากวง?") },
            text = {
                Text(
                    "รายชื่อของ ${target.nickname} จะถูกลบออกจากทุกเครื่องในครอบครัว และไม่รับข้อความหรือเสียงวิทยุใหม่จากเครื่องนี้อีก (ประวัติแชทเดิมจะยังเก็บไว้ดูได้)"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRemoveMember(target)
                        memberPendingRemove = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.sosRed)
                ) { Text("ยืนยันนำออก", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { memberPendingRemove = null }) { Text("ยกเลิก") }
            }
        )
    }

    // Host Admin live group rename dialog (zero cold start)
    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = colors.surface,
            title = { Text("เปลี่ยนชื่อกลุ่มครอบครัว") },
            text = {
                Column {
                    Text(
                        "ชื่อใหม่จะอัปเดตทันทีบนเครื่องนี้และซิงก์ไปยังสมาชิกทุกคนในวงโดยไม่ต้องปิดเปิดแอปใหม่",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = familyNameDraft,
                        onValueChange = { familyNameDraft = it },
                        label = { Text("ชื่อกลุ่มใหม่") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = familyNameDraft.trim().isNotEmpty(),
                    onClick = {
                        val next = familyNameDraft.trim()
                        if (next.isNotEmpty()) {
                            onRenameFamily(next)
                            showRenameDialog = false
                        }
                    }
                ) { Text("บันทึกชื่อกลุ่ม", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("ยกเลิก") }
            }
        )
    }

    // Confirm clear all messages dialog (Host Admin)
    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            containerColor = colors.surface,
            title = { Text("ลบข้อความแชททั้งหมดในวง?", color = colors.sosRed) },
            text = {
                Text("ข้อความ รูปภาพ คลิปเสียง และประวัติ SOS/ปลอดภัยทุกรูปแบบในวงครอบครัวจะถูกลบทั้งหมดทั้งบนเครื่องนี้และส่งคำสั่งลบไปยังเครื่องสมาชิกในวงทั้งหมด (ไม่สามารถกู้คืนได้)")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClearAll = false
                        onClearAllMessages()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.sosRed)
                ) { Text("ยืนยันลบทั้งหมด", color = Color.White, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAll = false }) { Text("ยกเลิก") }
            }
        )
    }

    // Confirm rotate family key dialog
    if (confirmRotateKey) {
        AlertDialog(
            onDismissRequest = { confirmRotateKey = false },
            containerColor = colors.surface,
            title = { Text("รีเซ็ตคีย์วงครอบครัวใหม่?") },
            text = {
                Text("ระบบจะสร้างรหัสเข้ารหัสใหม่ทั้งหมด เครื่องที่หายหรือถูกนำออกจะไม่สามารถถอดรหัสข้อความใหม่ได้อีก โดยสมาชิกที่เหลือต้องสแกน QR ใหม่จากเครื่องหลักนี้")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmRotateKey = false
                        onRotateFamilyKey()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.radioAmber)
                ) { Text("ยืนยันสร้างคีย์ใหม่", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRotateKey = false }) { Text("ยกเลิก") }
            }
        )
    }

    // Host Admin Secret Recovery Backup Dialog (QR + Link)
    if (showAdminRecoveryBackupDialog && adminRecoveryUri != null) {
        AlertDialog(
            onDismissRequest = { showAdminRecoveryBackupDialog = false },
            containerColor = colors.surface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.QrCode2, contentDescription = null, tint = colors.dmPurple)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("สำรองสิทธิ์เจ้าบ้าน (ความลับ)", color = colors.textPrimary)
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        color = colors.sosRed.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colors.sosRed.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "เก็บไว้ส่วนตัวเฉพาะเจ้าบ้าน (ห้ามส่งให้สมาชิกทั่วไป) ใช้สแกนหรือวางลิงก์นี้เพื่อกู้คืนสิทธิ์เจ้าบ้านทันทีเมื่อล้างเครื่องหรือเปลี่ยนมือถือใหม่",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.sosRed,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    if (adminRecoveryQrBitmap != null) {
                        Image(
                            bitmap = adminRecoveryQrBitmap.asImageBitmap(),
                            contentDescription = "Admin Recovery QR Code",
                            modifier = Modifier
                                .size(204.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White)
                                .padding(8.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("BaanLink Admin Recovery", adminRecoveryUri))
                            Toast.makeText(context, "คัดลอก Admin Recovery Link แล้ว (เก็บไว้ในที่ปลอดภัย)", Toast.LENGTH_LONG).show()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.dmPurple)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("คัดลอก Admin Recovery Link", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(android.content.Intent.EXTRA_SUBJECT, "BaanLink Admin Recovery (${config.familyName})")
                                putExtra(
                                    android.content.Intent.EXTRA_TEXT,
                                    "ลิงก์กู้คืนสิทธิ์เจ้าบ้าน BaanLink (${config.familyName}) — เก็บเป็นความลับส่วนตัว:\n$adminRecoveryUri"
                                )
                            }
                            context.startActivity(android.content.Intent.createChooser(sendIntent, "เก็บ Admin Recovery Link ไว้ส่วนตัว"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("บันทึก / แชร์เก็บไว้ส่วนตัว")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAdminRecoveryBackupDialog = false }) {
                    Text("ปิด", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    // Restore Host Admin Dialog (for non-admin device via Admin Recovery Link/QR + legacy pre-v1.0.11 fallback)
    if (showAdminRecoveryRestoreDialog && !config.isAdmin) {
        AlertDialog(
            onDismissRequest = { if (!isRestoringAdmin) showAdminRecoveryRestoreDialog = false },
            containerColor = colors.surface,
            title = { Text("กู้คืนสิทธิ์เจ้าบ้าน", color = colors.textPrimary) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "สแกน Admin Recovery QR หรือวางลิงก์ baanlink://admin-v1?... ที่คุณสำรองไว้ เพื่อคืนสิทธิ์เจ้าบ้านให้เครื่องนี้ทันทีโดยไม่เสียประวัติแชท",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    OutlinedButton(
                        onClick = { showRecoveryQrScanner = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colors.dmPurple)
                    ) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = colors.dmPurple, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("สแกน Admin Recovery QR", color = colors.dmPurple, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedTextField(
                        value = recoveryInputDraft,
                        onValueChange = {
                            recoveryInputDraft = it
                            recoveryError = null
                        },
                        label = { Text("วาง baanlink://admin-v1?... หรือ URL .txt") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Button(
                        enabled = !isRestoringAdmin && recoveryInputDraft.trim().isNotEmpty(),
                        onClick = {
                            isRestoringAdmin = true
                            recoveryError = null
                            onRestoreAdminByInput(recoveryInputDraft) { err ->
                                isRestoringAdmin = false
                                if (err == null) {
                                    showAdminRecoveryRestoreDialog = false
                                    showAdminRecoveryBackupDialog = true
                                } else {
                                    recoveryError = err
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.dmPurple)
                    ) {
                        Text(
                            if (isRestoringAdmin) "กำลังตรวจสอบรหัสลับ..." else "ยืนยันกู้คืนด้วย Admin Recovery Link",
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (recoveryError != null) {
                        Text(
                            text = recoveryError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.sosRed,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    // One-time migration recovery ONLY for legacy pre-v1.0.11 groups (before adminSecretHash existed)
                    if (config.adminSecretHash.isBlank()) {
                        HorizontalDivider(color = colors.hairline)
                        Text(
                            text = "กู้คืนสิทธิ์เจ้าบ้านเดิม (กลุ่มก่อน v1.0.11)",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.radioAmber,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "กลุ่มนี้สร้างก่อนมีระบบ Admin Recovery Link — หากเครื่องนี้คือเครื่องหลักเดิมที่เพิ่งลบลงใหม่ ให้พิมพ์ชื่อกลุ่ม \"${config.familyName}\" เพื่อคืนสิทธิ์และล็อกกลุ่มด้วยคีย์ลับใหม่ทันที",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                        OutlinedTextField(
                            value = legacyConfirmFamilyName,
                            onValueChange = { legacyConfirmFamilyName = it },
                            label = { Text("พิมพ์ชื่อกลุ่ม \"${config.familyName}\" เพื่อยืนยัน") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedButton(
                            enabled = legacyConfirmFamilyName.trim() == config.familyName.trim(),
                            onClick = {
                                if (onRestoreLegacyAdmin()) {
                                    showAdminRecoveryRestoreDialog = false
                                    showAdminRecoveryBackupDialog = true
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, colors.radioAmber)
                        ) {
                            Text("คืนสิทธิ์เจ้าบ้านเดิมและสร้าง Recovery Link", color = colors.radioAmber, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !isRestoringAdmin,
                    onClick = { showAdminRecoveryRestoreDialog = false }
                ) { Text("ปิด") }
            }
        )
    }

    if (showRecoveryQrScanner) {
        QrScannerDialog(
            onQrScanned = { scanned ->
                showRecoveryQrScanner = false
                recoveryInputDraft = scanned
                isRestoringAdmin = true
                recoveryError = null
                onRestoreAdminByInput(scanned) { err ->
                    isRestoringAdmin = false
                    if (err == null) {
                        showAdminRecoveryRestoreDialog = false
                        showAdminRecoveryBackupDialog = true
                    } else {
                        recoveryError = err
                    }
                }
            },
            onDismiss = { showRecoveryQrScanner = false }
        )
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            containerColor = colors.surface,
            title = { Text("ออกจากวงครอบครัว?") },
            text = { Text("ข้อความและคีย์เข้ารหัสของวงนี้บนเครื่องจะถูกลบออก คุณสามารถสแกน QR เข้าใหม่ได้ภายหลัง") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmLeave = false
                        onDismiss()
                        onLeaveFamily()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.sosRed)
                ) { Text("ยืนยันออก", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLeave = false }) { Text("ยกเลิก") }
            }
        )
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    LiquidGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        shadowElevation = 2.dp
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            content()
        }
    }
}
