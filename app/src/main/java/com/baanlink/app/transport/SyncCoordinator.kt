package com.baanlink.app.transport

import android.bluetooth.BluetoothManager
import android.content.Context
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.PowerManager
import com.baanlink.app.crypto.FamilyCrypto
import com.baanlink.app.data.FamilyPrefs
import com.baanlink.app.data.MessageDatabase
import com.baanlink.app.media.IncomingSpeaker
import com.baanlink.app.media.WalkieTalkieEngine
import com.baanlink.app.model.FamilyConfig
import com.baanlink.app.model.FamilyMember
import com.baanlink.app.model.FamilyPacket
import com.baanlink.app.model.MeshFrame
import com.baanlink.app.model.PacketType
import com.baanlink.app.model.PeerInfo
import com.baanlink.app.model.PttAudioPacket
import com.baanlink.app.model.RadioHealth
import com.baanlink.app.model.RelayStatus
import com.baanlink.app.model.StoredMessage
import com.baanlink.app.service.OemPowerHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Ultra-Low-Power Triple-Transport Coordinator:
 * - Foreground: BLE BALANCED + GNC (when Wi-Fi ON) + Nostr + Full Media Sync
 * - Background: BLE Hardware-Filtered LOW_POWER + PendingIntent Hardware Wake + Nostr Heartbeat
 *   (GNC pauses after 60s), receives Walkie-Talkie + SOS immediately, and DEFERS heavy IMAGE transfers!
 */
class SyncCoordinator(
    private val context: Context,
    val prefs: FamilyPrefs,
    val db: MessageDatabase,
    baseHttpClient: okhttp3.OkHttpClient? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Bound incoming packet/crypto/SQLite concurrency to 2 workers so bursts never saturate 64 IO threads
    @OptIn(ExperimentalCoroutinesApi::class)
    private val packetDispatcher = Dispatchers.IO.limitedParallelism(2)

    private val seenPacketLock = Any()
    private val seenPacketIds = object : LinkedHashMap<String, Boolean>(MAX_SEEN_PACKET_IDS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean =
            size > MAX_SEEN_PACKET_IDS
    }

    private var nostrConnectSyncJob: Job? = null
    @Volatile
    private var lastNostrConnectSyncMs: Long = 0L
    @Volatile
    private var lastPresencePublishMs: Long = 0L

    private val _incomingSosAlerts = MutableSharedFlow<FamilyPacket>(extraBufferCapacity = 8)
    val incomingSosAlerts: SharedFlow<FamilyPacket> = _incomingSosAlerts.asSharedFlow()

    private val _selfRemovedEvents = MutableSharedFlow<String>(extraBufferCapacity = 2)
    val selfRemovedEvents: SharedFlow<String> = _selfRemovedEvents.asSharedFlow()

    // Start as false (Background) so OS-initiated cold restarts (START_STICKY / Watchdog / Boot)
    // NEVER leak Foreground GNC Wi-Fi Multicast Lock or BLE BALANCED power overnight.
    // BaanLinkApp.onActivityStarted flips this to true immediately whenever the user opens the UI.
    private val _isAppInForeground = MutableStateFlow(false)
    val isAppInForeground: StateFlow<Boolean> = _isAppInForeground.asStateFlow()

    private val _isBackgroundPowerMode = MutableStateFlow(true)
    val isBackgroundPowerMode: StateFlow<Boolean> = _isBackgroundPowerMode.asStateFlow()

    private val _nostrLastSeenByDevice = MutableStateFlow<Map<String, Long>>(emptyMap())
    private val _presenceTick = MutableStateFlow(System.currentTimeMillis())
    private val _healthTick = MutableStateFlow(0L)

    private var backgroundPauseJob: Job? = null
    private var presenceLoopJob: Job? = null

    val walkieTalkie = WalkieTalkieEngine(context, scope)
    val btAudioCoex = BluetoothAudioCoexMonitor(context)

    val nearbyMesh: NearbyMeshManager = NearbyMeshManager(
        context = context,
        scope = scope,
        onPeerConnected = { ep -> handleLocalPeerConnected(ep, isBle = false) },
        onFrameReceived = { ep, frame -> handleLocalFrame(ep, frame, isBle = false) }
    )

    val bleMesh: BleDirectMeshManager = BleDirectMeshManager(
        context = context,
        scope = scope,
        onPeerConnected = { ep -> handleLocalPeerConnected(ep, isBle = true) },
        onFrameReceived = { ep, frame -> handleLocalFrame(ep, frame, isBle = true) }
    )

    val nostrClient: NostrRelayClient = NostrRelayClient(
        context = context,
        scope = scope,
        onEncryptedEnvelopeReceived = ::handleNostrEnvelope,
        onEventPublishedAck = ::handleNostrPublishedAck,
        onAnyRelayConnected = ::onNostrConnected,
        isMessageAlreadyKnown = ::isKnownMessageId,
        baseHttpClient = baseHttpClient
    )

    private data class IncomingPttEvent(
        val cfg: FamilyConfig,
        val envelope: String,
        val fromEndpointId: String,
        val isBle: Boolean
    )

    private val seenPttChunks = ConcurrentHashMap<String, Long>()
    private val seenPttSessions = ConcurrentHashMap<String, Long>()
    private val incomingPttChannel = Channel<IncomingPttEvent>(
        capacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    private val oemProfile = OemPowerHelper.currentDeviceProfile()

    init {
        // Strictly serialize incoming PTT frames so seq chunks and isEnd NEVER overtake each other
        scope.launch(Dispatchers.IO) {
            for (ev in incomingPttChannel) {
                handleIncomingPtt(ev.cfg, ev.envelope, ev.fromEndpointId, ev.isBle)
            }
        }
        // Automatically protect Bluetooth headsets/earbuds/car audio from GNC/BLE radio contention
        scope.launch(Dispatchers.IO) {
            btAudioCoex.isBluetoothAudioConnected.collect { btAudioActive ->
                nearbyMesh.setBluetoothAudioCoexMode(btAudioActive)
                bleMesh.setBluetoothAudioCoexMode(btAudioActive)
            }
        }
    }

    val messages: StateFlow<List<StoredMessage>> = db.messagesFlow
    val relayStatuses: StateFlow<List<RelayStatus>> = nostrClient.relayStatuses

    val peers: StateFlow<List<PeerInfo>> = combine(nearbyMesh.peers, bleMesh.peers) { gnc, ble ->
        val merged = mutableListOf<PeerInfo>()
        val seenDeviceIds = mutableSetOf<String>()
        for (p in gnc) {
            if (p.deviceId != null) seenDeviceIds.add(p.deviceId)
            merged.add(p)
        }
        for (p in ble) {
            if (p.deviceId != null && seenDeviceIds.contains(p.deviceId) && p.connected) {
                continue
            }
            merged.add(p)
        }
        merged.sortedWith(compareByDescending<PeerInfo> { it.connected }.thenBy { it.displayName })
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    val familyMembers: StateFlow<List<FamilyMember>> = combine(
        db.membersFlow,
        peers,
        _nostrLastSeenByDevice,
        _presenceTick
    ) { stored, livePeers, nostrSeenMap, nowMs ->
        val myId = prefs.currentConfig?.deviceId
        val liveByDeviceId = livePeers.filter { it.connected && it.deviceId != null }
            .associateBy { it.deviceId!! }

        stored.filter { it.deviceId != myId }.map { m ->
            val live = liveByDeviceId[m.deviceId]
            val nostrTs = nostrSeenMap[m.deviceId]
            val onlineViaNostr = nostrTs != null && (nowMs - nostrTs) <= NOSTR_ONLINE_WINDOW_MS
            m.copy(
                isNearbyOnline = live != null,
                isInternetOnline = onlineViaNostr,
                transportLabel = live?.transport ?: if (onlineViaNostr) "Internet" else null
            )
        }.sortedWith(
            compareByDescending<FamilyMember> { it.isNearbyOnline }
                .thenByDescending { it.isInternetOnline }
                .thenBy { it.nickname }
        )
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    val radioHealth: StateFlow<RadioHealth> = combine(
        combine(nearbyMesh.status, bleMesh.status, _isBackgroundPowerMode) { gnc, ble, bg -> Triple(gnc, ble, bg) },
        prefs.wasUnexpectedlyKilledFlow,
        prefs.configFlow,
        _healthTick
    ) { (gncSt, bleSt, bgMode), killed, cfg, _ ->
        buildRadioHealth(
            gncSt = gncSt,
            bleSt = bleSt,
            bgMode = bgMode,
            alwaysActive = cfg?.alwaysActiveStandby ?: true,
            wasKilled = killed
        )
    }.stateIn(
        scope,
        SharingStarted.Eagerly,
        buildRadioHealth("รอเริ่ม", "รอเริ่ม", false, alwaysActive = true, wasKilled = false)
    )

    val isTransmittingPtt: StateFlow<Boolean> = walkieTalkie.isTransmitting
    val pttAudioLevel: StateFlow<Float> = walkieTalkie.txAudioLevel
    val incomingSpeaker: StateFlow<IncomingSpeaker?> = walkieTalkie.incomingSpeaker
    val isPttMuted: StateFlow<Boolean> = walkieTalkie.isMuted

    val connectedNearbyCount: Int
        get() = peers.value.count { it.connected }

    @Volatile
    private var startedGroupId: String? = null

    fun setAppInForeground(inForeground: Boolean) {
        val changed = _isAppInForeground.value != inForeground
        _isAppInForeground.value = inForeground
        if (inForeground) {
            backgroundPauseJob?.cancel()
            backgroundPauseJob = null
            _isBackgroundPowerMode.value = false
            bleMesh.setBackgroundMode(false)
        } else {
            _isBackgroundPowerMode.value = true
            bleMesh.setBackgroundMode(true)
        }

        val cfg = prefs.currentConfig ?: return
        if (changed && startedGroupId != null) {
            startNostrPresenceLoop()
        }

        if (inForeground) {
            bleMesh.ensureHealthy()
            nearbyMesh.resumeForForeground()
            nostrClient.ensureConnected()

            // Immediately publish live presence & sync any deferred images / missed messages
            scope.launch {
                publishNostrPresenceNow(cfg)
                val inv = MeshFrame.Inventory(db.getRecentInventoryItems(cfg.groupId))
                bleMesh.broadcastFrame(inv)
                nearbyMesh.broadcastFrame(inv)
                if (nostrClient.hasConnectedRelay) {
                    val pending = db.getPendingNostrMessages(cfg.groupId, includeHeavyMedia = true)
                    for (msg in pending) {
                        if (!nostrClient.hasConnectedRelay) break
                        nostrClient.publishEncryptedEnvelope(msg.packet.messageId, msg.encryptedEnvelope)
                    }
                }
            }
        } else {
            // Grace period 60s before disconnecting GNC so ongoing foreground image transfer can finish
            backgroundPauseJob?.cancel()
            backgroundPauseJob = scope.launch {
                delay(60_000L)
                var extraWaitMs = 0L
                while (!_isAppInForeground.value && nearbyMesh.hasActiveTransfer && extraWaitMs < 15_000L) {
                    delay(2_000L)
                    extraWaitMs += 2_000L
                }
                if (!_isAppInForeground.value) {
                    nearbyMesh.pauseForBackground()
                }
            }
        }
    }

    fun ensureMeshHealthy() {
        _healthTick.value = System.currentTimeMillis()
        if (prefs.currentConfig == null) return
        if (startedGroupId == null) {
            startIfConfigured(forceRestart = true)
        } else {
            bleMesh.ensureHealthy()
            nostrClient.ensureConnected()
            if (_isAppInForeground.value) {
                nearbyMesh.resumeForForeground()
            }
            _presenceTick.value = System.currentTimeMillis()
        }
    }

    private fun isKnownMessageId(messageId: String): Boolean {
        if (messageId.isBlank() || messageId.startsWith("presence_") || messageId.startsWith("ptt_burst_")) {
            return false
        }
        if (hasSeenPacketId(messageId)) return true
        val existsInDb = db.hasMessage(messageId)
        if (existsInDb) {
            markPacketIdSeen(messageId)
        }
        return existsInDb
    }

    private fun hasSeenPacketId(messageId: String): Boolean {
        if (messageId.isBlank() || messageId.startsWith("presence_")) return false
        synchronized(seenPacketLock) {
            return seenPacketIds.containsKey(messageId)
        }
    }

    private fun markPacketIdSeen(messageId: String): Boolean {
        if (messageId.isBlank() || messageId.startsWith("presence_")) return true
        synchronized(seenPacketLock) {
            if (seenPacketIds.containsKey(messageId)) return false
            seenPacketIds[messageId] = true
            return true
        }
    }

    fun startIfConfigured(forceRestart: Boolean = false) {
        val cfg = prefs.currentConfig ?: return
        if (!forceRestart && startedGroupId == cfg.groupId) {
            bleMesh.ensureHealthy()
            nostrClient.ensureConnected()
            return
        }
        if (startedGroupId != cfg.groupId) {
            synchronized(seenPacketLock) {
                seenPacketIds.clear()
            }
        }
        startedGroupId = cfg.groupId
        db.refresh(cfg.groupId)
        btAudioCoex.start()
        val btAudioActive = btAudioCoex.refresh()
        nearbyMesh.setBluetoothAudioCoexMode(btAudioActive)
        bleMesh.setBluetoothAudioCoexMode(btAudioActive)
        val startInBg = !_isAppInForeground.value
        _isBackgroundPowerMode.value = startInBg
        bleMesh.start(cfg, startInBackground = startInBg)
        nearbyMesh.start(cfg, startPaused = startInBg)
        nostrClient.start(cfg)
        startNostrPresenceLoop()
    }

    fun stop() {
        startedGroupId = null
        backgroundPauseJob?.cancel()
        nostrConnectSyncJob?.cancel()
        nostrConnectSyncJob = null
        presenceLoopJob?.cancel()
        presenceLoopJob = null
        btAudioCoex.stop()
        walkieTalkie.stopTransmit()
        bleMesh.stop()
        nearbyMesh.stop()
        nostrClient.stop()
    }

    fun restartMeshOnly() {
        val cfg = prefs.currentConfig ?: return
        val inBg = !_isAppInForeground.value
        bleMesh.start(cfg, startInBackground = inBg)
        nearbyMesh.start(cfg, startPaused = inBg)
    }

    fun restartNostrOnly() {
        val cfg = prefs.currentConfig ?: return
        nostrClient.start(cfg)
    }

    fun sendPacket(
        type: PacketType,
        text: String? = null,
        targetId: String? = null,
        targetName: String? = null,
        lat: Double? = null,
        lng: Double? = null,
        batteryPct: Int? = null,
        mediaBase64: String? = null,
        mediaMime: String? = null,
        durationSec: Int? = null
    ) {
        val cfg = prefs.currentConfig ?: return
        scope.launch {
            val packet = FamilyPacket(
                messageId = UUID.randomUUID().toString(),
                groupId = cfg.groupId,
                senderId = cfg.deviceId,
                senderName = cfg.nickname,
                senderIcon = cfg.avatarIcon,
                targetId = targetId,
                targetName = targetName,
                type = type,
                text = text,
                lat = lat,
                lng = lng,
                batteryPct = batteryPct,
                mediaBase64 = mediaBase64,
                mediaMime = mediaMime,
                durationSec = durationSec,
                timestampMs = System.currentTimeMillis(),
                ttl = FamilyPacket.DEFAULT_TTL
            )
            val envelope = FamilyCrypto.encryptPacket(packet, cfg.familyKeyBase64)

            if (type != PacketType.PRESENCE) {
                markPacketIdSeen(packet.messageId)
                db.upsertMessage(
                    packet = packet,
                    encryptedEnvelope = envelope,
                    isMine = true,
                    syncedGnc = false,
                    syncedBle = false,
                    syncedNostr = false
                )
            }

            if (nostrClient.hasConnectedRelay) {
                nostrClient.publishEncryptedEnvelope(packet.messageId, envelope)
            }

            val frame = MeshFrame.EncryptedPacket(packet.messageId, envelope, packet.ttl)
            val gncSent = nearbyMesh.broadcastFrame(frame)
            val bleSent = bleMesh.broadcastFrame(frame)

            if (type != PacketType.PRESENCE) {
                if (gncSent > 0) db.markSyncedViaGnc(packet.messageId, cfg.groupId)
                if (bleSent > 0) db.markSyncedViaBle(packet.messageId, cfg.groupId)
            }
        }
    }

    fun removeMemberAsAdmin(targetDeviceId: String, targetName: String) {
        val cfg = prefs.currentConfig ?: return
        if (!cfg.isAdmin || targetDeviceId == cfg.deviceId) return
        scope.launch {
            db.revokeMember(cfg.groupId, targetDeviceId)
            sendPacket(
                type = PacketType.MEMBER_REMOVED,
                text = "เครื่องหลักนำ $targetName ออกจากวงครอบครัว",
                targetId = targetDeviceId,
                targetName = targetName
            )
        }
    }

    /**
     * Host Admin action: wipes ALL chat messages of every type (text, image, voice, Safe, SOS, DM)
     * locally and broadcasts an encrypted CLEAR_CHAT control packet across BLE, GNC, and Nostr
     * so all family members' phones clear old messages too without resurrecting on sync.
     */
    fun clearAllMessagesAsAdmin() {
        val cfg = prefs.currentConfig ?: return
        if (!cfg.isAdmin) return
        scope.launch {
            val cutoffMs = System.currentTimeMillis()
            val packet = FamilyPacket(
                messageId = UUID.randomUUID().toString(),
                groupId = cfg.groupId,
                senderId = cfg.deviceId,
                senderName = cfg.nickname,
                type = PacketType.CLEAR_CHAT,
                text = "เครื่องหลักล้างข้อความทั้งหมดในวงครอบครัว",
                timestampMs = cutoffMs,
                ttl = FamilyPacket.DEFAULT_TTL
            )
            val envelope = FamilyCrypto.encryptPacket(packet, cfg.familyKeyBase64)

            markPacketIdSeen(packet.messageId)
            db.upsertMessage(
                packet = packet,
                encryptedEnvelope = envelope,
                isMine = true,
                syncedGnc = false,
                syncedBle = false,
                syncedNostr = false
            )
            db.clearAllMessagesUpTo(
                groupId = cfg.groupId,
                cutoffMs = cutoffMs,
                keepControlMessageId = packet.messageId
            )

            if (nostrClient.hasConnectedRelay) {
                nostrClient.publishEncryptedEnvelope(packet.messageId, envelope)
            }
            val frame = MeshFrame.EncryptedPacket(packet.messageId, envelope, packet.ttl)
            val gncSent = nearbyMesh.broadcastFrame(frame)
            val bleSent = bleMesh.broadcastFrame(frame)
            if (gncSent > 0) db.markSyncedViaGnc(packet.messageId, cfg.groupId)
            if (bleSent > 0) db.markSyncedViaBle(packet.messageId, cfg.groupId)
        }
    }

    /**
     * Host Admin action: renames the family group locally (instant UI refresh, zero cold start)
     * and broadcasts a GROUP_RENAMED control packet over BLE, GNC, and Nostr to all members.
     */
    fun renameFamilyAsAdmin(newName: String) {
        val cfg = prefs.currentConfig ?: return
        val clean = newName.trim()
        if (!cfg.isAdmin || clean.isEmpty()) return
        scope.launch {
            val nowMs = System.currentTimeMillis()
            prefs.updateFamilyName(clean, tsMs = nowMs)
            val packet = FamilyPacket(
                messageId = UUID.randomUUID().toString(),
                groupId = cfg.groupId,
                senderId = cfg.deviceId,
                senderName = cfg.nickname,
                senderIcon = cfg.avatarIcon,
                type = PacketType.GROUP_RENAMED,
                text = clean,
                timestampMs = nowMs,
                ttl = FamilyPacket.DEFAULT_TTL
            )
            val envelope = FamilyCrypto.encryptPacket(packet, cfg.familyKeyBase64)
            markPacketIdSeen(packet.messageId)
            db.upsertMessage(
                packet = packet,
                encryptedEnvelope = envelope,
                isMine = true,
                syncedGnc = false,
                syncedBle = false,
                syncedNostr = false
            )
            if (nostrClient.hasConnectedRelay) {
                nostrClient.publishEncryptedEnvelope(packet.messageId, envelope)
            }
            val frame = MeshFrame.EncryptedPacket(packet.messageId, envelope, packet.ttl)
            val gncSent = nearbyMesh.broadcastFrame(frame)
            val bleSent = bleMesh.broadcastFrame(frame)
            if (gncSent > 0) db.markSyncedViaGnc(packet.messageId, cfg.groupId)
            if (bleSent > 0) db.markSyncedViaBle(packet.messageId, cfg.groupId)
        }
    }

    /**
     * Any user (member or Host Admin) can change their personal avatar icon and live-sync it
     * to all peers immediately across BLE, GNC, and Nostr with zero cold start.
     */
    fun updateMyAvatarIcon(iconKey: String) {
        val updated = prefs.setAvatarIcon(iconKey) ?: return
        scope.launch {
            val hello = MeshFrame.Hello(
                deviceId = updated.deviceId,
                nickname = updated.nickname,
                avatarIcon = updated.avatarIcon,
                adminSecretHash = if (updated.isAdmin) updated.adminSecretHash else ""
            )
            nearbyMesh.broadcastFrame(hello)
            bleMesh.broadcastFrame(hello)

            val packet = FamilyPacket(
                messageId = "profile_${updated.deviceId}_${System.currentTimeMillis()}",
                groupId = updated.groupId,
                senderId = updated.deviceId,
                senderName = updated.nickname,
                senderIcon = updated.avatarIcon,
                adminSecretHash = updated.adminSecretHash.takeIf { updated.isAdmin && it.isNotBlank() },
                type = PacketType.PROFILE_UPDATE,
                timestampMs = System.currentTimeMillis(),
                ttl = FamilyPacket.DEFAULT_TTL
            )
            val envelope = FamilyCrypto.encryptPacket(packet, updated.familyKeyBase64)
            markPacketIdSeen(packet.messageId)
            db.upsertMessage(
                packet = packet,
                encryptedEnvelope = envelope,
                isMine = true,
                syncedGnc = false,
                syncedBle = false,
                syncedNostr = false
            )
            if (nostrClient.hasConnectedRelay) {
                nostrClient.publishEncryptedEnvelope(packet.messageId, envelope)
            }
            val frame = MeshFrame.EncryptedPacket(packet.messageId, envelope, packet.ttl)
            val gncSent = nearbyMesh.broadcastFrame(frame)
            val bleSent = bleMesh.broadcastFrame(frame)
            if (gncSent > 0) db.markSyncedViaGnc(packet.messageId, updated.groupId)
            if (bleSent > 0) db.markSyncedViaBle(packet.messageId, updated.groupId)
        }
    }

    /**
     * Any member (including Host Admin) can rename themselves and live-sync the new display name
     * across BLE, GNC, and Nostr immediately with zero cold start.
     */
    fun updateMyNickname(newNickname: String) {
        val clean = newNickname.trim()
        if (clean.isEmpty()) return
        val nowMs = System.currentTimeMillis()
        val updated = prefs.updateNickname(clean, tsMs = nowMs) ?: return
        scope.launch {
            val hello = MeshFrame.Hello(
                deviceId = updated.deviceId,
                nickname = updated.nickname,
                avatarIcon = updated.avatarIcon,
                adminSecretHash = if (updated.isAdmin) updated.adminSecretHash else ""
            )
            nearbyMesh.broadcastFrame(hello)
            bleMesh.broadcastFrame(hello)

            val packet = FamilyPacket(
                messageId = "profile_${updated.deviceId}_$nowMs",
                groupId = updated.groupId,
                senderId = updated.deviceId,
                senderName = updated.nickname,
                senderIcon = updated.avatarIcon,
                adminSecretHash = updated.adminSecretHash.takeIf { updated.isAdmin && it.isNotBlank() },
                type = PacketType.PROFILE_UPDATE,
                timestampMs = nowMs,
                ttl = FamilyPacket.DEFAULT_TTL
            )
            val envelope = FamilyCrypto.encryptPacket(packet, updated.familyKeyBase64)
            markPacketIdSeen(packet.messageId)
            db.upsertMessage(
                packet = packet,
                encryptedEnvelope = envelope,
                isMine = true,
                syncedGnc = false,
                syncedBle = false,
                syncedNostr = false
            )
            if (nostrClient.hasConnectedRelay) {
                nostrClient.publishEncryptedEnvelope(packet.messageId, envelope)
            }
            val frame = MeshFrame.EncryptedPacket(packet.messageId, envelope, packet.ttl)
            val gncSent = nearbyMesh.broadcastFrame(frame)
            val bleSent = bleMesh.broadcastFrame(frame)
            if (gncSent > 0) db.markSyncedViaGnc(packet.messageId, updated.groupId)
            if (bleSent > 0) db.markSyncedViaBle(packet.messageId, updated.groupId)
        }
    }

    /**
     * Host Admin action: renames any member in the family group (or self) and syncs the updated
     * nickname live to all phones via a hidden PROFILE_UPDATE control packet (targetId + targetName).
     */
    fun renameMemberAsAdmin(targetDeviceId: String, newNickname: String) {
        val cfg = prefs.currentConfig ?: return
        val clean = newNickname.trim()
        if (!cfg.isAdmin || clean.isEmpty() || targetDeviceId.isBlank()) return
        if (targetDeviceId == cfg.deviceId) {
            updateMyNickname(clean)
            return
        }
        scope.launch {
            val nowMs = System.currentTimeMillis()
            db.upsertMember(
                groupId = cfg.groupId,
                deviceId = targetDeviceId,
                nickname = clean,
                avatarIcon = null
            )
            val packet = FamilyPacket(
                messageId = "rename_${targetDeviceId}_$nowMs",
                groupId = cfg.groupId,
                senderId = cfg.deviceId,
                senderName = cfg.nickname,
                senderIcon = cfg.avatarIcon,
                adminSecretHash = cfg.adminSecretHash.takeIf { it.isNotBlank() },
                targetId = targetDeviceId,
                targetName = clean,
                type = PacketType.PROFILE_UPDATE,
                timestampMs = nowMs,
                ttl = FamilyPacket.DEFAULT_TTL
            )
            val envelope = FamilyCrypto.encryptPacket(packet, cfg.familyKeyBase64)
            markPacketIdSeen(packet.messageId)
            db.upsertMessage(
                packet = packet,
                encryptedEnvelope = envelope,
                isMine = true,
                syncedGnc = false,
                syncedBle = false,
                syncedNostr = false
            )
            if (nostrClient.hasConnectedRelay) {
                nostrClient.publishEncryptedEnvelope(packet.messageId, envelope)
            }
            val frame = MeshFrame.EncryptedPacket(packet.messageId, envelope, packet.ttl)
            val gncSent = nearbyMesh.broadcastFrame(frame)
            val bleSent = bleMesh.broadcastFrame(frame)
            if (gncSent > 0) db.markSyncedViaGnc(packet.messageId, cfg.groupId)
            if (bleSent > 0) db.markSyncedViaBle(packet.messageId, cfg.groupId)
        }
    }

    /**
     * Broadcasts the Host Admin's public adminSecretHash commitment via a hidden PROFILE_UPDATE
     * control packet (100% backward-compatible with v1.0.x devices) so all family phones lock
     * onto the cryptographic Admin Recovery commitment permanently.
     */
    fun broadcastAdminIdentityLock() {
        val cfg = prefs.currentConfig ?: return
        if (!cfg.isAdmin || cfg.adminSecretHash.isBlank()) return
        scope.launch {
            val hello = MeshFrame.Hello(
                deviceId = cfg.deviceId,
                nickname = cfg.nickname,
                avatarIcon = cfg.avatarIcon,
                adminSecretHash = cfg.adminSecretHash
            )
            nearbyMesh.broadcastFrame(hello)
            bleMesh.broadcastFrame(hello)

            val packet = FamilyPacket(
                messageId = "adminlock_${cfg.deviceId}_${System.currentTimeMillis()}",
                groupId = cfg.groupId,
                senderId = cfg.deviceId,
                senderName = cfg.nickname,
                senderIcon = cfg.avatarIcon,
                adminSecretHash = cfg.adminSecretHash,
                type = PacketType.PROFILE_UPDATE,
                timestampMs = System.currentTimeMillis(),
                ttl = FamilyPacket.DEFAULT_TTL
            )
            val envelope = FamilyCrypto.encryptPacket(packet, cfg.familyKeyBase64)
            markPacketIdSeen(packet.messageId)
            db.upsertMessage(
                packet = packet,
                encryptedEnvelope = envelope,
                isMine = true,
                syncedGnc = false,
                syncedBle = false,
                syncedNostr = false
            )
            if (nostrClient.hasConnectedRelay) {
                nostrClient.publishEncryptedEnvelope(packet.messageId, envelope)
            }
            val frame = MeshFrame.EncryptedPacket(packet.messageId, envelope, packet.ttl)
            val gncSent = nearbyMesh.broadcastFrame(frame)
            val bleSent = bleMesh.broadcastFrame(frame)
            if (gncSent > 0) db.markSyncedViaGnc(packet.messageId, cfg.groupId)
            if (bleSent > 0) db.markSyncedViaBle(packet.messageId, cfg.groupId)
        }
    }

    fun startLiveWalkieTalkie(
        targetId: String? = null,
        sendLocal: Boolean = true,
        sendInternet: Boolean = false
    ): Boolean {
        val cfg = prefs.currentConfig ?: return false
        if (sendLocal) {
            bleMesh.boostConnectionPriorityTemporarily()
        }
        return walkieTalkie.startTransmit(
            enableLocalChunks = sendLocal,
            enableInternetBurst = sendInternet,
            onChunkReady = { sessionId, seq, adpcmBase64, isEnd ->
                val ptt = PttAudioPacket(
                    sessionId = sessionId,
                    seq = seq,
                    senderId = cfg.deviceId,
                    senderName = cfg.nickname,
                    targetId = targetId,
                    adpcmBase64 = adpcmBase64,
                    isEnd = isEnd
                )
                val env = FamilyCrypto.encryptPtt(ptt, cfg.familyKeyBase64)
                val frame = MeshFrame.EncryptedPtt(env)
                nearbyMesh.broadcastFrame(frame)
                bleMesh.broadcastFrame(frame)
            },
            onBurstReady = { sessionId, adpcmBase64, _ ->
                if (!nostrClient.hasConnectedRelay) return@startTransmit
                val ptt = PttAudioPacket(
                    sessionId = sessionId,
                    seq = 0,
                    senderId = cfg.deviceId,
                    senderName = cfg.nickname,
                    targetId = targetId,
                    adpcmBase64 = adpcmBase64,
                    isEnd = true,
                    timestampMs = System.currentTimeMillis()
                )
                val env = FamilyCrypto.encryptPtt(ptt, cfg.familyKeyBase64)
                // NIP-78 replaceable d-tag per device so relays keep at most 1 latest burst slot
                nostrClient.publishEncryptedEnvelope("ptt_burst_${cfg.deviceId}", env)
            }
        )
    }

    fun stopLiveWalkieTalkie() {
        walkieTalkie.stopTransmit()
    }

    fun setPttMuted(muted: Boolean) {
        walkieTalkie.setMuted(muted)
    }

    private fun handleLocalPeerConnected(endpointId: String, isBle: Boolean) {
        val cfg = prefs.currentConfig ?: return
        scope.launch {
            val hello = MeshFrame.Hello(
                deviceId = cfg.deviceId,
                nickname = cfg.nickname,
                avatarIcon = cfg.avatarIcon,
                adminSecretHash = if (cfg.isAdmin) cfg.adminSecretHash else ""
            )
            val inv = MeshFrame.Inventory(db.getRecentInventoryItems(cfg.groupId))
            if (isBle) {
                bleMesh.sendFrame(endpointId, hello)
                bleMesh.sendFrame(endpointId, inv)
            } else {
                nearbyMesh.sendFrame(endpointId, hello)
                nearbyMesh.sendFrame(endpointId, inv)
            }
        }
    }

    private fun handleLocalFrame(fromEndpointId: String, frame: MeshFrame, isBle: Boolean) {
        val cfg = prefs.currentConfig ?: return
        if (frame is MeshFrame.EncryptedPtt) {
            incomingPttChannel.trySend(IncomingPttEvent(cfg, frame.envelope, fromEndpointId, isBle))
            return
        }
        // O(1) fast-drop for already-seen EncryptedPackets before coroutine dispatch or AES decryption
        if (frame is MeshFrame.EncryptedPacket && hasSeenPacketId(frame.messageId)) {
            return
        }
        scope.launch(packetDispatcher) {
            when (frame) {
                is MeshFrame.Hello -> {
                    if (frame.deviceId != cfg.deviceId && !db.isMemberRevoked(cfg.groupId, frame.deviceId)) {
                        if (frame.adminSecretHash.isNotBlank() &&
                            cfg.adminDeviceId.isNotBlank() &&
                            frame.deviceId == cfg.adminDeviceId
                        ) {
                            prefs.applyRemoteAdminSecretHash(frame.adminSecretHash)
                        }
                        db.upsertMember(
                            groupId = cfg.groupId,
                            deviceId = frame.deviceId,
                            nickname = frame.nickname,
                            avatarIcon = frame.avatarIcon.takeIf { it.isNotBlank() }
                        )
                        if (isBle) {
                            bleMesh.updatePeerIdentity(fromEndpointId, frame.deviceId, frame.nickname)
                        } else {
                            nearbyMesh.updatePeerIdentity(fromEndpointId, frame.deviceId, frame.nickname)
                        }
                    }
                }
                is MeshFrame.Ping -> Unit
                is MeshFrame.Inventory -> {
                    val inForeground = _isAppInForeground.value
                    val candidateItems = frame.items.filter { item ->
                        if (inForeground) true
                        else item.type == PacketType.SOS ||
                            item.type == PacketType.MEMBER_REMOVED ||
                            item.type == PacketType.CLEAR_CHAT ||
                            item.type == PacketType.GROUP_RENAMED ||
                            item.type == PacketType.PROFILE_UPDATE
                    }
                    val missing = db.findMissingMessageIds(candidateItems.map { it.messageId })
                    if (missing.isNotEmpty()) {
                        val req = MeshFrame.Request(missing)
                        if (isBle) bleMesh.sendFrame(fromEndpointId, req)
                        else nearbyMesh.sendFrame(fromEndpointId, req)
                    }
                }
                is MeshFrame.Request -> {
                    val inForeground = _isAppInForeground.value
                    val toSend = db.getMessagesByIdsPrioritized(cfg.groupId, frame.messageIds)
                        .filter { msg ->
                            inForeground || !msg.packet.type.isHeavyMedia
                        }
                    for (msg in toSend) {
                        val pktFrame = MeshFrame.EncryptedPacket(
                            messageId = msg.packet.messageId,
                            envelope = msg.encryptedEnvelope,
                            ttl = msg.packet.ttl
                        )
                        if (isBle) {
                            bleMesh.sendFrame(fromEndpointId, pktFrame)
                            if (!msg.syncedViaBle) db.markSyncedViaBle(msg.packet.messageId, cfg.groupId)
                        } else {
                            nearbyMesh.sendFrame(fromEndpointId, pktFrame)
                            if (!msg.syncedViaGnc) db.markSyncedViaGnc(msg.packet.messageId, cfg.groupId)
                        }
                    }
                }
                is MeshFrame.EncryptedPacket -> {
                    handleIncomingEncryptedPacket(
                        cfg = cfg,
                        envelope = frame.envelope,
                        fromGncEndpoint = if (!isBle) fromEndpointId else null,
                        fromBlePeer = if (isBle) fromEndpointId else null,
                        remainingTtl = frame.ttl
                    )
                }
                is MeshFrame.EncryptedPtt -> {
                    handleIncomingPtt(cfg, frame.envelope, fromEndpointId, isBle)
                }
            }
        }
    }

    private fun handleIncomingPtt(
        cfg: FamilyConfig,
        envelope: String,
        fromEndpointId: String,
        isBle: Boolean
    ) {
        val ptt = FamilyCrypto.decryptPtt(envelope, cfg.familyKeyBase64) ?: return
        if (ptt.senderId == cfg.deviceId) return
        if (db.isMemberRevoked(cfg.groupId, ptt.senderId)) return

        val chunkKey = "${ptt.sessionId}:${ptt.seq}:${ptt.isEnd}"
        val now = System.currentTimeMillis()
        if (seenPttChunks.putIfAbsent(chunkKey, now) != null) return
        seenPttSessions.putIfAbsent(ptt.sessionId, now)
        if (seenPttChunks.size > 400) {
            seenPttChunks.entries.removeIf { now - it.value > 15_000L }
        }
        if (seenPttSessions.size > 120) {
            seenPttSessions.entries.removeIf { now - it.value > 90_000L }
        }

        bleMesh.boostConnectionPriorityTemporarily()
        db.upsertMember(cfg.groupId, ptt.senderId, ptt.senderName)

        val isForMe = ptt.targetId == null || ptt.targetId == cfg.deviceId
        if (isForMe) {
            walkieTalkie.onIncomingAudioChunk(
                sessionId = ptt.sessionId,
                senderId = ptt.senderId,
                senderName = ptt.senderName,
                isPrivate = ptt.targetId != null,
                adpcmBase64 = ptt.adpcmBase64,
                isEnd = ptt.isEnd
            )
        }

        val relayFrame = MeshFrame.EncryptedPtt(envelope)
        nearbyMesh.broadcastFrame(relayFrame, excludeEndpointId = if (!isBle) fromEndpointId else null)
        bleMesh.broadcastFrame(relayFrame, excludePeerId = if (isBle) fromEndpointId else null)
    }

    private fun handleNostrEnvelope(envelope: String, @Suppress("UNUSED_PARAMETER") eventId: String) {
        val cfg = prefs.currentConfig ?: return
        if (envelope.startsWith("BLP1:")) {
            scope.launch(packetDispatcher) {
                handleIncomingNostrPttBurst(cfg, envelope)
            }
            return
        }
        scope.launch(packetDispatcher) {
            handleIncomingEncryptedPacket(
                cfg = cfg,
                envelope = envelope,
                fromGncEndpoint = null,
                fromBlePeer = null,
                remainingTtl = FamilyPacket.DEFAULT_TTL
            )
        }
    }

    private fun handleIncomingNostrPttBurst(cfg: FamilyConfig, envelope: String) {
        val ptt = FamilyCrypto.decryptPtt(envelope, cfg.familyKeyBase64) ?: return
        if (ptt.senderId == cfg.deviceId) return
        if (db.isMemberRevoked(cfg.groupId, ptt.senderId)) return

        val now = System.currentTimeMillis()
        // Reject stale bursts from relay history (> 45s old) so old voice never blasts unexpectedly
        if (kotlin.math.abs(now - ptt.timestampMs) > INTERNET_PTT_MAX_AGE_MS) return
        // Deduplicate against both duplicate relays and already-heard local BLE/GNC live streams
        if (seenPttSessions.putIfAbsent(ptt.sessionId, now) != null) return
        if (seenPttSessions.size > 120) {
            seenPttSessions.entries.removeIf { now - it.value > 90_000L }
        }

        recordNostrPresence(ptt.senderId, ptt.timestampMs)
        db.upsertMember(cfg.groupId, ptt.senderId, ptt.senderName)

        val isForMe = ptt.targetId == null || ptt.targetId == cfg.deviceId
        if (isForMe && ptt.adpcmBase64.isNotBlank()) {
            walkieTalkie.playIncomingBurst(
                sessionId = ptt.sessionId,
                senderId = ptt.senderId,
                senderName = ptt.senderName,
                isPrivate = ptt.targetId != null,
                adpcmBase64 = ptt.adpcmBase64
            )
        }
    }

    private fun handleIncomingEncryptedPacket(
        cfg: FamilyConfig,
        envelope: String,
        fromGncEndpoint: String?,
        fromBlePeer: String?,
        remainingTtl: Int
    ) {
        val packet = FamilyCrypto.decryptPacket(envelope, cfg.familyKeyBase64) ?: return
        if (packet.groupId != cfg.groupId) return

        // Continuously lock member phones onto the authenticated Host Admin's public secret hash
        // via any signed control or PRESENCE packet from adminDeviceId.
        val incomingAdminHash = packet.adminSecretHash
        if (!incomingAdminHash.isNullOrBlank() &&
            cfg.adminDeviceId.isNotBlank() &&
            packet.senderId == cfg.adminDeviceId
        ) {
            prefs.applyRemoteAdminSecretHash(incomingAdminHash)
        }

        // Hard loop-breaker: any non-presence messageId already processed in this session is dropped immediately
        if (packet.type != PacketType.PRESENCE && !markPacketIdSeen(packet.messageId)) {
            return
        }

        // Handle signed Admin member removal command
        if (packet.type == PacketType.MEMBER_REMOVED) {
            val authorized = cfg.adminDeviceId.isBlank() || packet.senderId == cfg.adminDeviceId
            val removedId = packet.targetId
            if (authorized && !removedId.isNullOrBlank()) {
                val isNewRevoke = db.upsertMessage(
                    packet = packet,
                    encryptedEnvelope = envelope,
                    isMine = packet.senderId == cfg.deviceId,
                    syncedGnc = fromGncEndpoint != null,
                    syncedBle = fromBlePeer != null,
                    syncedNostr = fromGncEndpoint == null && fromBlePeer == null
                )
                if (removedId == cfg.deviceId) {
                    _selfRemovedEvents.tryEmit("เครื่องหลักได้นำเครื่องนี้ออกจากวงครอบครัวแล้ว")
                    return
                }
                db.revokeMember(cfg.groupId, removedId)
                if (!isNewRevoke) return
            } else {
                return
            }
        }

        // Handle signed Admin clear-all-messages command
        if (packet.type == PacketType.CLEAR_CHAT) {
            val authorized = cfg.adminDeviceId.isBlank() || packet.senderId == cfg.adminDeviceId
            if (!authorized) return
            val prevCutoff = db.getClearCutoff(cfg.groupId)
            val isNewClear = db.upsertMessage(
                packet = packet,
                encryptedEnvelope = envelope,
                isMine = packet.senderId == cfg.deviceId,
                syncedGnc = fromGncEndpoint != null,
                syncedBle = fromBlePeer != null,
                syncedNostr = fromGncEndpoint == null && fromBlePeer == null
            )
            if (packet.timestampMs > prevCutoff) {
                db.clearAllMessagesUpTo(
                    groupId = cfg.groupId,
                    cutoffMs = packet.timestampMs,
                    keepControlMessageId = packet.messageId
                )
            }
            // Never re-broadcast already-known or superseded CLEAR_CHAT packets
            if (!isNewClear || packet.timestampMs < prevCutoff) return
        }

        // Handle signed Admin live group rename (zero cold start)
        if (packet.type == PacketType.GROUP_RENAMED) {
            val authorized = cfg.adminDeviceId.isBlank() || packet.senderId == cfg.adminDeviceId
            if (!authorized) return
            val newName = packet.text?.trim().orEmpty()
            if (newName.isNotEmpty()) {
                prefs.applyRemoteGroupRename(newName, packet.timestampMs)
            }
            val isNewRename = db.upsertMessage(
                packet = packet,
                encryptedEnvelope = envelope,
                isMine = packet.senderId == cfg.deviceId,
                syncedGnc = fromGncEndpoint != null,
                syncedBle = fromBlePeer != null,
                syncedNostr = fromGncEndpoint == null && fromBlePeer == null
            )
            if (!isNewRename) return
        }

        // Handle live personal avatar icon, self-rename, Host Admin member rename & adminSecretHash lock
        if (packet.type == PacketType.PROFILE_UPDATE) {
            val targetId = packet.targetId
            val targetName = packet.targetName?.trim()
            if (!targetId.isNullOrBlank() && !targetName.isNullOrBlank()) {
                val authorized = cfg.adminDeviceId.isBlank() || packet.senderId == cfg.adminDeviceId
                if (authorized) {
                    if (targetId == cfg.deviceId) {
                        if (prefs.applyRemoteNicknameRename(targetName, packet.timestampMs)) {
                            val fresh = prefs.currentConfig
                            if (fresh != null) {
                                val hello = MeshFrame.Hello(
                                    deviceId = fresh.deviceId,
                                    nickname = fresh.nickname,
                                    avatarIcon = fresh.avatarIcon,
                                    adminSecretHash = if (fresh.isAdmin) fresh.adminSecretHash else ""
                                )
                                nearbyMesh.broadcastFrame(hello)
                                bleMesh.broadcastFrame(hello)
                            }
                        }
                    } else if (!db.isMemberRevoked(cfg.groupId, targetId)) {
                        db.upsertMember(
                            groupId = cfg.groupId,
                            deviceId = targetId,
                            nickname = targetName,
                            avatarIcon = null
                        )
                    }
                }
            } else if (packet.senderId != cfg.deviceId && !db.isMemberRevoked(cfg.groupId, packet.senderId)) {
                db.upsertMember(
                    groupId = cfg.groupId,
                    deviceId = packet.senderId,
                    nickname = packet.senderName,
                    avatarIcon = packet.senderIcon ?: ""
                )
            }
            val remoteAdminHash = packet.adminSecretHash
            if (!remoteAdminHash.isNullOrBlank() &&
                cfg.adminDeviceId.isNotBlank() &&
                packet.senderId == cfg.adminDeviceId
            ) {
                prefs.applyRemoteAdminSecretHash(remoteAdminHash)
            }
            val isNewProfile = db.upsertMessage(
                packet = packet,
                encryptedEnvelope = envelope,
                isMine = packet.senderId == cfg.deviceId,
                syncedGnc = fromGncEndpoint != null,
                syncedBle = fromBlePeer != null,
                syncedNostr = fromGncEndpoint == null && fromBlePeer == null
            )
            if (!isNewProfile) return
        }

        if (packet.senderId != cfg.deviceId && db.isMemberRevoked(cfg.groupId, packet.senderId)) {
            return
        }

        val fromGnc = fromGncEndpoint != null
        val fromBle = fromBlePeer != null
        val fromNostr = !fromGnc && !fromBle
        val isMine = packet.senderId == cfg.deviceId

        if (fromNostr && !isMine && packet.senderId.isNotBlank()) {
            recordNostrPresence(packet.senderId, packet.timestampMs)
        }

        val isNew = if (
            packet.type == PacketType.MEMBER_REMOVED ||
            packet.type == PacketType.CLEAR_CHAT ||
            packet.type == PacketType.GROUP_RENAMED ||
            packet.type == PacketType.PROFILE_UPDATE
        ) {
            true
        } else {
            db.upsertMessage(
                packet = packet,
                encryptedEnvelope = envelope,
                isMine = isMine,
                syncedGnc = fromGnc,
                syncedBle = fromBle,
                syncedNostr = fromNostr
            )
        }

        if (!isNew) return

        val isForMe = packet.targetId == null || packet.targetId == cfg.deviceId
        if (packet.type == PacketType.SOS && !isMine && isForMe) {
            _incomingSosAlerts.tryEmit(packet)
        }

        val allowHeavyRelay = _isAppInForeground.value || !packet.type.isHeavyMedia
        if (!allowHeavyRelay) return

        val nextTtl = if (fromGnc || fromBle) remainingTtl - 1 else packet.ttl
        if (nextTtl > 0) {
            val frame = MeshFrame.EncryptedPacket(packet.messageId, envelope, nextTtl)
            val fwdGnc = nearbyMesh.broadcastFrame(frame, excludeEndpointId = fromGncEndpoint)
            val fwdBle = bleMesh.broadcastFrame(frame, excludePeerId = fromBlePeer)
            if (fwdGnc > 0 && !fromGnc) db.markSyncedViaGnc(packet.messageId, cfg.groupId)
            if (fwdBle > 0 && !fromBle) db.markSyncedViaBle(packet.messageId, cfg.groupId)
        }

        if ((fromGnc || fromBle) && nostrClient.hasConnectedRelay) {
            nostrClient.publishEncryptedEnvelope(packet.messageId, envelope)
        }
    }

    private fun handleNostrPublishedAck(messageId: String) {
        val cfg = prefs.currentConfig ?: return
        scope.launch {
            db.markSyncedViaNostr(messageId, cfg.groupId)
        }
    }

    private fun onNostrConnected() {
        val cfg = prefs.currentConfig ?: return
        val now = System.currentTimeMillis()
        // Coalesce simultaneous opens across up to 3 relays into a single sync pass
        if (nostrConnectSyncJob?.isActive == true || (now - lastNostrConnectSyncMs) < NOSTR_CONNECT_SYNC_DEBOUNCE_MS) {
            return
        }
        lastNostrConnectSyncMs = now
        nostrConnectSyncJob = scope.launch(packetDispatcher) {
            delay(800L)
            if (!nostrClient.hasConnectedRelay) return@launch
            publishNostrPresenceNow(cfg)

            val pending = db.getPendingNostrMessages(
                groupId = cfg.groupId,
                includeHeavyMedia = _isAppInForeground.value,
                limit = 25
            )
            for (msg in pending) {
                if (!nostrClient.hasConnectedRelay) break
                nostrClient.publishEncryptedEnvelope(msg.packet.messageId, msg.encryptedEnvelope)
            }
        }
    }

    private fun recordNostrPresence(deviceId: String, packetTimestampMs: Long) {
        val now = System.currentTimeMillis()
        val effectiveTs = minOf(packetTimestampMs, now)
        if (now - effectiveTs > NOSTR_ONLINE_WINDOW_MS) return
        val current = _nostrLastSeenByDevice.value
        val prev = current[deviceId] ?: 0L
        if (effectiveTs > prev) {
            _nostrLastSeenByDevice.value = current + (deviceId to effectiveTs)
            _presenceTick.value = now
        }
    }

    private fun publishNostrPresenceNow(cfg: FamilyConfig, force: Boolean = false) {
        if (!nostrClient.hasConnectedRelay) return
        val now = System.currentTimeMillis()
        if (!force && (now - lastPresencePublishMs) < PRESENCE_PUBLISH_MIN_INTERVAL_MS) return
        lastPresencePublishMs = now
        // NIP-78 replaceable event keyed by stable deviceId so relays keep only 1 latest heartbeat per device
        val presencePacket = FamilyPacket(
            messageId = "presence_${cfg.deviceId}",
            groupId = cfg.groupId,
            senderId = cfg.deviceId,
            senderName = cfg.nickname,
            senderIcon = cfg.avatarIcon,
            adminSecretHash = cfg.adminSecretHash.takeIf { cfg.isAdmin && it.isNotBlank() },
            type = PacketType.PRESENCE,
            timestampMs = now
        )
        val presenceEnv = FamilyCrypto.encryptPacket(presencePacket, cfg.familyKeyBase64)
        nostrClient.publishEncryptedEnvelope(presencePacket.messageId, presenceEnv)
    }

    private fun startNostrPresenceLoop() {
        presenceLoopJob?.cancel()
        presenceLoopJob = scope.launch {
            var fgTicks = 0
            while (isActive && startedGroupId != null) {
                val inFg = _isAppInForeground.value
                // In Background, sleep the full 5-minute interval directly instead of waking every 1 minute
                delay(if (inFg) FOREGROUND_PRESENCE_TICK_MS else BACKGROUND_PRESENCE_INTERVAL_MS)
                if (startedGroupId == null) break

                val cfg = prefs.currentConfig ?: continue
                if (_isAppInForeground.value) {
                    _presenceTick.value = System.currentTimeMillis()
                    fgTicks++
                    if (fgTicks % 2 == 0) {
                        if (nostrClient.hasConnectedRelay) {
                            publishNostrPresenceNow(cfg)
                        } else {
                            nostrClient.ensureConnected()
                        }
                    }
                } else {
                    fgTicks = 0
                    if (nostrClient.hasConnectedRelay) {
                        publishNostrPresenceNow(cfg)
                    } else {
                        nostrClient.ensureConnected()
                    }
                }
            }
        }
    }

    private fun buildRadioHealth(
        gncSt: String,
        bleSt: String,
        bgMode: Boolean,
        alwaysActive: Boolean,
        wasKilled: Boolean
    ): RadioHealth {
        val btOn = try {
            (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.isEnabled == true
        } catch (_: Exception) {
            false
        }
        val wifiOn = try {
            (context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)?.isWifiEnabled == true
        } catch (_: Exception) {
            false
        }
        val locOn = try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            lm?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true ||
                lm?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true
        } catch (_: Exception) {
            false
        }
        val batteryUnrestricted = try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isIgnoringBatteryOptimizations(context.packageName) == true
        } catch (_: Exception) {
            false
        }
        return RadioHealth(
            bluetoothOn = btOn,
            wifiOn = wifiOn,
            locationOn = locOn,
            batteryUnrestricted = batteryUnrestricted,
            isBackgroundPowerMode = bgMode,
            gncStatus = gncSt,
            bleStatus = bleSt,
            alwaysActiveStandby = alwaysActive,
            wasUnexpectedlyKilled = wasKilled,
            oemBrandName = oemProfile.brandDisplayName,
            needsOemBackgroundSetup = oemProfile.needsExtraOemStep
        )
    }

    companion object {
        private const val NOSTR_ONLINE_WINDOW_MS = 8 * 60_000L
        private const val FOREGROUND_PRESENCE_TICK_MS = 60_000L
        private const val BACKGROUND_PRESENCE_INTERVAL_MS = 5 * 60_000L
        private const val INTERNET_PTT_MAX_AGE_MS = 45_000L
        private const val NOSTR_CONNECT_SYNC_DEBOUNCE_MS = 15_000L
        private const val PRESENCE_PUBLISH_MIN_INTERVAL_MS = 30_000L
        private const val MAX_SEEN_PACKET_IDS = 4096
    }
}
