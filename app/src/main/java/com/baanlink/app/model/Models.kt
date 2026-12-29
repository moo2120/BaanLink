package com.baanlink.app.model

import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.UUID

enum class PacketType(val priority: Int) {
    SOS(0),
    SAFE(1),
    MEMBER_REMOVED(1),
    CLEAR_CHAT(1),
    GROUP_RENAMED(1),
    PROFILE_UPDATE(1),
    TEXT(2),
    VOICE(3),
    IMAGE(4),
    PRESENCE(5);

    val isHeavyMedia: Boolean
        get() = this == IMAGE

    companion object {
        fun fromString(value: String): PacketType =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: TEXT
    }
}

enum class DeliverySource {
    LOCAL_PENDING,
    BLE_MESH,
    GNC_MESH,
    NOSTR_RELAY,
    BOTH
}

enum class AppFontScalePreset(val label: String, val multiplier: Float) {
    NORMAL("ปกติ", 1.0f),
    LARGE("ใหญ่", 1.12f),
    EXTRA_LARGE("ใหญ่มาก", 1.24f);

    companion object {
        fun fromName(name: String?): AppFontScalePreset =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: NORMAL
    }
}

enum class AppFontFamilyPreset(val label: String) {
    SARABUN("Sarabun"),
    NOTO_SANS_THAI("Noto Sans Thai"),
    MALI("Mali"),
    KOHO("KoHo"),
    MAITREE("Maitree"),
    ITIM("Itim"),
    KANIT("Kanit"),
    BAI_JAMJUREE("Bai Jamjuree"),
    K2D("K2D");

    companion object {
        fun fromName(name: String?): AppFontFamilyPreset =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: SARABUN
    }
}

data class FamilyConfig(
    val familyName: String,
    val familyKeyBase64: String,
    val groupId: String,
    val deviceId: String,
    val nickname: String,
    val avatarIcon: String = "",
    val adminDeviceId: String,
    val adminSecretBase64: String = "",
    val adminSecretHash: String = "",
    val nostrPrivKeyHex: String,
    val relays: List<String>,
    val batterySaverMode: Boolean,
    val alwaysActiveStandby: Boolean = true,
    val darkMode: Boolean = false,
    val fontScalePreset: AppFontScalePreset = AppFontScalePreset.NORMAL,
    val fontFamilyPreset: AppFontFamilyPreset = AppFontFamilyPreset.SARABUN
) {
    val isAdmin: Boolean
        get() = adminDeviceId.isNotBlank() && adminDeviceId == deviceId

    val gncServiceId: String
        get() = "com.baanlink.v1.${groupId.take(12)}"

    val nostrTopicTag: String
        get() = "bl_${groupId.take(20)}"

    val bleServiceUuid: UUID
        get() = UUID.nameUUIDFromBytes("baanlink-ble-v1:$groupId".toByteArray(StandardCharsets.UTF_8))
}

enum class MemberOnlineStatus {
    NEARBY,
    INTERNET,
    OFFLINE
}

data class FamilyMember(
    val deviceId: String,
    val nickname: String,
    val lastSeenMs: Long,
    val avatarIcon: String = "",
    val isNearbyOnline: Boolean = false,
    val isInternetOnline: Boolean = false,
    val transportLabel: String? = null
) {
    val onlineStatus: MemberOnlineStatus
        get() = when {
            isNearbyOnline -> MemberOnlineStatus.NEARBY
            isInternetOnline -> MemberOnlineStatus.INTERNET
            else -> MemberOnlineStatus.OFFLINE
        }

    val isOnlineAny: Boolean
        get() = isNearbyOnline || isInternetOnline
}

data class FamilyPacket(
    val messageId: String,
    val groupId: String,
    val senderId: String,
    val senderName: String,
    val senderIcon: String? = null,
    val adminSecretHash: String? = null,
    val targetId: String? = null,
    val targetName: String? = null,
    val type: PacketType,
    val text: String? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    val batteryPct: Int? = null,
    val mediaBase64: String? = null,
    val mediaMime: String? = null,
    val durationSec: Int? = null,
    val timestampMs: Long = System.currentTimeMillis(),
    val ttl: Int = DEFAULT_TTL
) {
    val isDirectMessage: Boolean
        get() = !targetId.isNullOrBlank() &&
            type != PacketType.MEMBER_REMOVED &&
            type != PacketType.CLEAR_CHAT &&
            type != PacketType.GROUP_RENAMED &&
            type != PacketType.PROFILE_UPDATE

    fun toJson(): String {
        val obj = JSONObject()
        obj.put("id", messageId)
        obj.put("gid", groupId)
        obj.put("sid", senderId)
        obj.put("sn", senderName)
        senderIcon?.let { obj.put("si", it) }
        adminSecretHash?.let { obj.put("ah", it) }
        targetId?.let { obj.put("tid", it) }
        targetName?.let { obj.put("tn", it) }
        obj.put("ty", type.name)
        text?.let { obj.put("tx", it) }
        lat?.let { obj.put("lat", it) }
        lng?.let { obj.put("lng", it) }
        batteryPct?.let { obj.put("bat", it) }
        mediaBase64?.let { obj.put("mb", it) }
        mediaMime?.let { obj.put("mm", it) }
        durationSec?.let { obj.put("dur", it) }
        obj.put("ts", timestampMs)
        obj.put("ttl", ttl)
        return obj.toString()
    }

    companion object {
        const val DEFAULT_TTL = 7

        fun fromJson(json: String): FamilyPacket {
            val obj = JSONObject(json)
            return FamilyPacket(
                messageId = obj.getString("id"),
                groupId = obj.getString("gid"),
                senderId = obj.getString("sid"),
                senderName = obj.optString("sn", "สมาชิก"),
                senderIcon = if (obj.has("si") && !obj.isNull("si")) obj.getString("si") else null,
                adminSecretHash = if (obj.has("ah") && !obj.isNull("ah")) obj.getString("ah") else null,
                targetId = if (obj.has("tid") && !obj.isNull("tid")) obj.getString("tid") else null,
                targetName = if (obj.has("tn") && !obj.isNull("tn")) obj.getString("tn") else null,
                type = PacketType.fromString(obj.optString("ty", "TEXT")),
                text = if (obj.has("tx") && !obj.isNull("tx")) obj.getString("tx") else null,
                lat = if (obj.has("lat") && !obj.isNull("lat")) obj.getDouble("lat") else null,
                lng = if (obj.has("lng") && !obj.isNull("lng")) obj.getDouble("lng") else null,
                batteryPct = if (obj.has("bat") && !obj.isNull("bat")) obj.getInt("bat") else null,
                mediaBase64 = if (obj.has("mb") && !obj.isNull("mb")) obj.getString("mb") else null,
                mediaMime = if (obj.has("mm") && !obj.isNull("mm")) obj.getString("mm") else null,
                durationSec = if (obj.has("dur") && !obj.isNull("dur")) obj.getInt("dur") else null,
                timestampMs = obj.optLong("ts", System.currentTimeMillis()),
                ttl = obj.optInt("ttl", DEFAULT_TTL)
            )
        }
    }
}

data class PttAudioPacket(
    val sessionId: String,
    val seq: Int,
    val senderId: String,
    val senderName: String,
    val targetId: String? = null,
    val adpcmBase64: String,
    val isEnd: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
) {
    fun toJson(): String {
        val obj = JSONObject()
        obj.put("s", sessionId)
        obj.put("q", seq)
        obj.put("sid", senderId)
        obj.put("sn", senderName)
        targetId?.let { obj.put("tid", it) }
        obj.put("a", adpcmBase64)
        obj.put("e", isEnd)
        obj.put("ts", timestampMs)
        return obj.toString()
    }

    companion object {
        fun fromJson(json: String): PttAudioPacket? {
            return try {
                val obj = JSONObject(json)
                PttAudioPacket(
                    sessionId = obj.getString("s"),
                    seq = obj.getInt("q"),
                    senderId = obj.getString("sid"),
                    senderName = obj.optString("sn", "สมาชิก"),
                    targetId = if (obj.has("tid") && !obj.isNull("tid")) obj.getString("tid") else null,
                    adpcmBase64 = obj.optString("a", ""),
                    isEnd = obj.optBoolean("e", false),
                    timestampMs = obj.optLong("ts", System.currentTimeMillis())
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

data class StoredMessage(
    val packet: FamilyPacket,
    val encryptedEnvelope: String,
    val isMine: Boolean,
    val syncedViaGnc: Boolean,
    val syncedViaNostr: Boolean,
    val receivedAtMs: Long,
    val syncedViaBle: Boolean = false
) {
    val deliverySource: DeliverySource
        get() = when {
            (syncedViaGnc || syncedViaBle) && syncedViaNostr -> DeliverySource.BOTH
            syncedViaNostr -> DeliverySource.NOSTR_RELAY
            syncedViaGnc -> DeliverySource.GNC_MESH
            syncedViaBle -> DeliverySource.BLE_MESH
            else -> DeliverySource.LOCAL_PENDING
        }
}

data class PeerInfo(
    val endpointId: String,
    val displayName: String,
    val deviceId: String? = null,
    val connected: Boolean,
    val transport: String = "BLE",
    val lastSeenMs: Long = System.currentTimeMillis()
)

data class RelayStatus(
    val url: String,
    val connected: Boolean,
    val lastError: String? = null,
    val isStandby: Boolean = false
)

data class RadioHealth(
    val bluetoothOn: Boolean,
    val wifiOn: Boolean,
    val locationOn: Boolean,
    val batteryUnrestricted: Boolean,
    val isBackgroundPowerMode: Boolean,
    val gncStatus: String,
    val bleStatus: String,
    val alwaysActiveStandby: Boolean = true,
    val wasUnexpectedlyKilled: Boolean = false,
    val oemBrandName: String = "",
    val needsOemBackgroundSetup: Boolean = false
)

data class AppUpdateInfo(
    val versionName: String,
    val tagName: String,
    val apkDownloadUrl: String,
    val releaseNotes: String,
    val apkSizeBytes: Long
)

data class InventoryItem(
    val messageId: String,
    val type: PacketType
) {
    fun encode(): String = "$messageId|${type.name}"

    companion object {
        fun decode(raw: String): InventoryItem {
            val idx = raw.lastIndexOf('|')
            return if (idx > 0) {
                InventoryItem(
                    messageId = raw.substring(0, idx),
                    type = PacketType.fromString(raw.substring(idx + 1))
                )
            } else {
                InventoryItem(messageId = raw, type = PacketType.TEXT)
            }
        }
    }
}

sealed class MeshFrame {
    data class Hello(
        val deviceId: String,
        val nickname: String,
        val avatarIcon: String = "",
        val adminSecretHash: String = ""
    ) : MeshFrame()
    data class Ping(val ts: Long = System.currentTimeMillis()) : MeshFrame()
    data class Inventory(val items: List<InventoryItem>) : MeshFrame()
    data class Request(val messageIds: List<String>) : MeshFrame()
    data class EncryptedPacket(val messageId: String, val envelope: String, val ttl: Int) : MeshFrame()
    data class EncryptedPtt(val envelope: String) : MeshFrame()

    fun toJson(): String {
        val obj = JSONObject()
        when (this) {
            is Hello -> {
                obj.put("f", "HELLO")
                obj.put("did", deviceId)
                obj.put("n", nickname)
                if (avatarIcon.isNotBlank()) obj.put("ic", avatarIcon)
                if (adminSecretHash.isNotBlank()) obj.put("ah", adminSecretHash)
            }
            is Ping -> {
                obj.put("f", "PING")
                obj.put("ts", ts)
            }
            is Inventory -> {
                obj.put("f", "INV")
                obj.put("ids", JSONArray(items.map { it.encode() }))
            }
            is Request -> {
                obj.put("f", "REQ")
                obj.put("ids", JSONArray(messageIds))
            }
            is EncryptedPacket -> {
                obj.put("f", "PKT")
                obj.put("id", messageId)
                obj.put("env", envelope)
                obj.put("ttl", ttl)
            }
            is EncryptedPtt -> {
                obj.put("f", "PTT")
                obj.put("env", envelope)
            }
        }
        return obj.toString()
    }

    companion object {
        fun fromJson(raw: String): MeshFrame? {
            return try {
                val obj = JSONObject(raw)
                when (obj.optString("f")) {
                    "HELLO" -> Hello(
                        deviceId = obj.getString("did"),
                        nickname = obj.optString("n", "สมาชิก"),
                        avatarIcon = obj.optString("ic", ""),
                        adminSecretHash = obj.optString("ah", "")
                    )
                    "PING" -> Ping(ts = obj.optLong("ts", System.currentTimeMillis()))
                    "INV" -> {
                        val arr = obj.optJSONArray("ids") ?: JSONArray()
                        Inventory(List(arr.length()) { InventoryItem.decode(arr.getString(it)) })
                    }
                    "REQ" -> {
                        val arr = obj.optJSONArray("ids") ?: JSONArray()
                        Request(List(arr.length()) { arr.getString(it) })
                    }
                    "PKT" -> EncryptedPacket(
                        messageId = obj.getString("id"),
                        envelope = obj.getString("env"),
                        ttl = obj.optInt("ttl", FamilyPacket.DEFAULT_TTL)
                    )
                    "PTT" -> EncryptedPtt(
                        envelope = obj.getString("env")
                    )
                    else -> null
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}
