package com.baanlink.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddHome
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.baanlink.app.ui.theme.BaanTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    darkMode: Boolean,
    onToggleDarkMode: () -> Unit,
    onCreateFamily: (familyName: String, nickname: String) -> Unit,
    onJoinFamily: (inviteUri: String, nickname: String) -> String?
) {
    val colors = BaanTheme.colors
    var nickname by remember { mutableStateOf("") }
    var familyName by remember { mutableStateOf("บ้านของเรา") }
    var manualInviteCode by remember { mutableStateOf("") }
    var showCreateForm by remember { mutableStateOf(false) }
    var showManualJoin by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val quickNames = listOf("พ่อ", "แม่", "ลูก", "พี่", "น้อง", "ตา/ยาย")

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = colors.canvas
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TactileCard(
                    onClick = onToggleDarkMode,
                    modifier = Modifier.size(42.dp),
                    containerColor = colors.surfaceMuted,
                    shadowElevation = 0.dp,
                    shape = CircleShape
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (darkMode) Icons.Default.LightMode else Icons.Default.DarkMode,
                            contentDescription = "สลับโหมดมืด/สว่าง",
                            tint = if (darkMode) colors.radioAmber else colors.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(70.dp)
                    .background(colors.tealPrimary, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Hub,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(36.dp)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(text = "BaanLink", style = MaterialTheme.typography.headlineLarge, color = colors.textPrimary)
            Text(text = "สื่อสารครอบครัว ไร้เน็ตก็ถึง", style = MaterialTheme.typography.titleMedium, color = colors.tealPrimary)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "ใช้งานง่ายสำหรับทุกคนในบ้าน ทั้งแชท วิทยุ ว.2 และแจ้งฉุกเฉิน SOS\nทำงานได้ทั้งตอนมีเน็ตและตอนเน็ตล่มทุกระบบ",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(20.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = colors.surface,
                shadowElevation = if (colors.isDark) 0.dp else 2.dp,
                border = BorderStroke(1.dp, colors.hairline)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text("1. ชื่อของคุณในวงครอบครัว", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = nickname,
                        onValueChange = {
                            nickname = it
                            errorMessage = null
                        },
                        placeholder = { Text("แตะเลือกด้านล่าง หรือพิมพ์ชื่อเล่น") },
                        textStyle = MaterialTheme.typography.bodyLarge,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        quickNames.forEach { preset ->
                            FilterChip(
                                selected = nickname == preset,
                                onClick = {
                                    nickname = preset
                                    errorMessage = null
                                },
                                label = { Text(preset, fontWeight = FontWeight.SemiBold) }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = colors.surface,
                shadowElevation = if (colors.isDark) 0.dp else 2.dp,
                border = BorderStroke(1.dp, colors.hairline)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text("2. เริ่มใช้งานวงครอบครัว", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    Spacer(modifier = Modifier.height(12.dp))

                    Button(
                        onClick = {
                            if (nickname.isBlank()) {
                                errorMessage = "กรุณาเลือกหรือใส่ชื่อของคุณด้านบนก่อน"
                            } else {
                                showCreateForm = !showCreateForm
                                showManualJoin = false
                                errorMessage = null
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.tealPrimary)
                    ) {
                        Icon(Icons.Default.AddHome, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("สร้างวงครอบครัวใหม่ (เครื่องหลัก)", fontWeight = FontWeight.Bold, color = Color.White)
                    }

                    if (showCreateForm) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = familyName,
                            onValueChange = { familyName = it },
                            label = { Text("ชื่อวงครอบครัว") },
                            textStyle = MaterialTheme.typography.bodyLarge,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                val cleanNick = nickname.trim()
                                if (cleanNick.isEmpty()) {
                                    errorMessage = "กรุณาใส่ชื่อของคุณ"
                                } else {
                                    onCreateFamily(familyName.ifBlank { "บ้านของเรา" }, cleanNick)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("ยืนยันสร้างวงและรับ QR", fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedButton(
                        onClick = {
                            if (nickname.isBlank()) {
                                errorMessage = "กรุณาเลือกหรือใส่ชื่อของคุณด้านบนก่อน"
                            } else {
                                errorMessage = null
                                showQrScanner = true
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.5.dp, colors.tealPrimary)
                    ) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = colors.tealPrimary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("สแกน QR เข้าร่วมวงครอบครัว", fontWeight = FontWeight.Bold, color = colors.tealPrimary)
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        OutlinedButton(
                            onClick = {
                                showManualJoin = !showManualJoin
                                showCreateForm = false
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("หรือวางโค้ดเชิญด้วยตัวเอง")
                        }
                    }

                    if (showManualJoin) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = manualInviteCode,
                            onValueChange = {
                                manualInviteCode = it
                                errorMessage = null
                            },
                            label = { Text("วางโค้ด baanlink://v1?...") },
                            modifier = Modifier.fillMaxWidth(),
                            maxLines = 3,
                            shape = RoundedCornerShape(14.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                val cleanNick = nickname.trim()
                                if (cleanNick.isEmpty()) {
                                    errorMessage = "กรุณาใส่ชื่อของคุณ"
                                } else {
                                    errorMessage = onJoinFamily(manualInviteCode, cleanNick)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("เข้าร่วมวง", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (errorMessage != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = errorMessage!!,
                    color = colors.sosRed,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
        }
    }

    if (showQrScanner) {
        QrScannerDialog(
            onQrScanned = { scanned ->
                showQrScanner = false
                errorMessage = onJoinFamily(scanned, nickname.trim())
            },
            onDismiss = { showQrScanner = false }
        )
    }
}
