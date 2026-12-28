package com.baanlink.app.transport

import android.util.Log
import com.baanlink.app.crypto.NostrCrypto
import com.baanlink.app.crypto.NostrEvent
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

/**
 * Multi-relay NIP-01 Nostr client over OkHttp WebSockets.
 * Uses NIP-78 kind=30078 parameterized replaceable events keyed by ["d", messageId]
 * and grouped by ["t", familyTopicTag] so public relays store messages for offline family pickup.
 */
class NostrRelayClient(
    private val scope: CoroutineScope,
    private val onEncryptedEnvelopeReceived: (envelope: String, eventId: String) -> Unit,
    private val onEventPublishedAck: (messageId: String) -> Unit,
    private val onAnyRelayConnected: () -> Unit
) {
    private val okHttp = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val sockets = ConcurrentHashMap<String, WebSocket>()
    private val reconnectJobs = ConcurrentHashMap<String, Job>()
    private val eventIdToMessageId = ConcurrentHashMap<String, String>()
    private val statusMap = ConcurrentHashMap<String, RelayStatus>()

    private val _relayStatuses = MutableStateFlow<List<RelayStatus>>(emptyList())
    val relayStatuses: StateFlow<List<RelayStatus>> = _relayStatuses.asStateFlow()

    @Volatile
    private var activeConfig: FamilyConfig? = null

    @Volatile
    private var running = false

    val hasConnectedRelay: Boolean
        get() = statusMap.values.any { it.connected }

    fun start(config: FamilyConfig) {
        stop()
        activeConfig = config
        running = true
        statusMap.clear()
        for (url in config.relays) {
            statusMap[url] = RelayStatus(url = url, connected = false)
            connectRelay(url, config, attempt = 0)
        }
        emitStatuses()
    }

    fun stop() {
        running = false
        reconnectJobs.values.forEach { it.cancel() }
        reconnectJobs.clear()
        sockets.values.forEach {
            try {
                it.close(1000, "BaanLink stopped")
            } catch (_: Exception) {
            }
        }
        sockets.clear()
        statusMap.clear()
        emitStatuses()
    }

    /**
     * Immediately retries any currently disconnected relays (e.g., on network change or resume).
     */
    fun ensureConnected() {
        val cfg = activeConfig ?: return
        if (!running) return
        for (url in cfg.relays) {
            val st = statusMap[url]
            if (st == null || (!st.connected && sockets[url] == null)) {
                reconnectJobs[url]?.cancel()
                connectRelay(url, cfg, attempt = 0)
            }
        }
    }

    /**
     * Publishes an AES-256-GCM encrypted FamilyPacket envelope to all connected Nostr relays.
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

        eventIdToMessageId[event.id] = messageId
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
        if (!running) return
        val request = try {
            Request.Builder().url(url).build()
        } catch (e: Exception) {
            updateStatus(url, false, "URL ไม่ถูกต้อง")
            return
        }

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (!running) {
                    webSocket.close(1000, "Stopped")
                    return
                }
                sockets[url] = webSocket
                updateStatus(url, true, null)
                subscribeToFamilyTopic(webSocket, config)
                onAnyRelayConnected()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleRelayMessage(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                sockets.remove(url)
                updateStatus(url, false, t.message?.take(60) ?: "ออฟไลน์")
                scheduleReconnect(url, config, attempt + 1)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                sockets.remove(url)
                updateStatus(url, false, if (running) "ตัดการเชื่อมต่อ" else null)
                if (running) scheduleReconnect(url, config, attempt + 1)
            }
        }

        val ws = okHttp.newWebSocket(request, listener)
        sockets[url] = ws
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

    private fun handleRelayMessage(raw: String) {
        try {
            val arr = JSONArray(raw)
            if (arr.length() < 2) return
            when (arr.getString(0)) {
                "EVENT" -> {
                    if (arr.length() < 3) return
                    val eventObj = arr.getJSONObject(2)
                    val event = NostrEvent.fromJsonObject(eventObj) ?: return
                    if (event.kind != NOSTR_EVENT_KIND) return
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
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun scheduleReconnect(url: String, config: FamilyConfig, nextAttempt: Int) {
        if (!running) return
        reconnectJobs[url]?.cancel()
        val backoffMs = (5_000L * (1 shl nextAttempt.coerceAtMost(3))).coerceAtMost(30_000L)
        reconnectJobs[url] = scope.launch(Dispatchers.IO) {
            delay(backoffMs)
            if (running && activeConfig?.groupId == config.groupId) {
                connectRelay(url, config, nextAttempt)
            }
        }
    }

    private fun updateStatus(url: String, connected: Boolean, error: String?) {
        statusMap[url] = RelayStatus(url = url, connected = connected, lastError = error)
        emitStatuses()
    }

    private fun emitStatuses() {
        val ordered = activeConfig?.relays?.mapNotNull { statusMap[it] } ?: emptyList()
        _relayStatuses.value = ordered
    }

    companion object {
        private const val TAG = "NostrRelayClient"
        const val NOSTR_EVENT_KIND = 30078 // NIP-78 application-specific stored replaceable event
        private const val SUBSCRIPTION_LOOKBACK_SEC = 72L * 3600L // 72 hours
    }
}
