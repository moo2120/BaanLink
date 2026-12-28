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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import com.baanlink.app.BuildConfig
import com.baanlink.app.crypto.FamilyCrypto
import com.baanlink.app.data.FamilyPrefs
import com.baanlink.app.media.QrCodeHelper
import com.baanlink.app.model.AppUpdateInfo
import com.baanlink.app.model.FamilyConfig
import com.baanlink.app.model.PeerInfo
import com.baanlink.app.model.RadioHealth
import com.baanlink.app.model.RelayStatus
import com.baanlink.app.service.ApkShareHelper
import com.baanlink.app.service.AppUpdateManager
import com.baanlink.app.service.UpdateCheckState
import com.baanlink.app.ui.theme.BaanColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkSettingsSheet(
    config: FamilyConfig,
    peers: List<PeerInfo>,
    relays: List<RelayStatus>,
    radioHealth: RadioHealth,
    updateState: UpdateCheckState,
    apkServerUrl: String?,
    onSelectDirectChat: (String) -> Unit,
    onRequestBatteryExemption: () -> Unit,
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
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val inviteUri = remember(config) {
        FamilyCrypto.buildInviteUri(config.familyName, config.familyKeyBase64)
    }
    val qrBitmap = remember(inviteUri) { QrCodeHelper.generateQrBitmap(inviteUri, 520) }
    val apkQrBitmap = remember(apkServerUrl) {
        apkServerUrl?.let { QrCodeHelper.generateQrBitmap(it, 420) }
    }

    var editingRelays by remember { mutableStateOf(false) }
    var relaysDraft by remember(config.relays) { mutableStateOf(config.relays.joinToString("\n")) }
    var confirmLeave by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BaanColors.Canvas
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(config.familyName, style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "เครื่องนี้: ${config.nickname} • เวอร์ชัน v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodySmall,
                        color = BaanColors.TextSecondary
                    )
                }
                OutlinedButton(onClick = onReconnectAll, shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("เชื่อมใหม่")
                }
            }

            // 1. Family QR Code
            SettingsCard {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("QR เชิญคนในครอบครัว (สูงสุด 10 เครื่อง)", style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "ให้เครื่องอื่นเปิด BaanLink แล้วสแกน QR นี้เพื่อเข้าวงเดียวกัน",
                        style = MaterialTheme.typography.bodySmall,
                        color = BaanColors.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "Family QR Code",
                            modifier = Modifier
                                .size(210.dp)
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

            // 2. GitHub Auto-Update Card
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = BaanColors.NostrBlue)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("อัปเดตเวอร์ชัน (GitHub Releases)", style = MaterialTheme.typography.titleSmall)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "เวอร์ชันปัจจุบัน: v${BuildConfig.VERSION_NAME} • แหล่งอัปเดต: ${AppUpdateManager.GITHUB_REPO}",
                    style = MaterialTheme.typography.bodySmall,
                    color = BaanColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))

                when (updateState) {
                    is UpdateCheckState.Checking -> {
                        Text("กำลังตรวจสอบเวอร์ชันใหม่จาก GitHub...", color = BaanColors.NostrBlue, style = MaterialTheme.typography.bodyMedium)
                    }
                    is UpdateCheckState.UpToDate -> {
                        Text("คุณใช้เวอร์ชันล่าสุดแล้ว (v${BuildConfig.VERSION_NAME})", color = BaanColors.SafeGreen, fontWeight = FontWeight.Bold)
                    }
                    is UpdateCheckState.Available -> {
                        Text(
                            "พบเวอร์ชันใหม่ v${updateState.info.versionName}!",
                            color = BaanColors.NostrBlue,
                            fontWeight = FontWeight.Bold
                        )
                        if (updateState.info.releaseNotes.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(updateState.info.releaseNotes.take(200), style = MaterialTheme.typography.bodySmall, color = BaanColors.TextSecondary)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = { onDownloadUpdate(updateState.info) },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = BaanColors.NostrBlue)
                        ) {
                            Text("ดาวน์โหลด v${updateState.info.versionName}")
                        }
                    }
                    is UpdateCheckState.Downloading -> {
                        Text(
                            "กำลังดาวน์โหลด v${updateState.info.versionName}... ${updateState.progressPct}%",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            color = BaanColors.NostrBlue
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { updateState.progressPct / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    is UpdateCheckState.ReadyToInstall -> {
                        Button(
                            onClick = onInstallDownloadedApk,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = BaanColors.SafeGreen)
                        ) {
                            Text("ติดตั้ง v${updateState.info.versionName} ทันที")
                        }
                    }
                    is UpdateCheckState.Error -> {
                        Text(updateState.message, color = BaanColors.SosRed, style = MaterialTheme.typography.bodySmall)
                    }
                    UpdateCheckState.Idle -> Unit
                }

                if (updateState !is UpdateCheckState.Downloading && updateState !is UpdateCheckState.Available && updateState !is UpdateCheckState.ReadyToInstall) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(onClick = onCheckUpdates, shape = RoundedCornerShape(12.dp)) {
                        Text("ตรวจหาเวอร์ชันใหม่")
                    }
                }
            }

            // 3. Radio Diagnostics & Power Management
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.BluetoothConnected, contentDescription = null, tint = BaanColors.TealPrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("เครื่องใกล้ตัว & การประหยัดพลังงาน", style = MaterialTheme.typography.titleSmall)
                }
                Spacer(modifier = Modifier.height(8.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BaanColors.SurfaceMuted, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "BT: ${if (radioHealth.bluetoothOn) "เปิด" else "ปิด"} • Wi-Fi: ${if (radioHealth.wifiOn) "เปิด" else "ปิด"} • พิกัด: ${if (radioHealth.locationOn) "เปิด" else "ปิด"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (radioHealth.bluetoothOn) BaanColors.TealDark else BaanColors.SosRed
                    )
                    Text("BLE-Direct: ${radioHealth.bleStatus}", style = MaterialTheme.typography.bodySmall, color = BaanColors.TextSecondary)
                    Text("Nearby GNC: ${radioHealth.gncStatus}", style = MaterialTheme.typography.bodySmall, color = BaanColors.TextSecondary)
                    Text(
                        text = "นโยบายตอนพับแอป: รับ ว.2 + SOS ทันที, พักการส่งรูปใหญ่จนกว่าจะเปิดแอป",
                        style = MaterialTheme.typography.bodySmall,
                        color = BaanColors.TealDark
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (!radioHealth.batteryUnrestricted) {
                    OutlinedButton(
                        onClick = onRequestBatteryExemption,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("ปลดล็อกไม่จำกัดแบต (กัน Android แช่แข็งวิทยุตอนปิดจอ)")
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                } else {
                    Text(
                        text = "✓ ปลดล็อกรับวิทยุ ว.2 ตอนปิดหน้าจอเรียบร้อยแล้ว",
                        style = MaterialTheme.typography.bodySmall,
                        color = BaanColors.SafeGreen,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (peers.isEmpty()) {
                    Text(
                        "ยังไม่พบเครื่องในครอบครัวระยะใกล้ (กำลังสแกนอัตโนมัติ...)",
                        style = MaterialTheme.typography.bodySmall,
                        color = BaanColors.TextSecondary
                    )
                } else {
                    peers.forEach { peer ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = peer.deviceId != null) {
                                    peer.deviceId?.let {
                                        onSelectDirectChat(it)
                                        onDismiss()
                                    }
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                MemberAvatar(peer.displayName, size = 30.dp, isOnline = peer.connected)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(peer.displayName, fontWeight = FontWeight.SemiBold)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("[${peer.transport}]", style = MaterialTheme.typography.labelSmall, color = BaanColors.TealPrimary)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (peer.connected) "เชื่อมแล้ว" else "กำลังเชื่อม...",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (peer.connected) BaanColors.SafeGreen else BaanColors.RadioAmber
                                )
                                if (peer.deviceId != null) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "แชทส่วนตัว", tint = BaanColors.DmPurple, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = BaanColors.Hairline)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.BatterySaver, contentDescription = null, tint = BaanColors.RadioAmber)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("โหมดประหยัดแบตสูงสุด", fontWeight = FontWeight.SemiBold)
                            Text("ลดรอบสแกนเมื่อไฟดับยาวหลายวัน", style = MaterialTheme.typography.bodySmall, color = BaanColors.TextSecondary)
                        }
                    }
                    Switch(checked = config.batterySaverMode, onCheckedChange = onSetBatterySaver)
                }
            }

            // 4. Nostr Public Relays
            SettingsCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Cloud, contentDescription = null, tint = BaanColors.NostrBlue)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Nostr Public Relays (เมื่อมีเน็ต)", style = MaterialTheme.typography.titleSmall)
                    }
                    TextButton(onClick = { editingRelays = !editingRelays }) {
                        Text(if (editingRelays) "ปิด" else "แก้ไข")
                    }
                }
                relays.forEach { relay ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .background(if (relay.connected) BaanColors.SafeGreen else Color(0xFF9CA3AF), CircleShape)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(relay.url.removePrefix("wss://"), style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(
                            text = if (relay.connected) "ออนไลน์" else "ออฟไลน์",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (relay.connected) BaanColors.SafeGreen else BaanColors.TextSecondary
                        )
                    }
                }
                if (editingRelays) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = relaysDraft,
                        onValueChange = { relaysDraft = it },
                        label = { Text("ใส่ URL Relay บรรทัดละ 1 แห่ง") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onUpdateRelays(relaysDraft); editingRelays = false }) { Text("บันทึก") }
                        OutlinedButton(onClick = {
                            relaysDraft = FamilyPrefs.DEFAULT_RELAYS.joinToString("\n")
                            onUpdateRelays(relaysDraft)
                            editingRelays = false
                        }) { Text("ค่าเริ่มต้น") }
                    }
                }
            }

            // 5. Offline APK Share
            SettingsCard {
                Text("แชร์ไฟล์ติดตั้ง APK แบบไร้เน็ต", style = MaterialTheme.typography.titleSmall)
                Text(
                    "ส่งแอปนี้ให้คนในบ้านติดตั้งได้ทันทีแม้ไม่มีอินเทอร์เน็ต",
                    style = MaterialTheme.typography.bodySmall,
                    color = BaanColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val intent = ApkShareHelper.createShareIntent(context)
                            if (intent != null) {
                                context.startActivity(android.content.Intent.createChooser(intent, "แชร์ไฟล์ BaanLink.apk"))
                            } else {
                                Toast.makeText(context, "ไม่สามารถเตรียมไฟล์ APK ได้", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("ส่งไฟล์ APK")
                    }
                    Button(
                        onClick = onToggleApkHttpServer,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (apkServerUrl != null) BaanColors.SosRed else BaanColors.TealPrimary
                        )
                    ) {
                        Icon(Icons.Default.WifiTethering, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (apkServerUrl != null) "ปิดลิงก์โหลด" else "เปิด QR โหลด")
                    }
                }
                if (apkServerUrl != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(apkServerUrl, style = MaterialTheme.typography.titleSmall, color = BaanColors.TealPrimary)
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

            // 6. Leave Family
            OutlinedButton(
                onClick = { confirmLeave = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, BaanColors.SosRed)
            ) {
                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, tint = BaanColors.SosRed)
                Spacer(modifier = Modifier.width(8.dp))
                Text("ออกจากวงครอบครัวนี้", color = BaanColors.SosRed, fontWeight = FontWeight.Bold)
            }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("ออกจากวงครอบครัว?") },
            text = { Text("ข้อความและคีย์เข้ารหัสของวงนี้บนเครื่องจะถูกลบออก คุณสามารถสแกน QR เข้าใหม่ได้ภายหลัง") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmLeave = false
                        onDismiss()
                        onLeaveFamily()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BaanColors.SosRed)
                ) { Text("ยืนยันออก") }
            },
            dismissButton = {
                TextButton(onClick = { confirmLeave = false }) { Text("ยกเลิก") }
            }
        )
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = BaanColors.Surface,
        shadowElevation = 1.dp,
        border = BorderStroke(1.dp, BaanColors.Hairline)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}
