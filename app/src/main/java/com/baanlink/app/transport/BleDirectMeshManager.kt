package com.baanlink.app.transport

import android.annotation.SuppressLint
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.charset.StandardCharsets
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/**
 * Ultra-Low-Power Native Android BLE Full-Duplex Mesh Transport (v1.2):
 * - Foreground: SCAN_MODE_BALANCED (fast 1-3s auto-discovery without tripping Android 30-min kill rule)
 * - Background: SCAN_MODE_LOW_POWER + Hardware Service-UUID ScanFilter (chip listens while CPU sleeps!)
 * - Adaptive Connection Priority: BALANCED at idle (microamps), auto-boosted to HIGH during Walkie-Talkie/transfer
 * - Scan Throttle Guard: never exceeds 4 startScan() calls per 30s & handles onScanFailed() cleanly
 * - Keep-Alive Heartbeat (40s) & deviceId dedup across Android 15-minute BLE MAC address rotation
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
    private val connectingAddresses = ConcurrentHashMap<String, Long>()
    private val peerMap = ConcurrentHashMap<String, PeerInfo>()

    // Track recent startScan timestamps so we NEVER trigger Android's 5-scans-in-30s silent ban
    private val scanStartHistory = ArrayDeque<Long>()

    private var gattServer: BluetoothGattServer? = null
    private var txCharacteristic: BluetoothGattCharacteristic? = null

    @Volatile
    private var isAdvertising = false

    @Volatile
    private var isScanning = false

    @Volatile
    private var isBackgroundMode = false

    private var receiverRegistered = false

    @Volatile
    private var activeConfig: FamilyConfig? = null

    @Volatile
    private var running = false

    private var watchdogJob: Job? = null
    private var priorityResetJob: Job? = null

    private val _peers = MutableStateFlow<List<PeerInfo>>(emptyList())
    val peers: StateFlow<List<PeerInfo>> = _peers.asStateFlow()

    private val _status = MutableStateFlow("รอเริ่มระบบ BLE")
    val status: StateFlow<String> = _status.asStateFlow()

    private class ClientLink(
        val address: String,
        val gatt: BluetoothGatt,
        var rxChar: BluetoothGattCharacteristic? = null,
        @Volatile var mtu: Int = 23,
        @Volatile var ready: Boolean = false,
        @Volatile var lastActivityMs: Long = System.currentTimeMillis(),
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
        val notifyQueue: Channel<ByteArray> = Channel(Channel.UNLIMITED),
        @Volatile var notifyAck: CompletableDeferred<Boolean>? = null,
        var notifierJob: Job? = null
    )

    val connectedPeerIds: List<String>
        get() = peerMap.values.filter { it.connected }.map { it.endpointId }

    fun start(config: FamilyConfig) {
        stop()
        activeConfig = config
        running = true
        registerBluetoothReceiver()
        startBleStack(config)
        startWatchdog(config)
    }

    fun stop() {
        running = false
        watchdogJob?.cancel()
        watchdogJob = null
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
     * Even if OEM power managers suspend/kill our process, the Bluetooth chip continues listening
     * in hardware and wakes BleWakeReceiver whenever a nearby family device advertises.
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
                .setCallbackType(ScanSettings.CALLBACK_TYPE_FIRST_MATCH)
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

    private fun buildHardwareWakePendingIntent(): android.app.PendingIntent {
        val intent = Intent(context, com.baanlink.app.service.BleWakeReceiver::class.java)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_MUTABLE
        } else {
            android.app.PendingIntent.FLAG_UPDATE_CURRENT
        }
        return android.app.PendingIntent.getBroadcast(context, 4102, intent, flags)
    }

    /**
     * Switches between fast foreground discovery (BALANCED) and ultra-low-power background standby (LOW_POWER).
     */
    fun setBackgroundMode(inBackground: Boolean) {
        if (isBackgroundMode == inBackground) return
        isBackgroundMode = inBackground
        val cfg = activeConfig ?: return
        val bt = adapter ?: return
        if (!running || !bt.isEnabled) return

        scope.launch(Dispatchers.IO) {
            // Re-apply scan mode gently respecting throttle guard
            restartScanSafely(cfg, bt)
            if (inBackground) {
                setAllClientPriorities(BluetoothGatt.CONNECTION_PRIORITY_BALANCED)
                if (cfg.alwaysActiveStandby) armHardwareWakeScan(cfg)
                _status.value = "BLE โหมดประหยัดไฟ (พร้อมรับ ว.2 + SOS)"
            } else {
                _status.value = "BLE พร้อมทำงาน (ค้นหาอัตโนมัติ)"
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
            if (gattServer == null) {
                try {
                    setupGattServer(cfg)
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
                restartScanSafely(cfg, bt)
            }
        }
    }

    /**
     * Temporarily boosts connected BLE links to HIGH speed during Walkie-Talkie or media transfer,
     * then automatically returns to low-power BALANCED mode 3 seconds after traffic stops.
     */
    fun boostConnectionPriorityTemporarily() {
        if (clientLinks.isEmpty()) return
        setAllClientPriorities(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
        priorityResetJob?.cancel()
        priorityResetJob = scope.launch(Dispatchers.IO) {
            delay(3_500L)
            setAllClientPriorities(BluetoothGatt.CONNECTION_PRIORITY_BALANCED)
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

        if (frame is MeshFrame.EncryptedPtt || payload.size > 1500) {
            boostConnectionPriorityTemporarily()
        }

        val cLink = clientLinks[address]
        if (cLink != null && cLink.ready) {
            val chunks = BleChunker.split(payload, (cLink.mtu - 3).coerceAtMost(509))
            for (chunk in chunks) cLink.writeQueue.trySend(chunk)
            return
        }

        val sLink = serverLinks[address]
        if (sLink != null && sLink.subscribed) {
            val chunks = BleChunker.split(payload, (sLink.mtu - 3).coerceAtMost(509))
            for (chunk in chunks) sLink.notifyQueue.trySend(chunk)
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
     * Associates a BLE peer with its stable deviceId and evicts any stale zombie link
     * left over from an earlier rotated BLE MAC address.
     */
    fun updatePeerIdentity(blePeerId: String, deviceId: String, nickname: String) {
        // Evict stale duplicate links belonging to the same deviceId under an old rotated MAC
        val staleEntries = peerMap.entries.filter { (id, info) ->
            id != blePeerId && info.deviceId == deviceId
        }
        for ((oldPeerId, _) in staleEntries) {
            val oldAddr = oldPeerId.removePrefix(PEER_PREFIX)
            clientLinks[oldAddr]?.let { cleanupClientLink(oldAddr, it.gatt) }
            serverLinks.remove(oldAddr)?.let { s ->
                s.subscribed = false
                s.notifierJob?.cancel()
                s.notifyQueue.close()
            }
            peerMap.remove(oldPeerId)
            reassembler.clearPeer(oldPeerId)
        }

        val existing = peerMap[blePeerId]
        if (existing != null) {
            peerMap[blePeerId] = existing.copy(
                displayName = nickname,
                deviceId = deviceId,
                lastSeenMs = System.currentTimeMillis()
            )
            emitPeers()
        }
    }

    private fun startBleStack(config: FamilyConfig) {
        val bt = adapter
        if (bt == null || !bt.isEnabled) {
            _status.value = "Bluetooth ปิดอยู่"
            return
        }
        try {
            setupGattServer(config)
            startAdvertising(config, bt)
            restartScanSafely(config, bt)
            _status.value = if (isBackgroundMode) {
                "BLE โหมดประหยัดไฟ (พร้อมรับ ว.2 + SOS)"
            } else {
                "BLE พร้อมทำงาน (ค้นหาอัตโนมัติ)"
            }
        } catch (se: SecurityException) {
            _status.value = "ยังไม่ได้รับสิทธิ์ Bluetooth"
            Log.w(TAG, "Missing BLE permission", se)
        } catch (e: Exception) {
            _status.value = "BLE ผิดพลาด: ${e.message?.take(30)}"
            Log.w(TAG, "startBleStack error", e)
        }
    }

    private fun stopBleStack() {
        val bt = adapter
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
            link.writerJob?.cancel()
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
            link.notifyQueue.close()
        }
        serverLinks.clear()
        connectingAddresses.clear()

        try {
            gattServer?.close()
        } catch (_: Exception) {
        }
        gattServer = null
        txCharacteristic = null
    }

    private fun startWatchdog(config: FamilyConfig) {
        watchdogJob?.cancel()
        watchdogJob = scope.launch(Dispatchers.IO) {
            var tick = 0
            while (isActive && running) {
                delay(20_000L)
                if (!running) break
                tick++

                val now = System.currentTimeMillis()
                connectingAddresses.entries.removeIf { now - it.value > 15_000L }

                // Every 40s: send tiny keep-alive PING on connected links & evict zombie links silent > 100s
                if (tick % 2 == 0) {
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
                                sLink.notifyQueue.close()
                                serverLinks.remove(addr)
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

                // Self-heal advertiser & scanner without violating Android's 5-scans/30s rule
                val bt = adapter
                if (bt != null && bt.isEnabled) {
                    if (!isAdvertising) {
                        try {
                            startAdvertising(config, bt)
                        } catch (_: Exception) {
                        }
                    }
                    if (!isScanning && connectedPeerIds.size < MAX_BLE_PEERS) {
                        restartScanSafely(config, bt)
                    }
                }
            }
        }
    }

    private fun setupGattServer(config: FamilyConfig) {
        gattServer?.close()
        val server = bluetoothManager?.openGattServer(context, gattServerCallback) ?: return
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
        server.addService(service)

        gattServer = server
        txCharacteristic = txChar
    }

    private fun startAdvertising(config: FamilyConfig, bt: BluetoothAdapter) {
        val advertiser = bt.bluetoothLeAdvertiser
        if (advertiser == null) {
            _status.value = "เครื่องนี้ไม่รองรับ BLE Advertise (รับสแกนอย่างเดียว)"
            return
        }
        val useLowPower = config.batterySaverMode || isBackgroundMode
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(
                if (useLowPower) AdvertiseSettings.ADVERTISE_MODE_LOW_POWER
                else AdvertiseSettings.ADVERTISE_MODE_BALANCED
            )
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .setConnectable(true)
            .build()

        val advData = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceUuid(ParcelUuid(config.bleServiceUuid))
            .build()

        val shortIdBytes = config.deviceId.take(6).toByteArray(StandardCharsets.UTF_8)
        val scanResp = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addManufacturerData(MANUFACTURER_ID, shortIdBytes)
            .build()

        advertiser.startAdvertising(settings, advData, scanResp, advertiseCallback)
    }

    @Synchronized
    private fun restartScanSafely(config: FamilyConfig, bt: BluetoothAdapter) {
        val scanner = bt.bluetoothLeScanner ?: return
        val now = System.currentTimeMillis()
        while (scanStartHistory.isNotEmpty() && now - scanStartHistory.first() > 32_000L) {
            scanStartHistory.removeFirst()
        }
        if (scanStartHistory.size >= 4) {
            // Respect Android's 5-scans-per-30s hard throttle limit!
            Log.d(TAG, "Deferring BLE scan restart to avoid OS throttling")
            return
        }

        try {
            if (isScanning) scanner.stopScan(scanCallback)
        } catch (_: Exception) {
        }
        isScanning = false

        val filter = ScanFilter.Builder()
            .setServiceUuid(ParcelUuid(config.bleServiceUuid))
            .build()

        // Hardware-filtered LOW_POWER in background keeps CPU asleep & never triggers Android's 30-min kill!
        val scanMode = if (config.batterySaverMode || isBackgroundMode) {
            ScanSettings.SCAN_MODE_LOW_POWER
        } else {
            ScanSettings.SCAN_MODE_BALANCED
        }

        val settings = ScanSettings.Builder()
            .setScanMode(scanMode)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
            .build()

        try {
            scanner.startScan(listOf(filter), settings, scanCallback)
            scanStartHistory.addLast(now)
            isScanning = true
        } catch (e: Exception) {
            isScanning = false
            _status.value = "BLE Scan ผิดพลาด: ${e.message?.take(28)}"
        }
    }

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
            isAdvertising = true
        }

        override fun onStartFailure(errorCode: Int) {
            isAdvertising = false
            Log.w(TAG, "BLE Advertise failed: $errorCode")
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanFailed(errorCode: Int) {
            isScanning = false
            _status.value = "BLE สแกนสะดุด (code $errorCode) กำลังลองใหม่..."
            Log.w(TAG, "BLE onScanFailed: $errorCode")
            val cfg = activeConfig ?: return
            scope.launch(Dispatchers.IO) {
                delay(10_000L)
                val bt = adapter
                if (running && bt != null && bt.isEnabled && !isScanning) {
                    restartScanSafely(cfg, bt)
                }
            }
        }

        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val cfg = activeConfig ?: return
            if (!running) return
            val device = result.device ?: return
            val addr = device.address ?: return

            if (connectedPeerIds.size >= MAX_BLE_PEERS) return
            if (clientLinks.containsKey(addr) || serverLinks.containsKey(addr)) return
            val prevAttempt = connectingAddresses[addr]
            if (prevAttempt != null && System.currentTimeMillis() - prevAttempt < 12_000L) return

            val mfg = result.scanRecord?.getManufacturerSpecificData(MANUFACTURER_ID)
            val remoteShortId = mfg?.let { String(it, StandardCharsets.UTF_8) }

            // If we already hold an active connection to this exact remoteShortId (pre-MAC rotation), skip!
            if (remoteShortId != null && peerMap.values.any { it.connected && it.deviceId?.startsWith(remoteShortId) == true }) {
                return
            }

            val myShortId = cfg.deviceId.take(6)
            connectingAddresses[addr] = System.currentTimeMillis()
            val delayMs = if (remoteShortId != null && myShortId > remoteShortId) {
                Random.nextLong(150L, 450L)
            } else {
                Random.nextLong(2200L, 3800L)
            }

            scope.launch(Dispatchers.IO) {
                delay(delayMs)
                if (!running) return@launch
                if (clientLinks.containsKey(addr) || serverLinks.containsKey(addr)) {
                    connectingAddresses.remove(addr)
                    return@launch
                }
                try {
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

    private val gattClientCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            val addr = gatt.device.address ?: return
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                connectingAddresses.remove(addr)
                try {
                    // Start BALANCED to save battery; boosts to HIGH automatically on PTT/transfer
                    gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_BALANCED)
                    gatt.requestMtu(517)
                } catch (_: Exception) {
                    try {
                        gatt.discoverServices()
                    } catch (_: Exception) {
                    }
                }
            } else {
                cleanupClientLink(addr, gatt)
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            val addr = gatt.device.address ?: return
            clientLinks[addr]?.mtu = if (status == BluetoothGatt.GATT_SUCCESS && mtu >= 23) mtu else 23
            try {
                gatt.discoverServices()
            } catch (_: Exception) {
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            val cfg = activeConfig ?: return
            val addr = gatt.device.address ?: return
            val link = clientLinks[addr] ?: return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                cleanupClientLink(addr, gatt)
                return
            }
            val service = gatt.getService(cfg.bleServiceUuid)
            val rxChar = service?.getCharacteristic(CHAR_RX_UUID)
            val txChar = service?.getCharacteristic(CHAR_TX_UUID)
            if (rxChar == null || txChar == null) {
                cleanupClientLink(addr, gatt)
                return
            }
            link.rxChar = rxChar
            gatt.setCharacteristicNotification(txChar, true)
            val cccd = txChar.getDescriptor(CCCD_UUID)
            if (cccd != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    gatt.writeDescriptor(cccd)
                }
            } else {
                markClientReady(link)
            }
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            val addr = gatt.device.address ?: return
            val link = clientLinks[addr] ?: return
            if (status == BluetoothGatt.GATT_SUCCESS) {
                markClientReady(link)
            } else {
                cleanupClientLink(addr, gatt)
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
        link.lastActivityMs = System.currentTimeMillis()
        val peerId = PEER_PREFIX + link.address
        peerMap[peerId] = PeerInfo(
            endpointId = peerId,
            displayName = peerMap[peerId]?.displayName ?: "สมาชิก (BLE)",
            deviceId = peerMap[peerId]?.deviceId,
            connected = true,
            transport = "BLE"
        )
        emitPeers()

        link.writerJob = scope.launch(Dispatchers.IO) {
            for (chunk in link.writeQueue) {
                if (!running || !link.ready) break
                val rx = link.rxChar ?: break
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
                    withTimeoutOrNull(800L) { ack.await() }
                } else {
                    delay(20)
                }
                link.writeAck = null
            }
        }
        onPeerConnected(peerId)
    }

    private fun cleanupClientLink(addr: String, gatt: BluetoothGatt) {
        connectingAddresses.remove(addr)
        val link = clientLinks.remove(addr)
        link?.ready = false
        link?.writerJob?.cancel()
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
    }

    private val gattServerCallback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            val addr = device.address ?: return
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                serverLinks.putIfAbsent(addr, ServerLink(addr, device))
            } else {
                val sLink = serverLinks.remove(addr)
                sLink?.subscribed = false
                sLink?.notifierJob?.cancel()
                sLink?.notifyQueue?.close()
                val peerId = PEER_PREFIX + addr
                if (!clientLinks.containsKey(addr)) {
                    peerMap.remove(peerId)
                    reassembler.clearPeer(peerId)
                    emitPeers()
                }
            }
        }

        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
            val addr = device.address ?: return
            serverLinks[addr]?.mtu = mtu.coerceAtLeast(23)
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
            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, value)
            }
            if (descriptor.uuid == CCCD_UUID) {
                val addr = device.address ?: return
                val enabled = value != null && value.contentEquals(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                val sLink = serverLinks.getOrPut(addr) { ServerLink(addr, device) }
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
            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
            }
            if (characteristic.uuid == CHAR_RX_UUID && value != null) {
                val addr = device.address ?: return
                handleIncomingBleBytes(PEER_PREFIX + addr, value)
            }
        }

        override fun onNotificationSent(device: BluetoothDevice, status: Int) {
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
        val peerId = PEER_PREFIX + sLink.address
        peerMap[peerId] = PeerInfo(
            endpointId = peerId,
            displayName = peerMap[peerId]?.displayName ?: "สมาชิก (BLE)",
            deviceId = peerMap[peerId]?.deviceId,
            connected = true,
            transport = "BLE"
        )
        emitPeers()

        sLink.notifierJob = scope.launch(Dispatchers.IO) {
            for (chunk in sLink.notifyQueue) {
                if (!running || !sLink.subscribed) break
                val server = gattServer ?: break
                val tx = txCharacteristic ?: break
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
                    withTimeoutOrNull(800L) { ack.await() }
                } else {
                    delay(20)
                }
                sLink.notifyAck = null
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
        if (frame is MeshFrame.Ping) return // Keep-alive handled silently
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
                            delay(1200L)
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
        const val PEER_PREFIX = "ble:"
        private const val MAX_BLE_PEERS = 4
        private const val ZOMBIE_TIMEOUT_MS = 100_000L
        private const val MANUFACTURER_ID = 0x424C
        private val CHAR_RX_UUID = UUID.fromString("0000b101-0000-1000-8000-00805f9b34fb")
        private val CHAR_TX_UUID = UUID.fromString("0000b102-0000-1000-8000-00805f9b34fb")
        private val CCCD_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
