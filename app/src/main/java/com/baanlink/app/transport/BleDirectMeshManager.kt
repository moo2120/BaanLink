package com.baanlink.app.transport

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import com.baanlink.app.model.FamilyConfig
import com.baanlink.app.model.MeshFrame
import com.baanlink.app.model.PeerInfo
import com.baanlink.app.service.BleWakeReceiver
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.charset.StandardCharsets
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/**
 * Universal Android 8-16 Native BLE Full-Duplex Mesh Transport (v1.3):
 * Built for Airplane Mode (Bluetooth + GPS only) across 15 years of International, Chinese,
 * and Local/Budget Android devices (Qualcomm, Exynos, MediaTek, Unisoc, Kirin).
 *
 * Key Reliability Guarantees:
 * 1. Awaits GATT Server onServiceAdded() before starting BLE advertising (no empty-service race).
 * 2. Packs 128-bit Family UUID + 4-byte Group/Device tag into a single 29-byte Legacy BLE 4.0
 *    advertisement packet (zero Scan Response dependency; auto-falls back to 21B UUID-only if needed).
 * 3. Deadlock-proof GATT handshake: 300ms post-connect settle + requestMtu(517) with 1.2s fallback
 *    timeout (eliminates Android 14/15 Samsung/HONOR onMtuChanged deadlock), GATT cache refresh on
 *    stale service discovery, and 10s half-open link eviction.
 * 4. Adaptive Dual-Mode Scanner: starts with Hardware UUID ScanFilter, auto-switches in Foreground
 *    to Software-Filtered scan after 8s if 0 hits (bypasses buggy MediaTek/Unisoc/HONOR/Exynos
 *    128-bit hardware filters), and always uses Hardware-Filtered LOW_POWER in Background.
 * 5. Strictly separates Live Callback Scan (Foreground) from PendingIntent Hardware Wake Scan
 *    (Background/standby) so hardware filter slots never collide.
 */
@SuppressLint("MissingPermission")
class BleDirectMeshManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onPeerConnected: (blePeerId: String) -> Unit,
    private val onFrameReceived: (fromBlePeerId: String, frame: MeshFrame) -> Unit
) {
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    private val reassembler = BleChunker.Reassembler()

    private val clientLinks = ConcurrentHashMap<String, ClientLink>()
    private val serverLinks = ConcurrentHashMap<String, ServerLink>()
    private val negotiatedMtuByAddr = ConcurrentHashMap<String, Int>()
    private val connectingAddresses = ConcurrentHashMap<String, Long>()
    private val peerMap = ConcurrentHashMap<String, PeerInfo>()

    // Track recent startScan timestamps so we NEVER trigger Android's 5-scans-in-30s silent ban
    private val scanStartHistory = ArrayDeque<Long>()

    private val stackMutex = Mutex()
    private val gattServerLock = Any()

    @Volatile
    private var gattServer: BluetoothGattServer? = null
    @Volatile
    private var txCharacteristic: BluetoothGattCharacteristic? = null
    @Volatile
    private var gattServerServiceUuid: UUID? = null

    @Volatile
    private var serviceAddedDeferred: CompletableDeferred<Boolean>? = null

    @Volatile
    private var isAdvertising = false

    @Volatile
    private var advErrorCode: Int? = null

    @Volatile
    private var advCompactFallback = false

    @Volatile
    private var isScanning = false

    @Volatile
    private var usingSoftwareScanFallback = false

    @Volatile
    private var batchingUnsupportedFallback = false

    @Volatile
    private var usingBatchScan = false

    @Volatile
    private var isBackgroundMode = true

    @Volatile
    private var isBtAudioCoexMode = false

    @Volatile
    private var activeConfig: FamilyConfig? = null

    @Volatile
    private var running = false

    private var receiverRegistered = false
    private var stackStartJob: Job? = null
    private var watchdogJob: Job? = null
    private var fallbackScanTimerJob: Job? = null
    private var priorityResetJob: Job? = null
    private val scanHitsCount = AtomicInteger(0)

    @Volatile
    private var lastScanTelemetryMs: Long = 0L

    private val _peers = MutableStateFlow<List<PeerInfo>>(emptyList())
    val peers: StateFlow<List<PeerInfo>> = _peers.asStateFlow()

    private val _status = MutableStateFlow("รอเริ่มระบบ BLE")
    val status: StateFlow<String> = _status.asStateFlow()

    private data class QueuedPttPayload(
        val payload: ByteArray,
        val createdAtMs: Long = System.currentTimeMillis(),
        val preserveEnd: Boolean = payload.size < 320
    )

    private class ClientLink(
        val address: String,
        val gatt: BluetoothGatt,
        val createdAtMs: Long = System.currentTimeMillis(),
        var rxChar: BluetoothGattCharacteristic? = null,
        @Volatile var mtu: Int = 23,
        @Volatile var ready: Boolean = false,
        @Volatile var lastActivityMs: Long = System.currentTimeMillis(),
        @Volatile var serviceRetryCount: Int = 0,
        val discoveryStarted: AtomicBoolean = AtomicBoolean(false),
        var mtuTimeoutJob: Job? = null,
        var cccdTimeoutJob: Job? = null,
        val pttQueue: Channel<QueuedPttPayload> = Channel(capacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST),
        val writeQueue: Channel<ByteArray> = Channel(Channel.UNLIMITED),
        @Volatile var writeAck: CompletableDeferred<Boolean>? = null,
        var writerJob: Job? = null
    )

    private class ServerLink(
        val address: String,
        val device: BluetoothDevice,
        @Volatile var mtu: Int = 23,
        @Volatile var subscribed: Boolean = false,
        @Volatile var lastActivityMs: Long = System.currentTimeMillis(),
        val pttQueue: Channel<QueuedPttPayload> = Channel(capacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST),
        val notifyQueue: Channel<ByteArray> = Channel(Channel.UNLIMITED),
        @Volatile var notifyAck: CompletableDeferred<Boolean>? = null,
        var notifierJob: Job? = null
    )

    val connectedPeerIds: List<String>
        get() = peerMap.values.filter { it.connected }.map { it.endpointId }

    fun start(config: FamilyConfig, startInBackground: Boolean = isBackgroundMode) {
        stop()
        activeConfig = config
        running = true
        isBackgroundMode = startInBackground
        advErrorCode = null
        advCompactFallback = false
        usingSoftwareScanFallback = false
        batchingUnsupportedFallback = false
        usingBatchScan = false
        scanHitsCount.set(0)
        registerBluetoothReceiver()
        stackStartJob?.cancel()
        stackStartJob = scope.launch(Dispatchers.IO) {
            startBleStack(config)
        }
        startWatchdog(config)
    }

    fun stop() {
        running = false
        stackStartJob?.cancel()
        stackStartJob = null
        watchdogJob?.cancel()
        watchdogJob = null
        fallbackScanTimerJob?.cancel()
        fallbackScanTimerJob = null
        priorityResetJob?.cancel()
        priorityResetJob = null
        unregisterBluetoothReceiver()
        stopBleStack()
        peerMap.clear()
        emitPeers()
        _status.value = "หยุดทำงาน"
    }

    /**
     * Registers an OS-managed PendingIntent BLE scan filtered strictly to this family's Service UUID.
     * Used ONLY in Background / Service-death standby so it never collides with the Foreground live scan!
     */
    fun armHardwareWakeScan(config: FamilyConfig) {
        val bt = adapter ?: return
        if (!bt.isEnabled) return
        val scanner = bt.bluetoothLeScanner ?: return
        try {
            val filter = ScanFilter.Builder()
                .setServiceUuid(ParcelUuid(config.bleServiceUuid))
                .build()
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_POWER)
                .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
                .setMatchMode(ScanSettings.MATCH_MODE_STICKY)
                .build()
            scanner.startScan(listOf(filter), settings, buildHardwareWakePendingIntent())
        } catch (e: Exception) {
            Log.d(TAG, "Hardware BLE wake scan skipped: ${e.message}")
        }
    }

    fun disarmHardwareWakeScan() {
        val bt = adapter ?: return
        val scanner = bt.bluetoothLeScanner ?: return
        try {
            scanner.stopScan(buildHardwareWakePendingIntent())
        } catch (_: Exception) {
        }
    }

    private fun buildHardwareWakePendingIntent(): PendingIntent {
        val intent = Intent(context, BleWakeReceiver::class.java)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getBroadcast(context, 4102, intent, flags)
    }

    /**
     * Switches BLE into ultra-gentle Headset-Safe Coexistence Mode whenever Bluetooth headphones,
     * earbuds, or car audio are connected:
     * - Hardware UUID ScanFilter ONLY (never unfiltered software scan)
     * - SCAN_MODE_LOW_POWER + MATCH_MODE_STICKY
     * - ADVERTISE_MODE_LOW_POWER + ADVERTISE_TX_POWER_MEDIUM
     * - CONNECTION_PRIORITY_LOW_POWER when idle
     * Keeps nearby family discovery alive with zero A2DP/HFP audio stuttering or disconnects!
     */
    fun setBluetoothAudioCoexMode(btAudioConnected: Boolean) {
        if (isBtAudioCoexMode == btAudioConnected) return
        isBtAudioCoexMode = btAudioConnected
        val cfg = activeConfig ?: return
        val bt = adapter ?: return
        if (!running || !bt.isEnabled) return

        scope.launch(Dispatchers.IO) {
            stackMutex.withLock {
                if (!running || !bt.isEnabled) return@withLock
                if (btAudioConnected) {
                    fallbackScanTimerJob?.cancel()
                    usingSoftwareScanFallback = false
                    setAllClientPriorities(BluetoothGatt.CONNECTION_PRIORITY_LOW_POWER)
                    try {
                        startAdvertising(cfg, bt)
                    } catch (_: Exception) {
                    }
                    restartScanSafely(cfg, bt, useSoftwareFallback = false)
                } else if (!isBackgroundMode) {
                    setAllClientPriorities(BluetoothGatt.CONNECTION_PRIORITY_BALANCED)
                    try {
                        startAdvertising(cfg, bt)
                    } catch (_: Exception) {
                    }
                    restartScanSafely(cfg, bt, useSoftwareFallback = false)
                    scheduleForegroundFallbackCheck(cfg)
                }
                updateStatusTelemetry()
            }
        }
    }

    /**
     * Switches between fast foreground discovery (BALANCED + auto software fallback)
     * and ultra-low-power background standby (Hardware-Filtered LOW_POWER scan + LOW_POWER advertise + LOW_POWER conn).
     */
    fun setBackgroundMode(inBackground: Boolean) {
        if (isBackgroundMode == inBackground) return
        isBackgroundMode = inBackground
        val cfg = activeConfig ?: return
        val bt = adapter ?: return
        if (!running || !bt.isEnabled) return

        scope.launch(Dispatchers.IO) {
            stackMutex.withLock {
                if (!running || !bt.isEnabled) return@withLock
                if (inBackground) {
                    fallbackScanTimerJob?.cancel()
                    usingSoftwareScanFallback = false
                    setAllClientPriorities(BluetoothGatt.CONNECTION_PRIORITY_LOW_POWER)
                    // Restart advertiser too so it genuinely drops from BALANCED+HIGH to LOW_POWER+MEDIUM!
                    try {
                        startAdvertising(cfg, bt)
                    } catch (_: Exception) {
                    }
                    // Always use hardware filter in background (Android 8.1+ suppresses unfiltered scan when screen off)
                    restartScanSafely(cfg, bt, useSoftwareFallback = false)
                } else {
                    // Disarm PendingIntent scan first so it NEVER steals HAL filter slots from Foreground scan!
                    disarmHardwareWakeScan()
                    val targetPrio = if (isBtAudioCoexMode) {
                        BluetoothGatt.CONNECTION_PRIORITY_LOW_POWER
                    } else {
                        BluetoothGatt.CONNECTION_PRIORITY_BALANCED
                    }
                    setAllClientPriorities(targetPrio)
                    try {
                        startAdvertising(cfg, bt)
                    } catch (_: Exception) {
                    }
                    restartScanSafely(cfg, bt, useSoftwareFallback = false)
                    if (!isBtAudioCoexMode) {
                        scheduleForegroundFallbackCheck(cfg)
                    }
                }
                updateStatusTelemetry()
            }
        }
    }

    /**
     * Called on Activity resume or permission grant to heal any silently killed scanner/advertiser.
     */
    fun ensureHealthy() {
        val cfg = activeConfig ?: return
        val bt = adapter ?: return
        if (!running || !bt.isEnabled) return
        scope.launch(Dispatchers.IO) {
            stackMutex.withLock {
                if (!running || !bt.isEnabled) return@withLock
                if (!isBackgroundMode) {
                    disarmHardwareWakeScan()
                }
                if (gattServer == null || gattServerServiceUuid != cfg.bleServiceUuid) {
                    try {
                        setupGattServerAndWaitLocked(cfg)
                    } catch (_: Exception) {
                    }
                }
                if (!isAdvertising) {
                    try {
                        startAdvertising(cfg, bt)
                    } catch (_: Exception) {
                    }
                }
                if (!isScanning) {
                    restartScanSafely(
                        cfg,
                        bt,
                        useSoftwareFallback = usingSoftwareScanFallback && !isBackgroundMode && !isBtAudioCoexMode
                    )
                    if (!isBackgroundMode && !isBtAudioCoexMode && connectedPeerIds.isEmpty()) {
                        scheduleForegroundFallbackCheck(cfg)
                    }
                }
                updateStatusTelemetry()
            }
        }
    }

    /**
     * Temporarily boosts connected BLE links to HIGH speed during Walkie-Talkie or media transfer,
     * then automatically returns to LOW_POWER (background) or BALANCED (foreground) 3.5s after traffic stops.
     */
    fun boostConnectionPriorityTemporarily() {
        if (clientLinks.isEmpty()) return
        setAllClientPriorities(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
        priorityResetJob?.cancel()
        priorityResetJob = scope.launch(Dispatchers.IO) {
            delay(3_500L)
            val restPriority = if (isBackgroundMode || isBtAudioCoexMode) {
                BluetoothGatt.CONNECTION_PRIORITY_LOW_POWER
            } else {
                BluetoothGatt.CONNECTION_PRIORITY_BALANCED
            }
            setAllClientPriorities(restPriority)
        }
    }

    private fun setAllClientPriorities(priority: Int) {
        for (link in clientLinks.values) {
            if (link.ready) {
                try {
                    link.gatt.requestConnectionPriority(priority)
                } catch (_: Exception) {
                }
            }
        }
    }

    fun sendFrame(blePeerId: String, frame: MeshFrame) {
        val address = blePeerId.removePrefix(PEER_PREFIX)
        val payload = frame.toJson().toByteArray(StandardCharsets.UTF_8)
        val isPtt = frame is MeshFrame.EncryptedPtt

        if (isPtt || payload.size > 1500) {
            boostConnectionPriorityTemporarily()
        }

        val cLink = clientLinks[address]
        if (cLink != null && cLink.ready) {
            if (isPtt) {
                cLink.pttQueue.trySend(QueuedPttPayload(payload))
            } else {
                val chunkPayloadSize = (cLink.mtu - 3).coerceIn(20, 509)
                val chunks = BleChunker.split(payload, chunkPayloadSize)
                for (chunk in chunks) cLink.writeQueue.trySend(chunk)
            }
            return
        }

        val sLink = serverLinks[address]
        if (sLink != null && sLink.subscribed) {
            if (isPtt) {
                sLink.pttQueue.trySend(QueuedPttPayload(payload))
            } else {
                val chunkPayloadSize = (sLink.mtu - 3).coerceIn(20, 509)
                val chunks = BleChunker.split(payload, chunkPayloadSize)
                for (chunk in chunks) sLink.notifyQueue.trySend(chunk)
            }
        }
    }

    fun broadcastFrame(frame: MeshFrame, excludePeerId: String? = null): Int {
        val targets = connectedPeerIds.filter { it != excludePeerId }
        for (target in targets) {
            sendFrame(target, frame)
        }
        return targets.size
    }

    /**
     * Associates a BLE peer with its stable deviceId and deduplicates dual links cleanly:
     * - Android uses separate rotating RPAs for BLE Advertising vs outgoing GATT Client links.
     * - When both a ClientLink and ServerLink exist for the same deviceId simultaneously,
     *   we use the deterministic tie-breaker (myDevTag > remoteDevTag keeps ClientLink;
     *   myDevTag < remoteDevTag keeps ServerLink) instead of blindly evicting the healthy link,
     *   eliminating the 12-second dual-link disconnect/reconnect churn!
     */
    fun updatePeerIdentity(blePeerId: String, deviceId: String, nickname: String) {
        val cfg = activeConfig
        val incomingAddr = blePeerId.removePrefix(PEER_PREFIX)
        val incomingIsClient = clientLinks[incomingAddr]?.ready == true
        val incomingIsServer = serverLinks[incomingAddr]?.subscribed == true
        val now = System.currentTimeMillis()

        val staleEntries = peerMap.entries.filter { (id, info) ->
            id != blePeerId && info.deviceId == deviceId
        }
        var keepExistingInsteadOfIncoming = false

        for ((oldPeerId, _) in staleEntries) {
            val oldAddr = oldPeerId.removePrefix(PEER_PREFIX)
            val oldClient = clientLinks[oldAddr]
            val oldServer = serverLinks[oldAddr]
            val oldHealthyClient = oldClient != null && oldClient.ready && (now - oldClient.lastActivityMs) < ACTIVE_LINK_FRESH_MS
            val oldHealthyServer = oldServer != null && oldServer.subscribed && (now - oldServer.lastActivityMs) < ACTIVE_LINK_FRESH_MS

            if (cfg != null && (oldHealthyClient || oldHealthyServer)) {
                val myTag = computeDeviceTag(cfg.deviceId)
                val remoteTag = computeDeviceTag(deviceId)
                val preferClient = myTag > remoteTag
                // If an already-healthy preferred role exists while the non-preferred duplicate arrived,
                // drop the non-preferred duplicate instead of killing the healthy preferred link!
                if (preferClient && oldHealthyClient && !incomingIsClient && incomingIsServer) {
                    keepExistingInsteadOfIncoming = true
                    Log.d(TAG, "Keeping preferred healthy ClientLink $oldAddr; closing duplicate ServerLink $incomingAddr")
                    closeServerLinkOnly(incomingAddr)
                    continue
                }
                if (!preferClient && oldHealthyServer && incomingIsClient && !incomingIsServer) {
                    keepExistingInsteadOfIncoming = true
                    Log.d(TAG, "Keeping preferred healthy ServerLink $oldAddr; closing duplicate ClientLink $incomingAddr")
                    clientLinks[incomingAddr]?.let { cleanupClientLink(incomingAddr, it.gatt) }
                    continue
                }
            }

            clientLinks[oldAddr]?.let { cleanupClientLink(oldAddr, it.gatt) }
            closeServerLinkOnly(oldAddr)
            peerMap.remove(oldPeerId)
            reassembler.clearPeer(oldPeerId)
        }

        if (keepExistingInsteadOfIncoming) {
            emitPeers()
            updateStatusTelemetry()
            return
        }

        val existing = peerMap[blePeerId]
        if (existing != null) {
            peerMap[blePeerId] = existing.copy(
                displayName = nickname,
                deviceId = deviceId,
                lastSeenMs = now
            )
            emitPeers()
        }
    }

    private fun closeServerLinkOnly(addr: String) {
        serverLinks.remove(addr)?.let { s ->
            s.subscribed = false
            s.notifierJob?.cancel()
            s.pttQueue.close()
            s.notifyQueue.close()
            try {
                gattServer?.cancelConnection(s.device)
            } catch (_: Exception) {
            }
        }
        negotiatedMtuByAddr.remove(addr)
        val peerId = PEER_PREFIX + addr
        if (!clientLinks.containsKey(addr)) {
            peerMap.remove(peerId)
            reassembler.clearPeer(peerId)
        }
    }

    private fun isDeviceTagActivelyConnected(remoteDevTag: Int, nowMs: Long): Boolean {
        if (remoteDevTag < 0) return false
        for ((peerId, info) in peerMap) {
            if (!info.connected) continue
            val did = info.deviceId ?: continue
            if (computeDeviceTag(did) != remoteDevTag) continue
            val addr = peerId.removePrefix(PEER_PREFIX)
            val c = clientLinks[addr]
            if (c != null && c.ready && (nowMs - c.lastActivityMs) < ACTIVE_LINK_FRESH_MS) return true
            val s = serverLinks[addr]
            if (s != null && s.subscribed && (nowMs - s.lastActivityMs) < ACTIVE_LINK_FRESH_MS) return true
        }
        return false
    }

    private suspend fun startBleStack(config: FamilyConfig) {
        stackMutex.withLock {
            if (!running || activeConfig?.groupId != config.groupId) return@withLock
            val bt = adapter
            if (bt == null || !bt.isEnabled) {
                _status.value = "Bluetooth ปิดอยู่"
                return@withLock
            }
            try {
                if (!isBackgroundMode) {
                    disarmHardwareWakeScan()
                }
                // Wait for GATT Server service registration before advertising so peers never read an empty table!
                setupGattServerAndWaitLocked(config, forceReopen = true)
                if (!running) return@withLock
                startAdvertising(config, bt)
                restartScanSafely(config, bt, useSoftwareFallback = false)
                if (!isBackgroundMode && !isBtAudioCoexMode) {
                    scheduleForegroundFallbackCheck(config)
                }
                updateStatusTelemetry()
            } catch (se: SecurityException) {
                _status.value = "ยังไม่ได้รับสิทธิ์ Bluetooth"
                Log.w(TAG, "Missing BLE permission", se)
            } catch (e: Exception) {
                _status.value = "BLE ผิดพลาด: ${e.message?.take(30)}"
                Log.w(TAG, "startBleStack error", e)
            }
        }
    }

    private fun stopBleStack() {
        val bt = adapter
        fallbackScanTimerJob?.cancel()
        fallbackScanTimerJob = null
        try {
            if (isAdvertising) bt?.bluetoothLeAdvertiser?.stopAdvertising(advertiseCallback)
        } catch (_: Exception) {
        }
        isAdvertising = false

        try {
            if (isScanning) bt?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }
        isScanning = false

        clientLinks.values.forEach { link ->
            link.mtuTimeoutJob?.cancel()
            link.cccdTimeoutJob?.cancel()
            link.writerJob?.cancel()
            link.pttQueue.close()
            link.writeQueue.close()
            try {
                link.gatt.disconnect()
                link.gatt.close()
            } catch (_: Exception) {
            }
        }
        clientLinks.clear()

        serverLinks.values.forEach { link ->
            link.notifierJob?.cancel()
            link.pttQueue.close()
            link.notifyQueue.close()
        }
        serverLinks.clear()
        negotiatedMtuByAddr.clear()
        connectingAddresses.clear()

        closeGattServerLocked()
    }

    private fun closeGattServerLocked() {
        synchronized(gattServerLock) {
            val existing = gattServer
            gattServer = null
            txCharacteristic = null
            gattServerServiceUuid = null
            serviceAddedDeferred?.cancel()
            serviceAddedDeferred = null
            if (existing != null) {
                try {
                    existing.clearServices()
                } catch (_: Exception) {
                }
                try {
                    existing.close()
                } catch (_: Exception) {
                }
            }
        }
    }

    /**
     * If hardware 128-bit UUID filtering yields 0 hits after 8s in Foreground (common on some
     * HONOR, MediaTek, Unisoc, and older Samsung Bluetooth HALs after Airplane Mode toggle),
     * automatically switches to Software-Filtered scan so nearby family phones are always found!
     */
    private fun scheduleForegroundFallbackCheck(config: FamilyConfig) {
        fallbackScanTimerJob?.cancel()
        if (isBtAudioCoexMode) return
        fallbackScanTimerJob = scope.launch(Dispatchers.IO) {
            delay(8_000L)
            if (!running || isBackgroundMode || isBtAudioCoexMode) return@launch
            if (connectedPeerIds.isNotEmpty() || scanHitsCount.get() > 0) return@launch
            val bt = adapter ?: return@launch
            if (!bt.isEnabled) return@launch
            Log.i(TAG, "0 BLE hits after 8s with HW filter — enabling Compatibility Software Filter scan")
            usingSoftwareScanFallback = true
            restartScanSafely(config, bt, useSoftwareFallback = true)
            updateStatusTelemetry()
        }
    }

    private fun startWatchdog(config: FamilyConfig) {
        watchdogJob?.cancel()
        watchdogJob = scope.launch(Dispatchers.IO) {
            var lastPingMs = System.currentTimeMillis()
            var lastHealMs = System.currentTimeMillis()
            while (isActive && running) {
                val hasHalfOpen = clientLinks.values.any { !it.ready }
                val sleepMs = if (isBackgroundMode && !hasHalfOpen) 60_000L else 10_000L
                delay(sleepMs)
                if (!running) break

                val now = System.currentTimeMillis()
                connectingAddresses.entries.removeIf { now - it.value > 10_000L }

                // Evict stuck half-open ClientLinks (ready == false for > 10s) so they NEVER block retries!
                for ((addr, cLink) in clientLinks.entries.toList()) {
                    if (!cLink.ready && (now - cLink.createdAtMs > HANDSHAKE_TIMEOUT_MS)) {
                        Log.w(TAG, "Evicting stuck half-open BLE ClientLink: $addr")
                        cleanupClientLink(addr, cLink.gatt)
                    }
                }

                // Keep-alive PING: 40s in foreground, 90s in background; evict zombie links silent > 210s
                val pingIntervalMs = if (isBackgroundMode) 90_000L else 40_000L
                if (now - lastPingMs >= pingIntervalMs) {
                    lastPingMs = now
                    val pingFrame = MeshFrame.Ping(now)
                    for ((addr, cLink) in clientLinks.entries.toList()) {
                        if (cLink.ready) {
                            if (now - cLink.lastActivityMs > ZOMBIE_TIMEOUT_MS) {
                                cleanupClientLink(addr, cLink.gatt)
                            } else {
                                sendFrame(PEER_PREFIX + addr, pingFrame)
                            }
                        }
                    }
                    for ((addr, sLink) in serverLinks.entries.toList()) {
                        if (sLink.subscribed) {
                            if (now - sLink.lastActivityMs > ZOMBIE_TIMEOUT_MS) {
                                sLink.subscribed = false
                                sLink.notifierJob?.cancel()
                                sLink.pttQueue.close()
                                sLink.notifyQueue.close()
                                serverLinks.remove(addr)
                                negotiatedMtuByAddr.remove(addr)
                                if (!clientLinks.containsKey(addr)) {
                                    peerMap.remove(PEER_PREFIX + addr)
                                    emitPeers()
                                }
                            } else {
                                sendFrame(PEER_PREFIX + addr, pingFrame)
                            }
                        }
                    }
                }

                // Self-heal advertiser & scanner: 20s foreground, 60s background
                val healIntervalMs = if (isBackgroundMode) 60_000L else 20_000L
                if (now - lastHealMs >= healIntervalMs) {
                    lastHealMs = now
                    val bt = adapter
                    if (bt != null && bt.isEnabled) {
                        stackMutex.withLock {
                            if (!running) return@withLock
                            if (gattServer == null || gattServerServiceUuid != config.bleServiceUuid) {
                                try {
                                    setupGattServerAndWaitLocked(config)
                                } catch (_: Exception) {
                                }
                            }
                            if (!isAdvertising) {
                                try {
                                    startAdvertising(config, bt)
                                } catch (_: Exception) {
                                }
                            }
                            if (!isScanning && connectedPeerIds.size < MAX_BLE_PEERS) {
                                restartScanSafely(
                                    config,
                                    bt,
                                    useSoftwareFallback = usingSoftwareScanFallback && !isBackgroundMode && !isBtAudioCoexMode
                                )
                            }
                            updateStatusTelemetry()
                        }
                    }
                }
            }
        }
    }

    /**
     * Opens a single authoritative BluetoothGattServer under [stackMutex] + [gattServerLock].
     * Guarantees we NEVER leak duplicate BluetoothGattServer instances (which previously caused
     * peers to write CCCD to an orphaned server whose sendResponse targeted the wrong serverIf!).
     */
    private suspend fun setupGattServerAndWaitLocked(config: FamilyConfig, forceReopen: Boolean = false) {
        var deferred: CompletableDeferred<Boolean>? = null
        var added = false
        synchronized(gattServerLock) {
            if (!running) return
            if (!forceReopen && gattServer != null && gattServerServiceUuid == config.bleServiceUuid) {
                return
            }
            closeGattServerLocked()

            val newDeferred = CompletableDeferred<Boolean>()
            var ownerServer: BluetoothGattServer? = null
            val callback = createGattServerCallback(
                ownerProvider = { ownerServer },
                addedDeferred = newDeferred
            )
            val server = bluetoothManager?.openGattServer(context, callback) ?: return
            ownerServer = server

            val service = BluetoothGattService(config.bleServiceUuid, BluetoothGattService.SERVICE_TYPE_PRIMARY)

            val rxChar = BluetoothGattCharacteristic(
                CHAR_RX_UUID,
                BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
                BluetoothGattCharacteristic.PERMISSION_WRITE
            )
            val txChar = BluetoothGattCharacteristic(
                CHAR_TX_UUID,
                BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PERMISSION_READ
            )
            val cccd = BluetoothGattDescriptor(
                CCCD_UUID,
                BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE
            )
            txChar.addDescriptor(cccd)

            service.addCharacteristic(rxChar)
            service.addCharacteristic(txChar)

            gattServer = server
            txCharacteristic = txChar
            gattServerServiceUuid = config.bleServiceUuid
            serviceAddedDeferred = newDeferred
            deferred = newDeferred

            added = server.addService(service)
        }
        if (added && deferred != null) {
            val ok = withTimeoutOrNull(1_500L) { deferred!!.await() } ?: false
            Log.d(TAG, "GATT server service ready for ${config.bleServiceUuid} (ok=$ok)")
        }
    }

    private fun startAdvertising(config: FamilyConfig, bt: BluetoothAdapter) {
        val advertiser = bt.bluetoothLeAdvertiser
        if (advertiser == null) {
            isAdvertising = false
            advErrorCode = -1
            updateStatusTelemetry()
            return
        }
        try {
            advertiser.stopAdvertising(advertiseCallback)
        } catch (_: Exception) {
        }
        val useLowPower = config.batterySaverMode || isBackgroundMode || isBtAudioCoexMode
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(
                if (useLowPower) AdvertiseSettings.ADVERTISE_MODE_LOW_POWER
                else AdvertiseSettings.ADVERTISE_MODE_BALANCED
            )
            .setTxPowerLevel(
                if (useLowPower) AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM
                else AdvertiseSettings.ADVERTISE_TX_POWER_HIGH
            )
            .setConnectable(true)
            .build()

        val payload4Bytes = buildBeaconMfgPayload(config.groupId, config.deviceId)

        if (!advCompactFallback) {
            // Single 29-byte Legacy BLE 4.0 Packet: Flags(3) + 128-bit UUID(18) + MfgData(8) = 29B <= 31B!
            // Zero Scan Response round-trip required -> works reliably on ALL chipsets & Airplane Mode!
            val advData = AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .setIncludeTxPowerLevel(false)
                .addServiceUuid(ParcelUuid(config.bleServiceUuid))
                .addManufacturerData(MANUFACTURER_ID, payload4Bytes)
                .build()
            advertiser.startAdvertising(settings, advData, advertiseCallback)
        } else {
            // Fallback for rare legacy chips that inject extra overhead: UUID-only primary (21B) + ScanResp
            val advData = AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .setIncludeTxPowerLevel(false)
                .addServiceUuid(ParcelUuid(config.bleServiceUuid))
                .build()
            val scanResp = AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .addManufacturerData(MANUFACTURER_ID, payload4Bytes)
                .build()
            advertiser.startAdvertising(settings, advData, scanResp, advertiseCallback)
        }
    }

    @Synchronized
    private fun restartScanSafely(
        config: FamilyConfig,
        bt: BluetoothAdapter,
        useSoftwareFallback: Boolean = false
    ) {
        val scanner = bt.bluetoothLeScanner ?: return
        val now = System.currentTimeMillis()
        while (scanStartHistory.isNotEmpty() && now - scanStartHistory.first() > 32_000L) {
            scanStartHistory.removeFirst()
        }
        if (scanStartHistory.size >= 4) {
            Log.d(TAG, "Deferring BLE scan restart to avoid OS throttling")
            return
        }

        try {
            if (isScanning) scanner.stopScan(scanCallback)
        } catch (_: Exception) {
        }
        isScanning = false

        val filters = if (useSoftwareFallback && !isBackgroundMode && !isBtAudioCoexMode) {
            emptyList()
        } else {
            listOf(
                ScanFilter.Builder()
                    .setServiceUuid(ParcelUuid(config.bleServiceUuid))
                    .build()
            )
        }

        val scanMode = if (config.batterySaverMode || isBackgroundMode || isBtAudioCoexMode) {
            ScanSettings.SCAN_MODE_LOW_POWER
        } else {
            ScanSettings.SCAN_MODE_BALANCED
        }

        val matchMode = if (isBackgroundMode || isBtAudioCoexMode) {
            ScanSettings.MATCH_MODE_STICKY
        } else {
            ScanSettings.MATCH_MODE_AGGRESSIVE
        }

        val batchingSupported = try {
            bt.isOffloadedScanBatchingSupported
        } catch (_: Exception) {
            false
        }
        val reportDelayMs = computeScanReportDelayMs(
            isBackgroundMode = isBackgroundMode,
            useSoftwareFallback = useSoftwareFallback,
            offloadedBatchingSupported = batchingSupported,
            batchingUnsupportedFallback = batchingUnsupportedFallback
        )
        usingBatchScan = reportDelayMs > 0L

        val settings = ScanSettings.Builder()
            .setScanMode(scanMode)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setMatchMode(matchMode)
            .setReportDelay(reportDelayMs)
            .build()

        try {
            scanner.startScan(filters, settings, scanCallback)
            scanStartHistory.addLast(now)
            isScanning = true
            updateStatusTelemetry()
        } catch (e: Exception) {
            isScanning = false
            _status.value = "BLE Scan ผิดพลาด: ${e.message?.take(28)}"
        }
    }

    private fun updateStatusTelemetry() {
        val bt = adapter
        if (bt == null || !bt.isEnabled) {
            _status.value = "Bluetooth ปิดอยู่"
            return
        }
        val connected = connectedPeerIds.size
        val advPart = when {
            isAdvertising -> "ส่ง ✓"
            advErrorCode == -1 -> "รับสแกนอย่างเดียว"
            advErrorCode != null -> "ส่ง error($advErrorCode)"
            else -> "กำลังเริ่มส่ง"
        }
        val scanPart = when {
            !isScanning -> "สแกนพักอยู่"
            isBtAudioCoexMode -> "โหมดถนอมหูฟัง BT ✓"
            isBackgroundMode -> "ประหยัดไฟ ✓"
            usingSoftwareScanFallback -> "โหมดเข้ากันได้ (พบ ${scanHitsCount.get()})"
            else -> "สแกน ✓ (พบ ${scanHitsCount.get()})"
        }
        val linkPart = if (connected > 0) " • เชื่อมแล้ว $connected" else ""
        _status.value = "$advPart • $scanPart$linkPart"
    }

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
            isAdvertising = true
            advErrorCode = null
            updateStatusTelemetry()
        }

        override fun onStartFailure(errorCode: Int) {
            isAdvertising = false
            advErrorCode = errorCode
            Log.w(TAG, "BLE Advertise failed: $errorCode (compactFallback=$advCompactFallback)")
            updateStatusTelemetry()

            val cfg = activeConfig ?: return
            val bt = adapter ?: return
            if (errorCode == ADVERTISE_FAILED_DATA_TOO_LARGE && !advCompactFallback) {
                advCompactFallback = true
                scope.launch(Dispatchers.IO) {
                    delay(400L)
                    if (running && bt.isEnabled) {
                        try {
                            startAdvertising(cfg, bt)
                        } catch (_: Exception) {
                        }
                    }
                }
            } else if (errorCode == ADVERTISE_FAILED_INTERNAL_ERROR || errorCode == ADVERTISE_FAILED_TOO_MANY_ADVERTISERS) {
                scope.launch(Dispatchers.IO) {
                    delay(3_000L)
                    if (running && bt.isEnabled && !isAdvertising) {
                        try {
                            startAdvertising(cfg, bt)
                        } catch (_: Exception) {
                        }
                    }
                }
            }
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanFailed(errorCode: Int) {
            isScanning = false
            val wasBatching = usingBatchScan
            usingBatchScan = false
            if (wasBatching && errorCode == SCAN_FAILED_FEATURE_UNSUPPORTED) {
                batchingUnsupportedFallback = true
                Log.w(TAG, "BLE offloaded scan batching unsupported; falling back to reportDelay=0")
                val cfg = activeConfig ?: return
                scope.launch(Dispatchers.IO) {
                    delay(1_000L)
                    val bt = adapter
                    if (running && bt != null && bt.isEnabled && !isScanning) {
                        restartScanSafely(cfg, bt, useSoftwareFallback = usingSoftwareScanFallback && !isBackgroundMode)
                    }
                }
                return
            }
            _status.value = "BLE สแกนสะดุด (code $errorCode) กำลังลองใหม่..."
            Log.w(TAG, "BLE onScanFailed: $errorCode")
            val cfg = activeConfig ?: return
            scope.launch(Dispatchers.IO) {
                delay(6_000L)
                val bt = adapter
                if (running && bt != null && bt.isEnabled && !isScanning) {
                    restartScanSafely(cfg, bt, useSoftwareFallback = usingSoftwareScanFallback && !isBackgroundMode)
                }
            }
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            if (results.isEmpty() || !running) return
            // Deduplicate batch hits by BLE address (keep strongest RSSI per device) to minimize CPU work
            val bestByAddr = LinkedHashMap<String, ScanResult>(results.size)
            for (r in results) {
                val addr = r.device?.address ?: continue
                val prev = bestByAddr[addr]
                if (prev == null || r.rssi > prev.rssi) {
                    bestByAddr[addr] = r
                }
            }
            for (result in bestByAddr.values) {
                handleScanResult(result)
            }
        }

        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handleScanResult(result)
        }

        private fun handleScanResult(result: ScanResult) {
            val cfg = activeConfig ?: return
            if (!running) return
            val record = result.scanRecord ?: return

            // Verify this beacon belongs to OUR family group (essential in software-fallback mode!)
            val mfg = record.getManufacturerSpecificData(MANUFACTURER_ID)
            val uuidMatches = record.serviceUuids?.any { it.uuid == cfg.bleServiceUuid } == true
            val mfgGroupMatches = mfg != null && matchesGroupTag(mfg, cfg.groupId)
            if (!uuidMatches && !mfgGroupMatches) return

            val device = result.device ?: return
            val addr = device.address ?: return

            val hits = scanHitsCount.incrementAndGet()
            val nowMs = System.currentTimeMillis()
            if (!isBackgroundMode && (hits == 1 || nowMs - lastScanTelemetryMs >= 2_500L)) {
                lastScanTelemetryMs = nowMs
                updateStatusTelemetry()
            }

            if (connectedPeerIds.size >= MAX_BLE_PEERS) return
            if (clientLinks.containsKey(addr) || serverLinks.containsKey(addr)) return
            val prevAttempt = connectingAddresses[addr]
            if (prevAttempt != null && System.currentTimeMillis() - prevAttempt < DIAL_COOLDOWN_MS) return

            val remoteDevTag = if (mfg != null && mfg.size >= 4) {
                ((mfg[2].toInt() and 0xFF) shl 8) or (mfg[3].toInt() and 0xFF)
            } else -1
            val myDevTag = computeDeviceTag(cfg.deviceId)

            // P0 RPA Guard: if this peer's 16-bit deviceTag is ALREADY connected & fresh over another
            // rotated RPA (ClientLink or ServerLink), NEVER dial a duplicate GATT link!
            if (isDeviceTagActivelyConnected(remoteDevTag, nowMs)) return

            // Deterministic tie-breaker so only 1 phone initiates fast while the other acts as GATT server
            connectingAddresses[addr] = nowMs
            val delayMs = if (remoteDevTag >= 0 && myDevTag > remoteDevTag) {
                Random.nextLong(120L, 350L)
            } else {
                Random.nextLong(2200L, 3600L)
            }

            scope.launch(Dispatchers.IO) {
                delay(delayMs)
                if (!running) return@launch
                if (clientLinks.containsKey(addr) || serverLinks.containsKey(addr) ||
                    isDeviceTagActivelyConnected(remoteDevTag, System.currentTimeMillis())
                ) {
                    connectingAddresses.remove(addr)
                    return@launch
                }
                try {
                    Log.d(TAG, "Connecting GATT to nearby family peer $addr (rssi=${result.rssi})")
                    val gatt = device.connectGatt(context, false, gattClientCallback, BluetoothDevice.TRANSPORT_LE)
                    if (gatt != null) {
                        clientLinks[addr] = ClientLink(address = addr, gatt = gatt)
                        peerMap[PEER_PREFIX + addr] = PeerInfo(
                            endpointId = PEER_PREFIX + addr,
                            displayName = "สมาชิก (BLE)",
                            connected = false,
                            transport = "BLE"
                        )
                        emitPeers()
                    } else {
                        connectingAddresses.remove(addr)
                    }
                } catch (e: Exception) {
                    connectingAddresses.remove(addr)
                    Log.w(TAG, "BLE connectGatt failed: ${e.message}")
                }
            }
        }
    }

    private fun startDiscoverServicesOnce(link: ClientLink) {
        if (!link.discoveryStarted.compareAndSet(false, true)) return
        link.mtuTimeoutJob?.cancel()
        link.mtuTimeoutJob = null
        try {
            val started = link.gatt.discoverServices()
            if (!started) {
                Log.w(TAG, "discoverServices() returned false for ${link.address}")
                cleanupClientLink(link.address, link.gatt, shortRetry = true)
            }
        } catch (e: Exception) {
            Log.w(TAG, "discoverServices() threw for ${link.address}: ${e.message}")
            cleanupClientLink(link.address, link.gatt, shortRetry = true)
        }
    }

    /**
     * Best-effort hidden Android BluetoothGatt.refresh() to clear stale GATT tables after Airplane Mode toggles.
     */
    private fun refreshGattCache(gatt: BluetoothGatt) {
        try {
            val method = gatt.javaClass.getMethod("refresh")
            method.invoke(gatt)
        } catch (_: Exception) {
        }
    }

    private val gattClientCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            val addr = gatt.device.address ?: return
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                connectingAddresses.remove(addr)
                val link = clientLinks[addr] ?: return
                Log.d(TAG, "GATT connected to $addr; negotiating MTU with deadlock-proof fallback")

                // Golden 300ms settle delay for Samsung/HONOR/MediaTek/Android 8-16 before GATT ops
                link.mtuTimeoutJob?.cancel()
                link.mtuTimeoutJob = scope.launch(Dispatchers.IO) {
                    delay(300L)
                    if (!running || clientLinks[addr] !== link) return@launch
                    val mtuQueued = try {
                        gatt.requestMtu(517)
                    } catch (_: Exception) {
                        false
                    }
                    if (!mtuQueued) {
                        startDiscoverServicesOnce(link)
                        return@launch
                    }
                    // Android 14/15 deadlock guard: if OS already auto-negotiated MTU and never fires
                    // onMtuChanged(), proceed directly to discoverServices() after 1.2s!
                    delay(1_200L)
                    if (running && clientLinks[addr] === link && !link.discoveryStarted.get()) {
                        Log.d(TAG, "onMtuChanged fallback triggered for $addr -> calling discoverServices()")
                        startDiscoverServicesOnce(link)
                    }
                }
            } else {
                Log.w(TAG, "GATT client state=$newState status=$status for $addr")
                val wasReady = clientLinks[addr]?.ready == true
                cleanupClientLink(addr, gatt, shortRetry = !wasReady)
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            val addr = gatt.device.address ?: return
            val link = clientLinks[addr] ?: return
            link.mtu = if (status == BluetoothGatt.GATT_SUCCESS && mtu >= 23) mtu else 23
            Log.d(TAG, "MTU negotiated for $addr: ${link.mtu} (status=$status)")
            startDiscoverServicesOnce(link)
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            val cfg = activeConfig ?: return
            val addr = gatt.device.address ?: return
            val link = clientLinks[addr] ?: return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                cleanupClientLink(addr, gatt, shortRetry = true)
                return
            }
            val matchingServices = gatt.services.filter { it.uuid == cfg.bleServiceUuid }
            if (matchingServices.size > 1) {
                Log.w(TAG, "Peer $addr exposed ${matchingServices.size} duplicate family GATT services; selecting newest")
            }
            val service = matchingServices.lastOrNull()
            val rxChar = service?.getCharacteristic(CHAR_RX_UUID)
            val txChar = service?.getCharacteristic(CHAR_TX_UUID)
            if (rxChar == null || txChar == null) {
                if (link.serviceRetryCount == 0) {
                    // Clear potentially stale GATT cache (very common after Airplane Mode toggle) & retry once
                    link.serviceRetryCount = 1
                    Log.w(TAG, "Family GATT service missing on $addr — refreshing GATT cache & retrying once")
                    refreshGattCache(gatt)
                    scope.launch(Dispatchers.IO) {
                        delay(500L)
                        if (running && clientLinks[addr] === link && !link.ready) {
                            try {
                                gatt.discoverServices()
                            } catch (_: Exception) {
                                cleanupClientLink(addr, gatt, shortRetry = true)
                            }
                        }
                    }
                    return
                }
                cleanupClientLink(addr, gatt, shortRetry = true)
                return
            }
            Log.d(TAG, "Services discovered on $addr (matches=${matchingServices.size}); subscribing CCCD")
            link.rxChar = rxChar
            gatt.setCharacteristicNotification(txChar, true)
            val cccd = txChar.getDescriptor(CCCD_UUID)
            if (cccd != null) {
                val wrote = try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothGatt.GATT_SUCCESS
                    } else {
                        @Suppress("DEPRECATION")
                        cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        @Suppress("DEPRECATION")
                        gatt.writeDescriptor(cccd)
                    }
                } catch (_: Exception) {
                    false
                }
                if (!wrote) {
                    Log.w(TAG, "writeDescriptor returned false for $addr — proceeding ready")
                    markClientReady(link)
                } else {
                    link.cccdTimeoutJob?.cancel()
                    link.cccdTimeoutJob = scope.launch(Dispatchers.IO) {
                        delay(3_500L)
                        if (running && clientLinks[addr] === link && !link.ready) {
                            Log.w(TAG, "CCCD write timed out for $addr — resetting link for fast retry")
                            cleanupClientLink(addr, gatt, shortRetry = true)
                        }
                    }
                }
            } else {
                markClientReady(link)
            }
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            val addr = gatt.device.address ?: return
            val link = clientLinks[addr] ?: return
            link.cccdTimeoutJob?.cancel()
            link.cccdTimeoutJob = null
            Log.d(TAG, "CCCD descriptor write result for $addr: status=$status")
            if (status == BluetoothGatt.GATT_SUCCESS) {
                markClientReady(link)
            } else {
                cleanupClientLink(addr, gatt, shortRetry = true)
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            val addr = gatt.device.address ?: return
            clientLinks[addr]?.let {
                it.lastActivityMs = System.currentTimeMillis()
                it.writeAck?.complete(status == BluetoothGatt.GATT_SUCCESS)
            }
        }

        @Deprecated("Deprecated in Android 13, kept for API 26-32")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            @Suppress("DEPRECATION")
            val bytes = characteristic.value ?: return
            handleIncomingBleBytes(PEER_PREFIX + gatt.device.address, bytes)
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleIncomingBleBytes(PEER_PREFIX + gatt.device.address, value)
        }
    }

    private fun markClientReady(link: ClientLink) {
        if (link.ready) return
        link.ready = true
        link.mtuTimeoutJob?.cancel()
        link.mtuTimeoutJob = null
        link.cccdTimeoutJob?.cancel()
        link.cccdTimeoutJob = null
        link.lastActivityMs = System.currentTimeMillis()
        Log.i(TAG, "BLE ClientLink READY: ${link.address} (mtu=${link.mtu})")

        // Only adjust connection priority AFTER service discovery & CCCD subscription finished cleanly!
        try {
            link.gatt.requestConnectionPriority(
                if (isBackgroundMode || isBtAudioCoexMode) BluetoothGatt.CONNECTION_PRIORITY_LOW_POWER
                else BluetoothGatt.CONNECTION_PRIORITY_BALANCED
            )
        } catch (_: Exception) {
        }

        val peerId = PEER_PREFIX + link.address
        peerMap[peerId] = PeerInfo(
            endpointId = peerId,
            displayName = peerMap[peerId]?.displayName ?: "สมาชิก (BLE)",
            deviceId = peerMap[peerId]?.deviceId,
            connected = true,
            transport = "BLE"
        )
        emitPeers()
        updateStatusTelemetry()

        link.writerJob = scope.launch(Dispatchers.IO) {
            suspend fun writeSingleChunk(chunk: ByteArray): Boolean {
                val rx = link.rxChar ?: return false
                val ack = CompletableDeferred<Boolean>()
                link.writeAck = ack
                val ok = try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        link.gatt.writeCharacteristic(
                            rx,
                            chunk,
                            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                        ) == BluetoothGatt.GATT_SUCCESS
                    } else {
                        @Suppress("DEPRECATION")
                        rx.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                        @Suppress("DEPRECATION")
                        rx.value = chunk
                        @Suppress("DEPRECATION")
                        link.gatt.writeCharacteristic(rx)
                    }
                } catch (_: Exception) {
                    false
                }
                if (ok) {
                    withTimeoutOrNull(450L) { ack.await() }
                } else {
                    delay(15)
                }
                link.writeAck = null
                return true
            }

            while (isActive && running && link.ready) {
                val nextPtt = link.pttQueue.tryReceive().getOrNull()
                if (nextPtt != null) {
                    if (!nextPtt.preserveEnd && System.currentTimeMillis() - nextPtt.createdAtMs > PTT_STALE_DROP_MS) {
                        continue
                    }
                    val chunkPayloadSize = (link.mtu - 3).coerceIn(20, 509)
                    for (chunk in BleChunker.split(nextPtt.payload, chunkPayloadSize)) {
                        if (!running || !link.ready || !writeSingleChunk(chunk)) break
                    }
                    continue
                }

                val item: Any? = try {
                    select<Any?> {
                        link.pttQueue.onReceiveCatching { it.getOrNull() }
                        link.writeQueue.onReceiveCatching { it.getOrNull() }
                    }
                } catch (_: Exception) {
                    null
                } ?: break

                when (item) {
                    is QueuedPttPayload -> {
                        if (!item.preserveEnd && System.currentTimeMillis() - item.createdAtMs > PTT_STALE_DROP_MS) {
                            continue
                        }
                        val chunkPayloadSize = (link.mtu - 3).coerceIn(20, 509)
                        for (chunk in BleChunker.split(item.payload, chunkPayloadSize)) {
                            if (!running || !link.ready || !writeSingleChunk(chunk)) break
                        }
                    }
                    is ByteArray -> {
                        if (!writeSingleChunk(item)) break
                    }
                }
            }
        }
        onPeerConnected(peerId)
    }

    private fun cleanupClientLink(addr: String, gatt: BluetoothGatt, shortRetry: Boolean = false) {
        if (shortRetry) {
            connectingAddresses[addr] = System.currentTimeMillis() - (DIAL_COOLDOWN_MS - 2_500L)
        } else {
            connectingAddresses.remove(addr)
        }
        val link = clientLinks.remove(addr)
        link?.ready = false
        link?.mtuTimeoutJob?.cancel()
        link?.cccdTimeoutJob?.cancel()
        link?.writerJob?.cancel()
        link?.pttQueue?.close()
        link?.writeQueue?.close()
        try {
            gatt.disconnect()
            gatt.close()
        } catch (_: Exception) {
        }
        val peerId = PEER_PREFIX + addr
        if (!serverLinks.containsKey(addr)) {
            peerMap.remove(peerId)
            reassembler.clearPeer(peerId)
            emitPeers()
        }
        updateStatusTelemetry()
    }

    private fun createGattServerCallback(
        ownerProvider: () -> BluetoothGattServer?,
        addedDeferred: CompletableDeferred<Boolean>
    ): BluetoothGattServerCallback = object : BluetoothGattServerCallback() {
        override fun onServiceAdded(status: Int, service: BluetoothGattService?) {
            addedDeferred.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            val owner = ownerProvider()
            if (owner == null || owner !== gattServer) return
            val addr = device.address ?: return
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                val knownMtu = negotiatedMtuByAddr[addr] ?: 23
                serverLinks.putIfAbsent(addr, ServerLink(addr, device, mtu = knownMtu))
            } else {
                val sLink = serverLinks.remove(addr)
                negotiatedMtuByAddr.remove(addr)
                sLink?.subscribed = false
                sLink?.notifierJob?.cancel()
                sLink?.pttQueue?.close()
                sLink?.notifyQueue?.close()
                val peerId = PEER_PREFIX + addr
                if (!clientLinks.containsKey(addr)) {
                    peerMap.remove(peerId)
                    reassembler.clearPeer(peerId)
                    emitPeers()
                }
                updateStatusTelemetry()
            }
        }

        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
            val owner = ownerProvider()
            if (owner == null || owner !== gattServer) return
            val addr = device.address ?: return
            val safeMtu = mtu.coerceAtLeast(23)
            negotiatedMtuByAddr[addr] = safeMtu
            serverLinks[addr]?.mtu = safeMtu
            Log.d(TAG, "ServerLink MTU updated for $addr: $safeMtu")
        }

        override fun onDescriptorWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?
        ) {
            val owner = ownerProvider()
            val isCurrent = owner != null && owner === gattServer
            if (responseNeeded) {
                val respStatus = if (isCurrent) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_FAILURE
                try {
                    owner?.sendResponse(device, requestId, respStatus, 0, if (isCurrent) value else null)
                } catch (_: Exception) {
                }
            }
            if (!isCurrent) return
            if (descriptor.uuid == CCCD_UUID) {
                val addr = device.address ?: return
                val enabled = value != null && value.contentEquals(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                val knownMtu = negotiatedMtuByAddr[addr] ?: 23
                val sLink = serverLinks.getOrPut(addr) { ServerLink(addr, device, mtu = knownMtu) }
                if (knownMtu > sLink.mtu) sLink.mtu = knownMtu
                if (enabled && !sLink.subscribed) {
                    markServerLinkSubscribed(sLink)
                }
            }
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?
        ) {
            val owner = ownerProvider()
            val isCurrent = owner != null && owner === gattServer
            if (responseNeeded) {
                val respStatus = if (isCurrent) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_FAILURE
                try {
                    owner?.sendResponse(device, requestId, respStatus, 0, null)
                } catch (_: Exception) {
                }
            }
            if (!isCurrent) return
            if (characteristic.uuid == CHAR_RX_UUID && value != null) {
                val addr = device.address ?: return
                handleIncomingBleBytes(PEER_PREFIX + addr, value)
            }
        }

        override fun onNotificationSent(device: BluetoothDevice, status: Int) {
            val owner = ownerProvider()
            if (owner == null || owner !== gattServer) return
            val addr = device.address ?: return
            serverLinks[addr]?.let {
                it.lastActivityMs = System.currentTimeMillis()
                it.notifyAck?.complete(status == BluetoothGatt.GATT_SUCCESS)
            }
        }
    }

    private fun markServerLinkSubscribed(sLink: ServerLink) {
        sLink.subscribed = true
        sLink.lastActivityMs = System.currentTimeMillis()
        Log.i(TAG, "BLE ServerLink SUBSCRIBED: ${sLink.address} (mtu=${sLink.mtu})")
        val peerId = PEER_PREFIX + sLink.address
        peerMap[peerId] = PeerInfo(
            endpointId = peerId,
            displayName = peerMap[peerId]?.displayName ?: "สมาชิก (BLE)",
            deviceId = peerMap[peerId]?.deviceId,
            connected = true,
            transport = "BLE"
        )
        emitPeers()
        updateStatusTelemetry()

        sLink.notifierJob = scope.launch(Dispatchers.IO) {
            suspend fun notifySingleChunk(chunk: ByteArray): Boolean {
                val server = gattServer ?: return false
                val tx = txCharacteristic ?: return false
                val ack = CompletableDeferred<Boolean>()
                sLink.notifyAck = ack
                val ok = try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        server.notifyCharacteristicChanged(sLink.device, tx, false, chunk) == BluetoothGatt.GATT_SUCCESS
                    } else {
                        @Suppress("DEPRECATION")
                        tx.value = chunk
                        @Suppress("DEPRECATION")
                        server.notifyCharacteristicChanged(sLink.device, tx, false)
                    }
                } catch (_: Exception) {
                    false
                }
                if (ok) {
                    withTimeoutOrNull(450L) { ack.await() }
                } else {
                    delay(15)
                }
                sLink.notifyAck = null
                return true
            }

            while (isActive && running && sLink.subscribed) {
                val nextPtt = sLink.pttQueue.tryReceive().getOrNull()
                if (nextPtt != null) {
                    if (!nextPtt.preserveEnd && System.currentTimeMillis() - nextPtt.createdAtMs > PTT_STALE_DROP_MS) {
                        continue
                    }
                    val chunkPayloadSize = (sLink.mtu - 3).coerceIn(20, 509)
                    for (chunk in BleChunker.split(nextPtt.payload, chunkPayloadSize)) {
                        if (!running || !sLink.subscribed || !notifySingleChunk(chunk)) break
                    }
                    continue
                }

                val item: Any? = try {
                    select<Any?> {
                        sLink.pttQueue.onReceiveCatching { it.getOrNull() }
                        sLink.notifyQueue.onReceiveCatching { it.getOrNull() }
                    }
                } catch (_: Exception) {
                    null
                } ?: break

                when (item) {
                    is QueuedPttPayload -> {
                        if (!item.preserveEnd && System.currentTimeMillis() - item.createdAtMs > PTT_STALE_DROP_MS) {
                            continue
                        }
                        val chunkPayloadSize = (sLink.mtu - 3).coerceIn(20, 509)
                        for (chunk in BleChunker.split(item.payload, chunkPayloadSize)) {
                            if (!running || !sLink.subscribed || !notifySingleChunk(chunk)) break
                        }
                    }
                    is ByteArray -> {
                        if (!notifySingleChunk(item)) break
                    }
                }
            }
        }
        onPeerConnected(peerId)
    }

    private fun handleIncomingBleBytes(peerId: String, chunk: ByteArray) {
        val addr = peerId.removePrefix(PEER_PREFIX)
        val now = System.currentTimeMillis()
        clientLinks[addr]?.lastActivityMs = now
        serverLinks[addr]?.lastActivityMs = now

        val fullPayload = reassembler.feed(peerId, chunk) ?: return
        val raw = String(fullPayload, StandardCharsets.UTF_8)
        val frame = MeshFrame.fromJson(raw) ?: return
        peerMap[peerId]?.let { p ->
            peerMap[peerId] = p.copy(lastSeenMs = now)
        }
        if (frame is MeshFrame.Ping) return
        onFrameReceived(peerId, frame)
    }

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (!running) return
            val cfg = activeConfig ?: return
            if (intent.action == BluetoothAdapter.ACTION_STATE_CHANGED) {
                val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                when (state) {
                    BluetoothAdapter.STATE_OFF, BluetoothAdapter.STATE_TURNING_OFF -> {
                        stopBleStack()
                        peerMap.clear()
                        emitPeers()
                        _status.value = "Bluetooth ปิดอยู่"
                    }
                    BluetoothAdapter.STATE_ON -> {
                        _status.value = "Bluetooth เปิดแล้ว กำลังเริ่ม BLE..."
                        scope.launch(Dispatchers.IO) {
                            delay(1_200L)
                            if (running && activeConfig?.groupId == cfg.groupId) {
                                startBleStack(cfg)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun registerBluetoothReceiver() {
        if (receiverRegistered) return
        try {
            val filter = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(bluetoothReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                context.registerReceiver(bluetoothReceiver, filter)
            }
            receiverRegistered = true
        } catch (_: Exception) {
        }
    }

    private fun unregisterBluetoothReceiver() {
        if (!receiverRegistered) return
        try {
            context.unregisterReceiver(bluetoothReceiver)
        } catch (_: Exception) {
        }
        receiverRegistered = false
    }

    private fun emitPeers() {
        _peers.value = peerMap.values.sortedWith(
            compareByDescending<PeerInfo> { it.connected }.thenBy { it.displayName }
        )
    }

    companion object {
        private const val TAG = "BleDirectMesh"
        private const val PEER_PREFIX = "ble:"
        private const val MANUFACTURER_ID = 0xBAAA
        private const val MAX_BLE_PEERS = 7
        private const val DIAL_COOLDOWN_MS = 8_000L
        private const val HANDSHAKE_TIMEOUT_MS = 10_000L
        private const val ACTIVE_LINK_FRESH_MS = 95_000L
        private const val ZOMBIE_TIMEOUT_MS = 210_000L
        private const val PTT_STALE_DROP_MS = 1_500L
        const val BACKGROUND_SCAN_REPORT_DELAY_MS = 10_000L

        private val CHAR_RX_UUID: UUID = UUID.fromString("0000b101-0000-1000-8000-00805f9b34fb")
        private val CHAR_TX_UUID: UUID = UUID.fromString("0000b102-0000-1000-8000-00805f9b34fb")
        private val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        fun computeDeviceTag(deviceId: String): Int = deviceId.hashCode() and 0xFFFF

        /**
         * Uses 10s hardware scan batching ONLY in background when offloaded batching is supported
         * (cuts UART/SoC wakeup interrupts ~10x while keeping CALLBACK_TYPE_ALL_MATCHES safe against
         * 15-minute RPA disconnect traps).
         */
        fun computeScanReportDelayMs(
            isBackgroundMode: Boolean,
            useSoftwareFallback: Boolean,
            offloadedBatchingSupported: Boolean,
            batchingUnsupportedFallback: Boolean
        ): Long = if (
            isBackgroundMode &&
            !useSoftwareFallback &&
            offloadedBatchingSupported &&
            !batchingUnsupportedFallback
        ) {
            BACKGROUND_SCAN_REPORT_DELAY_MS
        } else {
            0L
        }

        /**
         * Builds a compact 4-byte manufacturer beacon payload:
         * [0..1] = 16-bit family group hash, [2..3] = 16-bit device tie-breaker hash.
         * Fits alongside a 128-bit Service UUID inside a single 29-byte Legacy BLE 4.0 packet!
         */
        fun buildBeaconMfgPayload(groupId: String, deviceId: String): ByteArray {
            val gHash = groupId.hashCode()
            val dHash = computeDeviceTag(deviceId)
            return byteArrayOf(
                ((gHash ushr 8) and 0xFF).toByte(),
                (gHash and 0xFF).toByte(),
                ((dHash ushr 8) and 0xFF).toByte(),
                (dHash and 0xFF).toByte()
            )
        }

        fun matchesGroupTag(mfgPayload: ByteArray, groupId: String): Boolean {
            if (mfgPayload.size < 2) return false
            val gHash = groupId.hashCode()
            val b0 = ((gHash ushr 8) and 0xFF).toByte()
            val b1 = (gHash and 0xFF).toByte()
            return mfgPayload[0] == b0 && mfgPayload[1] == b1
        }
    }
}
