package com.baanlink.app.transport

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import com.baanlink.app.crypto.NostrCrypto
import com.baanlink.app.crypto.NostrEvent
import com.baanlink.app.data.FamilyPrefs
import com.baanlink.app.model.FamilyConfig
import com.baanlink.app.model.RelayStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Multi-relay NIP-01 Nostr client over OkHttp WebSockets with Battery-Lean Standby Failover:
 * - Maintains at most [MAX_ACTIVE_RELAYS] (3) live WebSocket connections simultaneously.
 * - Keeps verified [FamilyPrefs.BACKUP_RELAYS] in zero-battery STANDBY (0 sockets, 0 pings).
 * - Automatically promotes the next deterministic standby relay ONLY when an active relay fails
 *   repeatedly while internet is online (so all family phones converge on the exact same backup relay).
 * - Zero reconnect wakeups in Airplane Mode / offline via ConnectivityManager.NetworkCallback.
 */
class NostrRelayClient(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onEncryptedEnvelopeReceived: (envelope: String, eventId: String) -> Unit,
    private val onEventPublishedAck: (messageId: String) -> Unit,
    private val onAnyRelayConnected: () -> Unit,
    private val isMessageAlreadyKnown: (messageId: String) -> Boolean = { false },
    baseHttpClient: OkHttpClient? = null
) {
    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    // 80s ping sits safely below 90s+ CGNAT/router TCP timeouts while cutting idle radio wakeups by ~31%
    private val okHttp = (baseHttpClient?.newBuilder() ?: OkHttpClient.Builder())
        .pingInterval(80, TimeUnit.SECONDS)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val poolLock = Any()
    private val seenEventLock = Any()
    private val seenEventIds = object : LinkedHashMap<String, Boolean>(MAX_SEEN_EVENT_IDS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean =
            size > MAX_SEEN_EVENT_IDS
    }
    private val sockets = ConcurrentHashMap<String, WebSocket>()
    private val reconnectJobs = ConcurrentHashMap<String, Job>()
    private val eventIdToMessageId = ConcurrentHashMap<String, String>()
    private val statusMap = ConcurrentHashMap<String, RelayStatus>()
    private val activeUrls = ConcurrentHashMap.newKeySet<String>()
    private val failureCounts = ConcurrentHashMap<String, Int>()
    private val cooldownUntilMs = ConcurrentHashMap<String, Long>()
    private val hasNetwork = AtomicBoolean(true)
    private var networkCallbackRegistered = false

    @Volatile
    private var relayPool: List<String> = emptyList()

    private val _relayStatuses = MutableStateFlow<List<RelayStatus>>(emptyList())
    val relayStatuses: StateFlow<List<RelayStatus>> = _relayStatuses.asStateFlow()

    @Volatile
    private var activeConfig: FamilyConfig? = null

    @Volatile
    private var running = false

    val hasConnectedRelay: Boolean
        get() = statusMap.values.any { it.connected }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            hasNetwork.set(true)
            if (running) ensureConnected()
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            val online = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val prev = hasNetwork.getAndSet(online)
            if (online && !prev && running) {
                ensureConnected()
            }
        }

        override fun onLost(network: Network) {
            val stillOnline = checkNetworkAvailable()
            hasNetwork.set(stillOnline)
            if (!stillOnline) {
                // Stop retry timers immediately in Airplane Mode / offline to save battery
                reconnectJobs.values.forEach { it.cancel() }
                reconnectJobs.clear()
            }
        }
    }

    private fun checkNetworkAvailable(): Boolean {
        return try {
            val cm = connectivityManager ?: return true
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    private fun registerNetworkCallback() {
        if (networkCallbackRegistered) return
        try {
            connectivityManager?.registerDefaultNetworkCallback(networkCallback)
            networkCallbackRegistered = true
        } catch (_: Exception) {
        }
    }

    private fun unregisterNetworkCallback() {
        if (!networkCallbackRegistered) return
        try {
            connectivityManager?.unregisterNetworkCallback(networkCallback)
        } catch (_: Exception) {
        }
        networkCallbackRegistered = false
    }

    fun start(config: FamilyConfig) {
        stop()
        activeConfig = config
        running = true
        hasNetwork.set(checkNetworkAvailable())
        registerNetworkCallback()

        val orderedPool = (config.relays + FamilyPrefs.BACKUP_RELAYS).distinct()
        relayPool = orderedPool
        eventIdToMessageId.clear()
        synchronized(seenEventLock) {
            seenEventIds.clear()
        }
        statusMap.clear()
        activeUrls.clear()
        failureCounts.clear()
        cooldownUntilMs.clear()

        val online = hasNetwork.get()
        val initialActiveCount = minOf(MAX_ACTIVE_RELAYS, orderedPool.size)
        orderedPool.forEachIndexed { idx, url ->
            if (idx < initialActiveCount) {
                activeUrls.add(url)
                statusMap[url] = RelayStatus(
                    url = url,
                    connected = false,
                    lastError = if (online) null else "ออฟไลน์ (รอเน็ต)",
                    isStandby = false
                )
                if (online) {
                    connectRelay(url, config, attempt = 0)
                }
            } else {
                statusMap[url] = RelayStatus(
                    url = url,
                    connected = false,
                    lastError = "สำรอง (ประหยัดแบต)",
                    isStandby = true
                )
            }
        }
        emitStatuses()
    }

    fun stop() {
        running = false
        unregisterNetworkCallback()
        reconnectJobs.values.forEach { it.cancel() }
        reconnectJobs.clear()
        sockets.values.forEach {
            try {
                it.close(1000, "BaanLink stopped")
            } catch (_: Exception) {
            }
        }
        sockets.clear()
        activeUrls.clear()
        failureCounts.clear()
        cooldownUntilMs.clear()
        eventIdToMessageId.clear()
        synchronized(seenEventLock) {
            seenEventIds.clear()
        }
        statusMap.clear()
        emitStatuses()
    }

    /**
     * Immediately retries disconnected active relays (or promotes standby relays) when internet is available.
     */
    fun ensureConnected() {
        val cfg = activeConfig ?: return
        if (!running) return
        val online = checkNetworkAvailable()
        hasNetwork.set(online)
        if (!online) return

        synchronized(poolLock) {
            // Re-fill up to MAX_ACTIVE_RELAYS if slots are open
            if (activeUrls.size < MAX_ACTIVE_RELAYS) {
                promoteNextStandbyLocked(cfg)
            }
            for (url in activeUrls.toList()) {
                val st = statusMap[url]
                if (st == null || (!st.connected && sockets[url] == null)) {
                    reconnectJobs[url]?.cancel()
                    connectRelay(url, cfg, attempt = 0)
                }
            }
        }
    }

    /**
     * Publishes an AES-256-GCM encrypted FamilyPacket or PTT burst envelope to all connected Nostr relays.
     * Returns true if queued to at least one connected relay.
     */
    fun publishEncryptedEnvelope(messageId: String, encryptedEnvelope: String): Boolean {
        val cfg = activeConfig ?: return false
        if (!hasConnectedRelay) return false

        val tags = listOf(
            listOf("d", messageId),
            listOf("t", cfg.nostrTopicTag)
        )
        val event = try {
            NostrCrypto.createSignedEvent(
                privKeyHex = cfg.nostrPrivKeyHex,
                kind = NOSTR_EVENT_KIND,
                tags = tags,
                content = encryptedEnvelope
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed signing Nostr event", e)
            return false
        }

        // Pre-mark our own event ID so echoing it back from 3 relays costs 0 Schnorr verifications
        markEventIdSeenIfNew(event.id)
        if (!messageId.startsWith("presence_") && !messageId.startsWith("ptt_burst_")) {
            if (eventIdToMessageId.size > MAX_PENDING_ACKS) {
                eventIdToMessageId.clear()
            }
            eventIdToMessageId[event.id] = messageId
        }
        val frame = JSONArray().apply {
            put("EVENT")
            put(event.toJsonObject())
        }.toString()

        var sentCount = 0
        for ((url, ws) in sockets) {
            if (statusMap[url]?.connected == true) {
                if (ws.send(frame)) sentCount++
            }
        }
        return sentCount > 0
    }

    private fun connectRelay(url: String, config: FamilyConfig, attempt: Int) {
        if (!running || !activeUrls.contains(url)) return
        val request = try {
            Request.Builder().url(url).build()
        } catch (e: Exception) {
            updateStatus(url, connected = false, error = "URL ไม่ถูกต้อง", isStandby = false)
            return
        }

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (!running || !activeUrls.contains(url)) {
                    webSocket.close(1000, "Stopped")
                    return
                }
                sockets[url] = webSocket
                failureCounts[url] = 0
                cooldownUntilMs.remove(url)
                updateStatus(url, connected = true, error = null, isStandby = false)
                subscribeToFamilyTopic(webSocket, config)
                onAnyRelayConnected()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleRelayMessage(url, config, webSocket, text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                sockets.remove(url, webSocket)
                handleActiveRelayDisconnect(url, config, attempt, t.message?.take(50) ?: "ออฟไลน์")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                sockets.remove(url, webSocket)
                if (running) {
                    handleActiveRelayDisconnect(url, config, attempt, "ตัดการเชื่อมต่อ")
                }
            }
        }

        val ws = okHttp.newWebSocket(request, listener)
        sockets[url] = ws
    }

    private fun handleActiveRelayDisconnect(
        url: String,
        config: FamilyConfig,
        attempt: Int,
        reason: String
    ) {
        if (!running || !activeUrls.contains(url)) return
        if (!checkNetworkAvailable()) {
            hasNetwork.set(false)
            updateStatus(url, connected = false, error = "ออฟไลน์ (รอเน็ต)", isStandby = false)
            return
        }

        val failures = (failureCounts[url] ?: 0) + 1
        failureCounts[url] = failures

        // After 2 consecutive failures while internet IS online, demote this relay to cooldown
        // and promote the next healthy standby backup relay (keeping <= 3 active WebSockets!)
        if (failures >= FAILURES_BEFORE_FAILOVER) {
            val promoted = synchronized(poolLock) {
                val candidate = findNextHealthyStandbyLocked()
                if (candidate != null) {
                    activeUrls.remove(url)
                    reconnectJobs.remove(url)?.cancel()
                    cooldownUntilMs[url] = System.currentTimeMillis() + RELAY_COOLDOWN_MS
                    updateStatus(url, connected = false, error = "พักชั่วคราว (สลับไปสำรองแล้ว)", isStandby = true)

                    activeUrls.add(candidate)
                    failureCounts[candidate] = 0
                    updateStatus(candidate, connected = false, error = "กำลังเชื่อมต่อ (สำรอง)...", isStandby = false)
                    Log.i(TAG, "Relay failover: demoted $url -> promoted backup $candidate")
                    connectRelay(candidate, config, attempt = 0)
                    true
                } else {
                    false
                }
            }
            if (promoted) return
        }

        updateStatus(url, connected = false, error = reason, isStandby = false)
        scheduleReconnect(url, config, attempt + 1)
    }

    private fun promoteNextStandbyLocked(config: FamilyConfig) {
        while (activeUrls.size < MAX_ACTIVE_RELAYS) {
            val next = findNextHealthyStandbyLocked() ?: break
            activeUrls.add(next)
            failureCounts[next] = 0
            updateStatus(next, connected = false, error = null, isStandby = false)
            connectRelay(next, config, attempt = 0)
        }
    }

    private fun findNextHealthyStandbyLocked(): String? {
        val now = System.currentTimeMillis()
        // First pass: prefer standby relays NOT in cooldown
        val fresh = relayPool.firstOrNull { url ->
            !activeUrls.contains(url) && (cooldownUntilMs[url] ?: 0L) <= now
        }
        if (fresh != null) return fresh
        // Second pass: if all backups are in cooldown, pick the one whose cooldown expires earliest
        return relayPool
            .filter { !activeUrls.contains(it) }
            .minByOrNull { cooldownUntilMs[it] ?: 0L }
    }

    private fun subscribeToFamilyTopic(webSocket: WebSocket, config: FamilyConfig) {
        val sinceSec = (System.currentTimeMillis() / 1000L) - SUBSCRIPTION_LOOKBACK_SEC
        val filter = JSONObject().apply {
            put("kinds", JSONArray(listOf(NOSTR_EVENT_KIND)))
            put("#t", JSONArray(listOf(config.nostrTopicTag)))
            put("since", sinceSec)
            put("limit", 150)
        }
        val req = JSONArray().apply {
            put("REQ")
            put("bl_sub_${config.groupId.take(8)}")
            put(filter)
        }.toString()
        webSocket.send(req)
    }

    private fun markEventIdSeenIfNew(eventId: String): Boolean {
        if (eventId.isBlank()) return false
        synchronized(seenEventLock) {
            if (seenEventIds.containsKey(eventId)) return false
            seenEventIds[eventId] = true
            return true
        }
    }

    private fun demoteIncompatibleRelay(url: String, config: FamilyConfig, webSocket: WebSocket, reason: String) {
        if (!running || !activeUrls.contains(url)) return
        sockets.remove(url, webSocket)
        try {
            webSocket.close(1000, "Incompatible relay policy")
        } catch (_: Exception) {
        }
        val promoted = synchronized(poolLock) {
            if (!activeUrls.contains(url)) return@synchronized false
            activeUrls.remove(url)
            reconnectJobs.remove(url)?.cancel()
            cooldownUntilMs[url] = System.currentTimeMillis() + INCOMPATIBLE_RELAY_COOLDOWN_MS
            updateStatus(url, connected = false, error = reason, isStandby = true)

            val candidate = findNextHealthyStandbyLocked()
            if (candidate != null) {
                activeUrls.add(candidate)
                failureCounts[candidate] = 0
                updateStatus(candidate, connected = false, error = "กำลังเชื่อมต่อ (สำรอง)...", isStandby = false)
                Log.i(TAG, "Relay policy failover: demoted $url ($reason) -> promoted backup $candidate")
                connectRelay(candidate, config, attempt = 0)
                true
            } else {
                false
            }
        }
        if (!promoted) {
            updateStatus(url, connected = false, error = reason, isStandby = true)
        }
    }

    private fun handleRelayMessage(url: String, config: FamilyConfig, webSocket: WebSocket, raw: String) {
        try {
            val arr = JSONArray(raw)
            if (arr.length() < 2) return
            when (arr.getString(0)) {
                "EVENT" -> {
                    if (arr.length() < 3) return
                    val eventObj = arr.getJSONObject(2)
                    val eventId = eventObj.optString("id", "")
                    // O(1) dedup across our 3 relays BEFORE running expensive Schnorr signature verification
                    if (!markEventIdSeenIfNew(eventId)) return
                    val content = eventObj.optString("content", "")
                    if (!content.startsWith("BL1:") && !content.startsWith("BLP1:")) return
                    val event = NostrEvent.fromJsonObject(eventObj) ?: return
                    if (event.kind != NOSTR_EVENT_KIND) return
                    val dTag = event.tags.firstOrNull { it.size >= 2 && it[0] == "d" }?.get(1)
                    if (dTag != null &&
                        !dTag.startsWith("presence_") &&
                        !dTag.startsWith("ptt_burst_") &&
                        isMessageAlreadyKnown(dTag)
                    ) {
                        return
                    }
                    if (!NostrCrypto.verifyEvent(event)) return
                    onEncryptedEnvelopeReceived(event.content, event.id)
                }
                "OK" -> {
                    if (arr.length() >= 3) {
                        val eventId = arr.getString(1)
                        val accepted = arr.getBoolean(2)
                        if (accepted) {
                            val msgId = eventIdToMessageId.remove(eventId)
                            if (msgId != null) {
                                onEventPublishedAck(msgId)
                            }
                        } else {
                            val msg = if (arr.length() >= 4) arr.optString(3, "") else ""
                            if (msg.contains("auth-required", ignoreCase = true) ||
                                msg.contains("restricted", ignoreCase = true)
                            ) {
                                demoteIncompatibleRelay(url, config, webSocket, "ต้องยืนยันตัวตน (สลับสำรองแล้ว)")
                            }
                        }
                    }
                }
                "AUTH" -> {
                    demoteIncompatibleRelay(url, config, webSocket, "ต้องยืนยันตัวตน (สลับสำรองแล้ว)")
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun scheduleReconnect(url: String, config: FamilyConfig, nextAttempt: Int) {
        if (!running || !activeUrls.contains(url)) return
        if (!checkNetworkAvailable()) {
            hasNetwork.set(false)
            updateStatus(url, connected = false, error = "ออฟไลน์ (รอเน็ต)", isStandby = false)
            return
        }
        reconnectJobs[url]?.cancel()
        val backoffMs = (5_000L * (1 shl nextAttempt.coerceAtMost(3))).coerceAtMost(45_000L)
        reconnectJobs[url] = scope.launch(Dispatchers.IO) {
            delay(backoffMs)
            if (running && hasNetwork.get() && activeUrls.contains(url) && activeConfig?.groupId == config.groupId) {
                connectRelay(url, config, nextAttempt)
            }
        }
    }

    private fun updateStatus(url: String, connected: Boolean, error: String?, isStandby: Boolean) {
        statusMap[url] = RelayStatus(
            url = url,
            connected = connected,
            lastError = error,
            isStandby = isStandby
        )
        emitStatuses()
    }

    private fun emitStatuses() {
        val ordered = relayPool.mapNotNull { statusMap[it] }
        _relayStatuses.value = ordered
    }

    companion object {
        private const val TAG = "NostrRelayClient"
        const val NOSTR_EVENT_KIND = 30078 // NIP-78 application-specific stored replaceable event
        const val MAX_ACTIVE_RELAYS = 3
        private const val FAILURES_BEFORE_FAILOVER = 2
        private const val RELAY_COOLDOWN_MS = 10L * 60_000L // 10 min before retrying a failed relay
        private const val INCOMPATIBLE_RELAY_COOLDOWN_MS = 60L * 60_000L // 60 min for NIP-42 AUTH relays
        private const val SUBSCRIPTION_LOOKBACK_SEC = 72L * 3600L // 72 hours
        private const val MAX_SEEN_EVENT_IDS = 4096
        private const val MAX_PENDING_ACKS = 500
    }
}
