package com.baanlink.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.baanlink.app.BaanLinkApp
import com.baanlink.app.crypto.FamilyCrypto
import com.baanlink.app.media.IncomingSpeaker
import com.baanlink.app.media.MediaHelper
import com.baanlink.app.media.VoiceNotePlayer
import com.baanlink.app.media.VoiceNoteRecorder
import com.baanlink.app.model.AppUpdateInfo
import com.baanlink.app.model.FamilyConfig
import com.baanlink.app.model.FamilyMember
import com.baanlink.app.model.PacketType
import com.baanlink.app.model.PeerInfo
import com.baanlink.app.model.RadioHealth
import com.baanlink.app.model.RelayStatus
import com.baanlink.app.model.StoredMessage
import com.baanlink.app.service.ApkShareHelper
import com.baanlink.app.service.MeshForegroundService
import com.baanlink.app.service.UpdateCheckState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

class BaanLinkViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as BaanLinkApp
    private val prefs = app.familyPrefs
    private val db = app.messageDatabase
    private val coordinator = app.syncCoordinator
    val updateManager = app.updateManager

    private val voiceRecorder = VoiceNoteRecorder(app)
    private val voicePlayer = VoiceNotePlayer(app)
    private val inviteHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    val config: StateFlow<FamilyConfig?> = prefs.configFlow
    val darkMode: StateFlow<Boolean> = prefs.darkModeFlow
    val fontScalePreset: StateFlow<com.baanlink.app.model.AppFontScalePreset> = prefs.fontPresetFlow
    val oemWizardCompleted: StateFlow<Boolean> = prefs.oemWizardCompletedFlow
    val allMessages: StateFlow<List<StoredMessage>> = coordinator.messages
    val peers: StateFlow<List<PeerInfo>> = coordinator.peers
    val familyMembers: StateFlow<List<FamilyMember>> = coordinator.familyMembers
    val relayStatuses: StateFlow<List<RelayStatus>> = coordinator.relayStatuses
    val radioHealth: StateFlow<RadioHealth> = coordinator.radioHealth
    val updateState: StateFlow<UpdateCheckState> = updateManager.state
    val playingMessageId: StateFlow<String?> = voicePlayer.playingMessageId

    // Walkie-Talkie state
    val isTransmittingPtt: StateFlow<Boolean> = coordinator.isTransmittingPtt
    val pttAudioLevel: StateFlow<Float> = coordinator.pttAudioLevel
    val incomingSpeaker: StateFlow<IncomingSpeaker?> = coordinator.incomingSpeaker
    val isPttMuted: StateFlow<Boolean> = coordinator.isPttMuted

    // Selected chat channel: null = Group ("ทั้งบ้าน"), non-null = DM with deviceId
    private val _selectedTargetId = MutableStateFlow<String?>(null)
    val selectedTargetId: StateFlow<String?> = _selectedTargetId.asStateFlow()

    private val _lastReadByChannel = MutableStateFlow<Map<String, Long>>(emptyMap())

    val visibleMessages: StateFlow<List<StoredMessage>> = combine(
        allMessages,
        _selectedTargetId,
        config
    ) { msgs, targetId, cfg ->
        val myId = cfg?.deviceId ?: return@combine emptyList()
        if (targetId == null) {
            msgs.filter { !it.packet.isDirectMessage }
        } else {
            msgs.filter { msg ->
                val p = msg.packet
                p.isDirectMessage && (
                    (p.senderId == myId && p.targetId == targetId) ||
                        (p.senderId == targetId && p.targetId == myId)
                    )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Latest Safe/SOS check-in per family member for the Emergency Safety Board. */
    val latestSafetyUpdates: StateFlow<List<StoredMessage>> = allMessages.combine(config) { msgs, _ ->
        msgs.filter { it.packet.type == PacketType.SOS || it.packet.type == PacketType.SAFE }
            .groupBy { it.packet.senderId }
            .values
            .map { list -> list.maxBy { it.packet.timestampMs } }
            .sortedByDescending { it.packet.timestampMs }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val unreadCounts: StateFlow<Map<String, Int>> = combine(
        allMessages,
        _selectedTargetId,
        _lastReadByChannel,
        config
    ) { msgs, currentTarget, lastRead, cfg ->
        val myId = cfg?.deviceId ?: return@combine emptyMap()
        val counts = mutableMapOf<String, Int>()
        for (m in msgs) {
            if (m.isMine) continue
            val p = m.packet
            val chKey = when {
                !p.isDirectMessage -> CHANNEL_GROUP
                p.targetId == myId -> p.senderId
                else -> continue
            }
            val activeKey = currentTarget ?: CHANNEL_GROUP
            if (chKey == activeKey) continue
            val seenAt = lastRead[chKey] ?: 0L
            if (m.receivedAtMs > seenAt) {
                counts[chKey] = (counts[chKey] ?: 0) + 1
            }
        }
        counts
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _isRecordingVoice = MutableStateFlow(false)
    val isRecordingVoice: StateFlow<Boolean> = _isRecordingVoice.asStateFlow()

    private val _recordingSeconds = MutableStateFlow(0)
    val recordingSeconds: StateFlow<Int> = _recordingSeconds.asStateFlow()

    private val _isPttVoiceFallback = MutableStateFlow(false)
    val isPttVoiceFallback: StateFlow<Boolean> = _isPttVoiceFallback.asStateFlow()

    private val _pttElapsedSeconds = MutableStateFlow(0)
    val pttElapsedSeconds: StateFlow<Int> = _pttElapsedSeconds.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _apkServerUrl = MutableStateFlow<String?>(null)
    val apkServerUrl: StateFlow<String?> = _apkServerUrl.asStateFlow()

    private var recordTimerJob: Job? = null
    private var pttTimerJob: Job? = null

    init {
        prefs.currentConfig?.let { cfg ->
            db.refresh(cfg.groupId)
        }
        viewModelScope.launch {
            delay(2500L)
            updateManager.checkForUpdates(manual = false)
        }
        viewModelScope.launch {
            coordinator.selfRemovedEvents.collect { reason ->
                leaveFamily()
                showBanner(reason)
            }
        }
    }

    fun toggleDarkMode() {
        prefs.setDarkMode(!prefs.darkModeFlow.value)
    }

    fun setFontScalePreset(preset: com.baanlink.app.model.AppFontScalePreset) {
        prefs.setFontScalePreset(preset)
        showBanner("ปรับขนาดตัวอักษรเป็น \"${preset.label}\" แล้ว")
    }

    fun removeMemberAsAdmin(member: FamilyMember) {
        coordinator.removeMemberAsAdmin(member.deviceId, member.nickname)
        if (_selectedTargetId.value == member.deviceId) {
            _selectedTargetId.value = null
        }
        showBanner("นำ \"${member.nickname}\" ออกจากรายชื่อสมาชิกแล้ว")
    }

    fun clearAllMessagesAsAdmin() {
        coordinator.clearAllMessagesAsAdmin()
        showBanner("ลบข้อความทั้งหมดในวงครอบครัวแล้ว")
    }

    fun renameFamilyAsAdmin(newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        coordinator.renameFamilyAsAdmin(clean)
        showBanner("เปลี่ยนชื่อกลุ่มเป็น \"$clean\" แล้ว (ซิงก์ทุกเครื่องอัตโนมัติ)")
    }

    fun updateMyAvatarIcon(iconKey: String) {
        coordinator.updateMyAvatarIcon(iconKey)
        showBanner("เปลี่ยนไอคอนประจำตัวเรียบร้อยแล้ว")
    }

    fun claimAdminForLegacyGroup() {
        prefs.claimAdminForLegacyGroup()
        coordinator.broadcastAdminIdentityLock()
        showBanner("ตั้งเครื่องนี้เป็นเครื่องหลักเรียบร้อยแล้ว (อย่าลืมสำรอง Admin Recovery Link)")
    }

    /**
     * One-time legacy Host Admin recovery for pre-v1.0.11 groups where adminSecretHash is not yet set.
     * Restores the original adminDeviceId, seals the group with a new 256-bit adminSecret, and syncs
     * the public commitment hash to all family devices.
     */
    fun restoreLegacyHostAdmin(): Boolean {
        val updated = prefs.restoreLegacyHostAdmin() ?: return false
        db.removeMemberEntry(updated.groupId, updated.deviceId)
        db.refresh(updated.groupId)
        startNetworking(forceRestart = true)
        coordinator.broadcastAdminIdentityLock()
        showBanner("กู้คืนสิทธิ์เจ้าบ้านสำเร็จแล้ว! กรุณาเก็บ Admin Recovery Link / QR ไว้ส่วนตัว")
        return true
    }

    /**
     * Promotes an already-joined device in-place back to Host Admin using a private
     * `baanlink://admin-v1?...` Admin Recovery URI, plain text, or remote `.txt` URL.
     */
    fun restoreAdminByInput(
        rawInput: String,
        onResult: (errorMessage: String?) -> Unit
    ) {
        val direct = FamilyCrypto.parseAdminRecoveryUri(rawInput)
        if (direct != null) {
            onResult(applyInPlaceAdminRecovery(direct))
            return
        }
        val remoteUrl = FamilyCrypto.extractRemoteHttpUrl(rawInput)
        if (remoteUrl == null) {
            onResult("ไม่พบลิงก์กู้คืนเจ้าบ้าน (baanlink://admin-v1?...) ที่ถูกต้อง")
            return
        }
        viewModelScope.launch {
            val fetched = fetchRemoteTextFile(remoteUrl)
            val err = fetched.fold(
                onSuccess = { body ->
                    val parsed = FamilyCrypto.parseAdminRecoveryUri(body)
                    if (parsed != null) {
                        applyInPlaceAdminRecovery(parsed)
                    } else {
                        "ไม่พบโค้ด baanlink://admin-v1?... ภายในไฟล์ข้อความจากลิงก์นี้"
                    }
                },
                onFailure = { e ->
                    "เปิดลิงก์กู้คืนไม่ได้ (${e.message?.take(40) ?: "กรุณาเช็กอินเทอร์เน็ต"})"
                }
            )
            onResult(err)
        }
    }

    private fun applyInPlaceAdminRecovery(recovery: com.baanlink.app.crypto.FamilyAdminRecovery): String? {
        return prefs.promoteCurrentDeviceWithRecovery(recovery).fold(
            onSuccess = { updated ->
                db.removeMemberEntry(updated.groupId, updated.deviceId)
                db.refresh(updated.groupId)
                startNetworking(forceRestart = true)
                coordinator.broadcastAdminIdentityLock()
                showBanner("กู้คืนสิทธิ์เจ้าบ้านของ \"${updated.familyName}\" สำเร็จแล้ว")
                null
            },
            onFailure = { e ->
                e.message ?: "ไม่สามารถกู้คืนสิทธิ์เจ้าบ้านได้"
            }
        )
    }

    fun rotateFamilyKeyAsAdmin() {
        val oldGroupId = prefs.currentConfig?.groupId
        val updated = prefs.rotateFamilyKey() ?: return
        if (oldGroupId != null) db.clearGroup(oldGroupId)
        _selectedTargetId.value = null
        db.refresh(updated.groupId)
        startNetworking(forceRestart = true)
        showBanner("สร้างคีย์วงครอบครัวใหม่แล้ว กรุณาให้สมาชิกที่เหลือสแกน QR ใหม่")
    }

    fun checkUpdatesManually() {
        viewModelScope.launch {
            updateManager.checkForUpdates(manual = true)
        }
    }

    fun checkUpdatesIfDue() {
        viewModelScope.launch {
            updateManager.checkForUpdates(manual = false)
        }
    }

    fun downloadAndInstallUpdate(info: AppUpdateInfo, onReadyToInstall: (File) -> Unit) {
        viewModelScope.launch {
            val file = updateManager.downloadUpdate(info)
            if (file != null) {
                onReadyToInstall(file)
            }
        }
    }

    fun dismissUpdateBanner() {
        updateManager.dismissNotice()
    }

    fun selectChannel(targetDeviceId: String?) {
        val now = System.currentTimeMillis()
        val prevKey = _selectedTargetId.value ?: CHANNEL_GROUP
        val nextKey = targetDeviceId ?: CHANNEL_GROUP
        _lastReadByChannel.value = _lastReadByChannel.value + (prevKey to now) + (nextKey to now)
        _selectedTargetId.value = targetDeviceId
    }

    fun currentTargetMember(): FamilyMember? {
        val tid = _selectedTargetId.value ?: return null
        return familyMembers.value.firstOrNull { it.deviceId == tid }
    }

    fun startNetworking(forceRestart: Boolean = false) {
        if (prefs.currentConfig != null) {
            try {
                MeshForegroundService.start(app, forceRestart = forceRestart)
            } catch (_: Exception) {
                coordinator.startIfConfigured(forceRestart = forceRestart)
            }
        }
    }

    fun ensureMeshHealthy() {
        coordinator.ensureMeshHealthy()
    }

    fun createFamily(familyName: String, nickname: String) {
        val cfg = prefs.createNewFamily(familyName, nickname)
        db.refresh(cfg.groupId)
        startNetworking(forceRestart = true)
        showBanner("สร้างวง \"${cfg.familyName}\" เรียบร้อย (เครื่องนี้เป็นเครื่องหลัก)")
    }

    fun joinFamilyByUri(rawUri: String, nickname: String): String? {
        val recovery = FamilyCrypto.parseAdminRecoveryUri(rawUri)
        if (recovery != null) {
            val cfg = prefs.restoreAdminFromRecovery(recovery, fallbackNickname = nickname)
            db.removeMemberEntry(cfg.groupId, cfg.deviceId)
            db.refresh(cfg.groupId)
            startNetworking(forceRestart = true)
            coordinator.broadcastAdminIdentityLock()
            showBanner("กู้คืนสิทธิ์เจ้าบ้านของวง \"${cfg.familyName}\" สำเร็จแล้ว")
            return null
        }
        val invite = FamilyCrypto.parseInviteUri(rawUri)
            ?: return "รหัสหรือ QR วงครอบครัวไม่ถูกต้อง กรุณาลองใหม่"
        val cfg = prefs.joinFamily(
            familyName = invite.familyName,
            familyKeyBase64 = invite.familyKeyBase64,
            nickname = nickname,
            adminDeviceId = invite.adminDeviceId,
            adminSecretHash = invite.adminSecretHash
        )
        db.refresh(cfg.groupId)
        startNetworking(forceRestart = true)
        showBanner("เข้าร่วมวง \"${cfg.familyName}\" สำเร็จ")
        return null
    }

    /**
     * Joins a family or restores Host Admin from:
     * 1. A direct `baanlink://v1?...` (member invite) or `baanlink://admin-v1?...` (Host Admin recovery),
     * 2. Arbitrary plain text containing either URI, OR
     * 3. An `http(s)://` URL pointing to a plain-text file containing either URI.
     */
    fun joinFamilyByInput(
        rawInput: String,
        nickname: String,
        onResult: (errorMessage: String?) -> Unit
    ) {
        val cleanNick = nickname.trim()
        val directRecovery = FamilyCrypto.parseAdminRecoveryUri(rawInput)
        if (directRecovery != null) {
            if (cleanNick.isEmpty() && directRecovery.nickname.isBlank()) {
                onResult("กรุณาใส่ชื่อของคุณ")
                return
            }
            onResult(joinFamilyByUri(rawInput, cleanNick))
            return
        }
        if (FamilyCrypto.parseInviteUri(rawInput) != null) {
            if (cleanNick.isEmpty()) {
                onResult("กรุณาใส่ชื่อของคุณ")
                return
            }
            onResult(joinFamilyByUri(rawInput, cleanNick))
            return
        }
        val remoteUrl = FamilyCrypto.extractRemoteHttpUrl(rawInput)
        if (remoteUrl == null) {
            onResult("ไม่พบโค้ด baanlink://... หรือลิงก์ไฟล์ข้อความที่ถูกต้อง")
            return
        }
        viewModelScope.launch {
            val fetched = fetchRemoteTextFile(remoteUrl)
            val err = fetched.fold(
                onSuccess = { body ->
                    val rec = FamilyCrypto.parseAdminRecoveryUri(body)
                    when {
                        rec != null -> {
                            if (cleanNick.isEmpty() && rec.nickname.isBlank()) {
                                "กรุณาใส่ชื่อของคุณ"
                            } else {
                                joinFamilyByUri(body, cleanNick)
                            }
                        }
                        FamilyCrypto.parseInviteUri(body) != null -> {
                            if (cleanNick.isEmpty()) {
                                "กรุณาใส่ชื่อของคุณ"
                            } else {
                                joinFamilyByUri(body, cleanNick)
                            }
                        }
                        else -> "ไม่พบโค้ด baanlink://... ภายในไฟล์ข้อความจากลิงก์นี้"
                    }
                },
                onFailure = { e ->
                    "เปิดลิงก์เชิญไม่ได้ (${e.message?.take(40) ?: "กรุณาเช็กอินเทอร์เน็ต"})"
                }
            )
            onResult(err)
        }
    }

    private suspend fun fetchRemoteTextFile(remoteUrl: String): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val req = Request.Builder()
                    .url(remoteUrl)
                    .header("Accept", "text/plain, text/*;q=0.9, */*;q=0.5")
                    .header("User-Agent", "BaanLink-Android")
                    .build()
                inviteHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure<String>(Exception("HTTP ${resp.code}"))
                    }
                    val stream = resp.body?.byteStream()
                        ?: return@withContext Result.failure<String>(Exception("ไม่พบเนื้อหาไฟล์"))
                    val buf = ByteArray(64 * 1024)
                    var total = 0
                    while (total < buf.size) {
                        val r = stream.read(buf, total, buf.size - total)
                        if (r <= 0) break
                        total += r
                    }
                    Result.success(String(buf, 0, total, Charsets.UTF_8))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    fun sendText(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val target = currentTargetMember()
        coordinator.sendPacket(
            type = PacketType.TEXT,
            text = clean,
            targetId = target?.deviceId,
            targetName = target?.nickname
        )
    }

    fun sendSafeCheckIn(note: String = "ฉันปลอดภัยดี") {
        viewModelScope.launch(Dispatchers.IO) {
            val loc = MediaHelper.getLastKnownLocation(app)
            val battery = MediaHelper.getBatteryPercent(app)
            coordinator.sendPacket(
                type = PacketType.SAFE,
                text = note,
                targetId = null,
                targetName = null,
                lat = loc?.latitude,
                lng = loc?.longitude,
                batteryPct = battery
            )
            showBanner("ส่งแจ้ง \"ฉันปลอดภัยดี\" ถึงทุกคนในบ้านแล้ว")
        }
    }

    fun sendSosAlert(note: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val loc = MediaHelper.getLastKnownLocation(app)
            val battery = MediaHelper.getBatteryPercent(app)
            val msg = note.trim().ifBlank { "ขอความช่วยเหลือด่วน! ติดต่อกลับด้วย" }
            coordinator.sendPacket(
                type = PacketType.SOS,
                text = msg,
                targetId = null,
                targetName = null,
                lat = loc?.latitude,
                lng = loc?.longitude,
                batteryPct = battery
            )
            showBanner("ส่งสัญญาณ SOS ฉุกเฉินถึงทุกคนในบ้านแล้ว")
        }
    }

    fun sendCompressedImage(uri: Uri) {
        val target = currentTargetMember()
        viewModelScope.launch(Dispatchers.IO) {
            showBanner("กำลังย่อรูปเพื่อส่ง...")
            val compressed = MediaHelper.compressImageToBase64(app, uri)
            if (compressed == null) {
                showBanner("ไม่สามารถอ่านรูปภาพนี้ได้")
                return@launch
            }
            coordinator.sendPacket(
                type = PacketType.IMAGE,
                text = "รูปภาพ (${compressed.byteSize / 1024} KB)",
                targetId = target?.deviceId,
                targetName = target?.nickname,
                mediaBase64 = compressed.base64,
                mediaMime = compressed.mimeType
            )
            val dest = target?.let { "ถึง ${it.nickname}" } ?: "เข้ากลุ่ม"
            showBanner("ส่งรูปภาพ$dest แล้ว (${compressed.byteSize / 1024} KB)")
        }
    }

    fun startVoiceRecording() {
        if (_isRecordingVoice.value) return
        voicePlayer.stop()
        if (voiceRecorder.start()) {
            _isRecordingVoice.value = true
            _recordingSeconds.value = 0
            recordTimerJob?.cancel()
            recordTimerJob = viewModelScope.launch {
                while (isActive && _isRecordingVoice.value) {
                    delay(1000)
                    val next = _recordingSeconds.value + 1
                    _recordingSeconds.value = next
                    if (next >= 15) {
                        stopAndSendVoiceRecording()
                        break
                    }
                }
            }
        } else {
            showBanner("เปิดไมโครโฟนไม่ได้ กรุณาอนุญาตสิทธิ์ไมโครโฟน")
        }
    }

    fun stopAndSendVoiceRecording() {
        if (!_isRecordingVoice.value) return
        recordTimerJob?.cancel()
        _isRecordingVoice.value = false
        val target = currentTargetMember()
        viewModelScope.launch(Dispatchers.IO) {
            val recorded = voiceRecorder.stopAndEncode()
            if (recorded == null) {
                showBanner("เสียงสั้นเกินไป ยกเลิกการส่ง")
                return@launch
            }
            coordinator.sendPacket(
                type = PacketType.VOICE,
                text = "คลิปเสียง ${recorded.durationSec} วินาที",
                targetId = target?.deviceId,
                targetName = target?.nickname,
                mediaBase64 = recorded.base64,
                mediaMime = "audio/mp4",
                durationSec = recorded.durationSec
            )
            val dest = target?.let { "ถึง ${it.nickname}" } ?: "เข้ากลุ่ม"
            showBanner("ส่งคลิปเสียง$dest (${recorded.durationSec} วิ)")
        }
    }

    fun cancelVoiceRecording() {
        recordTimerJob?.cancel()
        _isRecordingVoice.value = false
        _recordingSeconds.value = 0
        voiceRecorder.stopAndDiscard()
    }

    fun onWalkieTalkiePress() {
        voicePlayer.stop()
        val target = currentTargetMember()
        val hasLocalForTarget = if (target != null) {
            target.isNearbyOnline
        } else {
            coordinator.connectedNearbyCount > 0
        }
        val hasInternetRelay = coordinator.nostrClient.hasConnectedRelay
        val hasRemoteOnlineMembers = familyMembers.value.any {
            it.onlineStatus == com.baanlink.app.model.MemberOnlineStatus.INTERNET
        }
        val shouldSendInternetPtt = hasInternetRelay && (
            if (target != null) !target.isNearbyOnline
            else (hasRemoteOnlineMembers || !hasLocalForTarget)
        )

        if (hasLocalForTarget || shouldSendInternetPtt) {
            _isPttVoiceFallback.value = false
            val started = coordinator.startLiveWalkieTalkie(
                targetId = target?.deviceId,
                sendLocal = hasLocalForTarget,
                sendInternet = shouldSendInternetPtt
            )
            if (started) {
                _pttElapsedSeconds.value = 0
                pttTimerJob?.cancel()
                pttTimerJob = viewModelScope.launch {
                    while (isActive && coordinator.isTransmittingPtt.value) {
                        delay(1000L)
                        _pttElapsedSeconds.value += 1
                    }
                }
            } else {
                showBanner("ไม่สามารถเปิดไมโครโฟนสำหรับวิทยุได้")
            }
        } else {
            _isPttVoiceFallback.value = true
            startVoiceRecording()
        }
    }

    fun onWalkieTalkieRelease() {
        pttTimerJob?.cancel()
        _pttElapsedSeconds.value = 0
        if (_isPttVoiceFallback.value) {
            _isPttVoiceFallback.value = false
            stopAndSendVoiceRecording()
        } else {
            coordinator.stopLiveWalkieTalkie()
        }
    }

    fun setPttMuted(muted: Boolean) {
        coordinator.setPttMuted(muted)
    }

    fun togglePlayVoice(messageId: String, base64Audio: String) {
        voicePlayer.togglePlay(messageId, base64Audio)
    }

    fun setBatterySaver(enabled: Boolean) {
        prefs.setBatterySaver(enabled)
        coordinator.restartMeshOnly()
        showBanner(
            if (enabled) "เปิดโหมดประหยัดแบตสูงสุด"
            else "กลับสู่โหมดสมดุลอัตโนมัติ"
        )
    }

    fun setAlwaysActiveStandby(enabled: Boolean) {
        prefs.setAlwaysActiveStandby(enabled)
        val cfg = prefs.currentConfig
        if (enabled && cfg != null) {
            startNetworking(forceRestart = false)
            com.baanlink.app.service.MeshWatchdogWorker.schedule(app)
            showBanner("เปิดโหมดเฝ้ารับสัญญาณตลอดเวลาแล้ว")
        } else {
            com.baanlink.app.service.MeshWatchdogWorker.cancel(app)
            coordinator.bleMesh.disarmHardwareWakeScan()
            showBanner("ปิดเฝ้ารับเบื้องหลังแล้ว (จะทำงานเฉพาะตอนเปิดแอป)")
        }
        coordinator.ensureMeshHealthy()
    }

    fun markOemWizardCompleted() {
        prefs.markOemWizardCompleted()
        prefs.clearUnexpectedKillWarning()
        coordinator.ensureMeshHealthy()
    }

    fun clearUnexpectedKillWarning() {
        prefs.clearUnexpectedKillWarning()
        coordinator.ensureMeshHealthy()
    }

    fun updateRelays(relaysText: String) {
        val list = relaysText.lines().map { it.trim() }.filter { it.isNotBlank() }
        prefs.updateRelays(list)
        coordinator.restartNostrOnly()
        showBanner("อัปเดตรายการ Nostr Relays แล้ว")
    }

    fun reconnectAll() {
        coordinator.startIfConfigured(forceRestart = true)
        showBanner("กำลังเชื่อมต่อ Bluetooth / Wi-Fi / Nostr ใหม่...")
    }

    fun toggleApkHttpServer() {
        if (_apkServerUrl.value != null) {
            ApkShareHelper.stopLocalHttpServer()
            _apkServerUrl.value = null
            showBanner("ปิดลิงก์แชร์ APK แล้ว")
        } else {
            val url = ApkShareHelper.startLocalHttpServer(app, viewModelScope)
            if (url != null) {
                _apkServerUrl.value = url
            } else {
                showBanner("กรุณาเปิด Wi-Fi หรือ Mobile Hotspot ก่อนเปิดลิงก์แชร์ APK")
            }
        }
    }

    fun leaveFamily() {
        ApkShareHelper.stopLocalHttpServer()
        _apkServerUrl.value = null
        _selectedTargetId.value = null
        MeshForegroundService.stop(app)
        prefs.currentConfig?.let { db.clearGroup(it.groupId) }
        prefs.leaveFamily()
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    private fun showBanner(message: String) {
        _statusBanner.value = message
    }

    override fun onCleared() {
        voiceRecorder.stopAndDiscard()
        voicePlayer.stop()
        ApkShareHelper.stopLocalHttpServer()
        super.onCleared()
    }

    companion object {
        const val CHANNEL_GROUP = "GROUP"
    }
}
