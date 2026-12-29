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
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Wifi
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
import com.baanlink.app.model.AppFontFamilyPreset
import com.baanlink.app.model.AppUpdateInfo
import com.baanlink.app.model.FamilyConfig
import com.baanlink.app.model.FamilyMember
import com.baanlink.app.model.MemberOnlineStatus
import com.baanlink.app.model.PeerInfo
import com.baanlink.app.model.RadioHealth
import com.baanlink.app.model.RelayStatus
import com.baanlink.app.service.ApkShareHelper
import com.baanlink.app.service.UpdateCheckState
import com.baanlink.app.ui.theme.BaanTheme
import com.baanlink.app.ui.theme.resolveBaanFontFamily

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
    onSetFontFamily: (AppFontFamilyPreset) -> Unit,
    onRemoveMember: (FamilyMember) -> Unit,
    onClearAllMessages: () -> Unit,
    onRenameFamily: (String) -> Unit,
    onRenameSelf: (String) -> Unit,
    onRenameMember: (FamilyMember, String) -> Unit,
    onUpdateMyIcon: (String) -> Unit,
    onClaimAdmin: () -> Unit,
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
    var showRenameSelfDialog by remember { mutableStateOf(false) }
    var showIconPickerDialog by remember { mutableStateOf(false) }
    var showFontPickerDialog by remember { mutableStateOf(false) }
    var selfNameDraft by remember(config.nickname) { mutableStateOf(config.nickname) }
    var memberPendingRename by remember { mutableStateOf<FamilyMember?>(null) }
    var memberRenameDraft by remember { mutableStateOf("") }
    var showAdminRecoveryBackupDialog by remember { mutableStateOf(false) }
    var familyNameDraft by remember(config.familyName) { mutableStateOf(config.familyName) }
    var memberPendingRemove by remember { mutableStateOf<FamilyMember?>(null) }

    val totalMembersCount = members.size + 1
    val nearbyCount = members.count { it.onlineStatus == MemberOnlineStatus.NEARBY }
    val onlineCount = members.count { it.onlineStatus == MemberOnlineStatus.INTERNET }
    val offlineCount = members.count { it.onlineStatus == MemberOnlineStatus.OFFLINE }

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
            // Ultra-compact Header: Group Name + inline member/online status icons on the SAME single row!
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MemberAvatar(
                    name = config.nickname,
                    size = 42.dp,
                    iconKey = config.avatarIcon
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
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
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = "เปลี่ยนชื่อกลุ่ม",
                                        tint = colors.tealPrimary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                        // Inline status icons + counts right on the SAME line as the group name
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Groups, contentDescription = "สมาชิกทั้งหมด", tint = colors.textSecondary, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(2.dp))
                                Text(
                                    text = "$totalMembersCount",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = colors.textSecondary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.BluetoothConnected, contentDescription = "ใกล้ตัว", tint = colors.safeGreen, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(1.dp))
                                Text(
                                    text = "$nearbyCount",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = colors.safeGreen,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Cloud, contentDescription = "ออนไลน์", tint = colors.nostrBlue, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(2.dp))
                                Text(
                                    text = "$onlineCount",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = colors.nostrBlue,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.CloudOff, contentDescription = "เชื่อมไม่ได้", tint = colors.offlineText, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(2.dp))
                                Text(
                                    text = "$offlineCount",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = colors.offlineText,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    // Self nickname + role + rename shortcut
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${config.nickname} (${if (config.isAdmin) "เจ้าบ้าน" else "สมาชิก"})",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        IconButton(
                            onClick = {
                                selfNameDraft = config.nickname
                                showRenameSelfDialog = true
                            },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = "เปลี่ยนชื่อของฉัน",
                                tint = colors.tealPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            // 0. Personal Avatar Icon + Dark Mode + Font Family (all ultra-clean 1-row controls & popup dropdowns!)
            SettingsCard {
                val currentIconOption = remember(config.avatarIcon) {
                    resolveMemberIconOption(config.avatarIcon)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showIconPickerDialog = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Face, contentDescription = null, tint = colors.tealPrimary)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("ไอคอนประจำตัว", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surfaceMuted)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        if (currentIconOption?.icon != null) {
                            Icon(
                                imageVector = currentIconOption.icon,
                                contentDescription = currentIconOption.label,
                                tint = colors.tealPrimary,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = currentIconOption.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Text(
                                text = "ค่าเริ่มต้น (${config.nickname.trim().firstOrNull()?.uppercase() ?: "ส"})",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textSecondary,
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            Icons.Default.KeyboardArrowDown,
                            contentDescription = "เลือกไอคอน",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = colors.hairline)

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
                        Text("โหมดมืด", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                    }
                    Switch(checked = darkMode, onCheckedChange = { onToggleDarkMode() })
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = colors.hairline)

                // Font Family Popup Dropdown ("รูปแบบตัวอักษร")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showFontPickerDialog = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.FontDownload, contentDescription = null, tint = colors.tealPrimary)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("รูปแบบตัวอักษร", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surfaceMuted)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = config.fontFamilyPreset.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = resolveBaanFontFamily(config.fontFamilyPreset),
                            color = colors.textPrimary,
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            Icons.Default.KeyboardArrowDown,
                            contentDescription = "เลือกรูปแบบตัวอักษร",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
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
                                        onClick = {
                                            memberRenameDraft = member.nickname
                                            memberPendingRename = member
                                        },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = "เปลี่ยนชื่อสมาชิก", tint = colors.tealPrimary, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { memberPendingRemove = member },
                                        modifier = Modifier.size(34.dp)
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
                        Text("สำรองสิทธิ์เจ้าบ้าน", color = Color.White, fontWeight = FontWeight.Bold)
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
                        Text("เปลี่ยนชื่อกลุ่มครอบครัว", color = colors.tealPrimary, fontWeight = FontWeight.SemiBold)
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
                        Text("รีเซ็ตคีย์วงใหม่", color = colors.radioAmber, fontWeight = FontWeight.SemiBold)
                    }
                } else if (config.adminDeviceId.isNotBlank()) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = colors.hairline)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (config.adminSecretHash.isNotBlank())
                                "สิทธิ์เจ้าบ้านถูกล็อกด้วยคีย์ลับ 256-bit แล้ว (จัดการได้เฉพาะเครื่องหลัก)"
                            else
                                "วงครอบครัวนี้ดูแลโดยเครื่องหลัก (เจ้าบ้าน)",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                }
            }

            // 3. Family QR Code
            SettingsCard {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("QR เชิญคนในครอบครัว", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary, textAlign = TextAlign.Center)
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

            // 4. App Auto-Update Card (clean: version number only, zero repo name or changelog)
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = colors.nostrBlue)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("อัปเดตเวอร์ชัน", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "เวอร์ชันปัจจุบัน v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
                Spacer(modifier = Modifier.height(8.dp))

                when (updateState) {
                    is UpdateCheckState.Checking -> Text("กำลังตรวจสอบเวอร์ชันใหม่...", color = colors.nostrBlue)
                    is UpdateCheckState.UpToDate -> Text("คุณใช้เวอร์ชันล่าสุดแล้ว (v${BuildConfig.VERSION_NAME})", color = colors.safeGreen, fontWeight = FontWeight.Bold)
                    is UpdateCheckState.Available -> {
                        Text("พบเวอร์ชันใหม่ v${updateState.info.versionName}", color = colors.nostrBlue, fontWeight = FontWeight.Bold)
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

            // 5. Signal Status & Power Toggles
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.BluetoothConnected, contentDescription = null, tint = colors.tealPrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("สถานะสัญญาณ", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surfaceMuted, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // Standard radio icons paired with Check / Cross badges
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioIconBadge(
                            icon = Icons.Default.Bluetooth,
                            contentDescription = "Bluetooth",
                            enabled = radioHealth.bluetoothOn
                        )
                        RadioIconBadge(
                            icon = Icons.Default.Wifi,
                            contentDescription = "Wi-Fi",
                            enabled = radioHealth.wifiOn
                        )
                        RadioIconBadge(
                            icon = Icons.Default.LocationOn,
                            contentDescription = "พิกัด",
                            enabled = radioHealth.locationOn
                        )
                    }
                    Text("BLE-Direct: ${radioHealth.bleStatus}", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    Text("Nearby GNC: ${radioHealth.gncStatus}", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "รับสัญญาณตลอดเวลา",
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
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
                        Text("ประหยัดแบตสูงสุด", fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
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
                        Text("Nostr Relays", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(onClick = { editingRelays = !editingRelays }) {
                        Text(if (editingRelays) "ปิด" else "แก้ไข")
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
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

            // 7. Offline Self-APK Share (both buttons left-aligned & identical green accent styling)
            SettingsCard {
                Text("แชร์ไฟล์ติดตั้ง APK แบบไร้เน็ต", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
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
                            .heightIn(min = 46.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.tealPrimary,
                            contentColor = Color.White
                        )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Start
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("ส่งไฟล์ผ่าน BT", color = Color.White, fontWeight = FontWeight.SemiBold)
                            Spacer(modifier = Modifier.width(3.dp))
                            Icon(Icons.Default.Bluetooth, contentDescription = "Bluetooth", modifier = Modifier.size(16.dp), tint = Color.White)
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("/ Quick Share", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Button(
                        onClick = onToggleApkHttpServer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (apkServerUrl != null) colors.sosRed else colors.tealPrimary,
                            contentColor = Color.White
                        )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Start
                        ) {
                            Icon(Icons.Default.WifiTethering, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (apkServerUrl != null) "ปิดโหลดผ่าน Wi-Fi Direct" else "โหลดผ่าน Wi-Fi Direct",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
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

    // Detailed explanation & confirmation dialog for rotating family secret key
    if (confirmRotateKey) {
        AlertDialog(
            onDismissRequest = { confirmRotateKey = false },
            containerColor = colors.surface,
            title = { Text("รีเซ็ตคีย์วงใหม่?", color = colors.radioAmber) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "ปุ่มนี้ใช้เมื่อมือถือของคนในบ้านสูญหาย ถูกขโมย หรือต้องการตัดสิทธิ์เครื่องเก่าออกอย่างถาวร โดยมีผลดังนี้:",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "• สร้างรหัสเข้ารหัสวงครอบครัว (AES-256) และรหัสกู้คืนเจ้าบ้านชุดใหม่ทั้งหมด",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    Text(
                        text = "• เครื่องที่หายหรือถูกนำออกจะไม่สามารถถอดรหัสหรือส่งข้อความใหม่เข้ามาในวงได้อีก",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    Text(
                        text = "• ประวัติแชทเดิมในเครื่องนี้จะถูกล้างออก และสมาชิกที่เหลือต้องสแกน QR วงใหม่จากเครื่องเจ้าบ้านนี้",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmRotateKey = false
                        onRotateFamilyKey()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.radioAmber)
                ) { Text("ยืนยันรีเซ็ตคีย์วงใหม่", color = Color.White, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRotateKey = false }) { Text("ยกเลิก") }
            }
        )
    }

    // Popup Dropdown Dialog: 36 Personal Avatar Icons with Thai labels (no initial letter in list)
    if (showIconPickerDialog) {
        AlertDialog(
            onDismissRequest = { showIconPickerDialog = false },
            containerColor = colors.surface,
            title = { Text("เลือกไอคอนประจำตัว", color = colors.textPrimary) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MEMBER_ICON_OPTIONS.forEach { option ->
                        val selected = config.avatarIcon.equals(option.key, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) colors.tealSoft else Color.Transparent)
                                .clickable {
                                    onUpdateMyIcon(option.key)
                                    showIconPickerDialog = false
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(if (selected) colors.tealPrimary else colors.surfaceMuted),
                                    contentAlignment = Alignment.Center
                                ) {
                                    option.icon?.let { vec ->
                                        Icon(
                                            imageVector = vec,
                                            contentDescription = option.label,
                                            tint = if (selected) Color.White else colors.textPrimary,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (selected) colors.tealPrimary else colors.textPrimary,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                            if (selected) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = "เลือกอยู่",
                                    tint = colors.tealPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showIconPickerDialog = false }) { Text("ปิด") }
            }
        )
    }

    // Popup Dropdown Dialog: 9 Bundled Thai Fonts (2 clean lines per font: small font name + "รูปแบบตัวอักษร" live preview)
    if (showFontPickerDialog) {
        AlertDialog(
            onDismissRequest = { showFontPickerDialog = false },
            containerColor = colors.surface,
            title = { Text("เลือกรูปแบบตัวอักษร", color = colors.textPrimary) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 440.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AppFontFamilyPreset.entries.forEach { preset ->
                        val selected = config.fontFamilyPreset == preset
                        val fontFamily = resolveBaanFontFamily(preset)
                        val titleLabel = if (preset == AppFontFamilyPreset.SARABUN) {
                            "${preset.label} (ค่าเริ่มต้น)"
                        } else {
                            preset.label
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) colors.tealSoft else Color.Transparent)
                                .clickable {
                                    onSetFontFamily(preset)
                                    showFontPickerDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = titleLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) colors.tealPrimary else colors.textTertiary,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                                Text(
                                    text = "รูปแบบตัวอักษร",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontFamily = fontFamily,
                                    color = if (selected) colors.tealPrimary else colors.textPrimary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            if (selected) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = "เลือกอยู่",
                                    tint = colors.tealPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFontPickerDialog = false }) { Text("ปิด") }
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
                            text = "เก็บไว้ส่วนตัวเฉพาะเจ้าบ้าน (ห้ามส่งให้สมาชิกทั่วไป) ใช้สแกนหรือวางลิงก์นี้ที่หน้าเริ่มต้นใช้งาน (Onboarding) เมื่อล้างเครื่องหรือเปลี่ยนมือถือใหม่ — อย่าเปิดใช้สิทธิ์เจ้าบ้านพร้อมกัน 2 เครื่อง",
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

    // Self rename dialog (available to every member & Host Admin)
    if (showRenameSelfDialog) {
        AlertDialog(
            onDismissRequest = { showRenameSelfDialog = false },
            containerColor = colors.surface,
            title = { Text("เปลี่ยนชื่อของคุณ") },
            text = {
                OutlinedTextField(
                    value = selfNameDraft,
                    onValueChange = { selfNameDraft = it },
                    label = { Text("ชื่อใหม่") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )
            },
            confirmButton = {
                Button(
                    enabled = selfNameDraft.trim().isNotEmpty(),
                    onClick = {
                        val next = selfNameDraft.trim()
                        if (next.isNotEmpty()) {
                            onRenameSelf(next)
                            showRenameSelfDialog = false
                        }
                    }
                ) { Text("บันทึกชื่อ", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showRenameSelfDialog = false }) { Text("ยกเลิก") }
            }
        )
    }

    // Host Admin rename any member dialog
    memberPendingRename?.let { target ->
        AlertDialog(
            onDismissRequest = { memberPendingRename = null },
            containerColor = colors.surface,
            title = { Text("เปลี่ยนชื่อของ \"${target.nickname}\"") },
            text = {
                OutlinedTextField(
                    value = memberRenameDraft,
                    onValueChange = { memberRenameDraft = it },
                    label = { Text("ชื่อใหม่ของสมาชิก") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )
            },
            confirmButton = {
                Button(
                    enabled = memberRenameDraft.trim().isNotEmpty(),
                    onClick = {
                        val next = memberRenameDraft.trim()
                        if (next.isNotEmpty()) {
                            onRenameMember(target, next)
                            memberPendingRename = null
                        }
                    }
                ) { Text("บันทึกชื่อ", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { memberPendingRename = null }) { Text("ยกเลิก") }
            }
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
private fun RadioIconBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean
) {
    val colors = BaanTheme.colors
    val statusColor = if (enabled) colors.safeGreen else colors.sosRed
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) colors.textPrimary else colors.textTertiary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(3.dp))
        Icon(
            imageVector = if (enabled) Icons.Default.Check else Icons.Default.Close,
            contentDescription = if (enabled) "เปิด" else "ปิด",
            tint = statusColor,
            modifier = Modifier.size(16.dp)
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
