package com.baanlink.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.baanlink.app.model.FamilyMember
import com.baanlink.app.model.FamilyPacket
import com.baanlink.app.model.InventoryItem
import com.baanlink.app.model.PacketType
import com.baanlink.app.model.StoredMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Offline-first SQLite message, family member (with custom avatar icons), revoked-member & clear-chat store (DB v5).
 */
class MessageDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    private val lock = Any()
    private val _messagesFlow = MutableStateFlow<List<StoredMessage>>(emptyList())
    val messagesFlow: StateFlow<List<StoredMessage>> = _messagesFlow.asStateFlow()

    private val _membersFlow = MutableStateFlow<List<FamilyMember>>(emptyList())
    val membersFlow: StateFlow<List<FamilyMember>> = _membersFlow.asStateFlow()

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_MESSAGES (
                message_id TEXT PRIMARY KEY,
                group_id TEXT NOT NULL,
                packet_json TEXT NOT NULL,
                encrypted_envelope TEXT NOT NULL,
                priority INTEGER NOT NULL,
                is_mine INTEGER NOT NULL,
                synced_gnc INTEGER NOT NULL DEFAULT 0,
                synced_ble INTEGER NOT NULL DEFAULT 0,
                synced_nostr INTEGER NOT NULL DEFAULT 0,
                timestamp_ms INTEGER NOT NULL,
                received_at_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_msg_group_ts ON $TABLE_MESSAGES(group_id, timestamp_ms)")

        db.execSQL(
            """
            CREATE TABLE $TABLE_MEMBERS (
                device_id TEXT NOT NULL,
                group_id TEXT NOT NULL,
                nickname TEXT NOT NULL,
                last_seen_ms INTEGER NOT NULL,
                avatar_icon TEXT NOT NULL DEFAULT '',
                PRIMARY KEY (device_id, group_id)
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE $TABLE_REVOKED (
                device_id TEXT NOT NULL,
                group_id TEXT NOT NULL,
                revoked_at_ms INTEGER NOT NULL,
                PRIMARY KEY (device_id, group_id)
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE $TABLE_CLEAR_WATERMARKS (
                group_id TEXT PRIMARY KEY,
                cutoff_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            try {
                db.execSQL("ALTER TABLE $TABLE_MESSAGES ADD COLUMN synced_ble INTEGER NOT NULL DEFAULT 0")
            } catch (_: Exception) {
            }
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TABLE_MEMBERS (
                    device_id TEXT NOT NULL,
                    group_id TEXT NOT NULL,
                    nickname TEXT NOT NULL,
                    last_seen_ms INTEGER NOT NULL,
                    PRIMARY KEY (device_id, group_id)
                )
                """.trimIndent()
            )
        }
        if (oldVersion < 3) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TABLE_REVOKED (
                    device_id TEXT NOT NULL,
                    group_id TEXT NOT NULL,
                    revoked_at_ms INTEGER NOT NULL,
                    PRIMARY KEY (device_id, group_id)
                )
                """.trimIndent()
            )
        }
        if (oldVersion < 4) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TABLE_CLEAR_WATERMARKS (
                    group_id TEXT PRIMARY KEY,
                    cutoff_ms INTEGER NOT NULL
                )
                """.trimIndent()
            )
        }
        if (oldVersion < 5) {
            try {
                db.execSQL("ALTER TABLE $TABLE_MEMBERS ADD COLUMN avatar_icon TEXT NOT NULL DEFAULT ''")
            } catch (_: Exception) {
            }
        }
    }

    fun refresh(groupId: String) {
        synchronized(lock) {
            _messagesFlow.value = queryMessagesForGroup(groupId)
            _membersFlow.value = queryMembersForGroup(groupId)
        }
    }

    fun isMemberRevoked(groupId: String, deviceId: String): Boolean {
        if (deviceId.isBlank()) return false
        synchronized(lock) {
            readableDatabase.query(
                TABLE_REVOKED,
                arrayOf("device_id"),
                "group_id = ? AND device_id = ?",
                arrayOf(groupId, deviceId),
                null, null, null
            ).use { return it.moveToFirst() }
        }
    }

    /**
     * Revokes a member: deletes them from active member directory and blocks new messages,
     * while preserving old chat history for family safety reference.
     */
    fun revokeMember(groupId: String, deviceId: String) {
        if (deviceId.isBlank()) return
        synchronized(lock) {
            val cv = ContentValues().apply {
                put("device_id", deviceId)
                put("group_id", groupId)
                put("revoked_at_ms", System.currentTimeMillis())
            }
            writableDatabase.insertWithOnConflict(TABLE_REVOKED, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            writableDatabase.delete(TABLE_MEMBERS, "group_id = ? AND device_id = ?", arrayOf(groupId, deviceId))
            _membersFlow.value = queryMembersForGroup(groupId)
        }
    }

    fun upsertMember(
        groupId: String,
        deviceId: String,
        nickname: String,
        avatarIcon: String? = null
    ) {
        if (deviceId.isBlank()) return
        synchronized(lock) {
            if (isMemberRevoked(groupId, deviceId)) return
            val effectiveIcon = avatarIcon ?: queryMemberIconLocked(groupId, deviceId)
            val cv = ContentValues().apply {
                put("device_id", deviceId)
                put("group_id", groupId)
                put("nickname", nickname.ifBlank { "สมาชิก" })
                put("last_seen_ms", System.currentTimeMillis())
                put("avatar_icon", effectiveIcon)
            }
            writableDatabase.insertWithOnConflict(TABLE_MEMBERS, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            _membersFlow.value = queryMembersForGroup(groupId)
        }
    }

    private fun queryMemberIconLocked(groupId: String, deviceId: String): String {
        readableDatabase.query(
            TABLE_MEMBERS,
            arrayOf("avatar_icon"),
            "group_id = ? AND device_id = ?",
            arrayOf(groupId, deviceId),
            null, null, null
        ).use { c ->
            return if (c.moveToFirst()) c.getString(0).orEmpty() else ""
        }
    }

    fun upsertMessage(
        packet: FamilyPacket,
        encryptedEnvelope: String,
        isMine: Boolean,
        syncedGnc: Boolean,
        syncedBle: Boolean,
        syncedNostr: Boolean
    ): Boolean {
        synchronized(lock) {
            if (!isMine && isMemberRevoked(packet.groupId, packet.senderId)) {
                return false
            }

            if (!isMine && packet.senderId.isNotBlank() &&
                packet.type != PacketType.MEMBER_REMOVED &&
                packet.type != PacketType.CLEAR_CHAT &&
                packet.type != PacketType.GROUP_RENAMED
            ) {
                val effectiveIcon = packet.senderIcon ?: queryMemberIconLocked(packet.groupId, packet.senderId)
                val mcv = ContentValues().apply {
                    put("device_id", packet.senderId)
                    put("group_id", packet.groupId)
                    put("nickname", packet.senderName.ifBlank { "สมาชิก" })
                    put("last_seen_ms", System.currentTimeMillis())
                    put("avatar_icon", effectiveIcon)
                }
                writableDatabase.insertWithOnConflict(TABLE_MEMBERS, null, mcv, SQLiteDatabase.CONFLICT_REPLACE)
                _membersFlow.value = queryMembersForGroup(packet.groupId)
            }

            if (packet.type == PacketType.PRESENCE) {
                return false
            }

            // Prevent deleted pre-clear messages from ever resurrecting via Nostr/BLE/GNC sync
            val isControlPacket = packet.type == PacketType.MEMBER_REMOVED ||
                packet.type == PacketType.CLEAR_CHAT ||
                packet.type == PacketType.GROUP_RENAMED ||
                packet.type == PacketType.PROFILE_UPDATE
            if (!isControlPacket) {
                val cutoffMs = getClearCutoffLocked(packet.groupId)
                if (cutoffMs > 0L && packet.timestampMs <= cutoffMs) {
                    return false
                }
            }

            val db = writableDatabase
            val existing = db.query(
                TABLE_MESSAGES,
                arrayOf("synced_gnc", "synced_ble", "synced_nostr"),
                "message_id = ?",
                arrayOf(packet.messageId),
                null, null, null
            ).use { cursor ->
                if (cursor.moveToFirst()) {
                    Triple(cursor.getInt(0) == 1, cursor.getInt(1) == 1, cursor.getInt(2) == 1)
                } else null
            }

            if (existing != null) {
                val mergedGnc = existing.first || syncedGnc
                val mergedBle = existing.second || syncedBle
                val mergedNostr = existing.third || syncedNostr
                if (mergedGnc != existing.first || mergedBle != existing.second || mergedNostr != existing.third) {
                    val cv = ContentValues().apply {
                        put("synced_gnc", if (mergedGnc) 1 else 0)
                        put("synced_ble", if (mergedBle) 1 else 0)
                        put("synced_nostr", if (mergedNostr) 1 else 0)
                    }
                    db.update(TABLE_MESSAGES, cv, "message_id = ?", arrayOf(packet.messageId))
                    _messagesFlow.value = queryMessagesForGroup(packet.groupId)
                }
                return false
            }

            val cv = ContentValues().apply {
                put("message_id", packet.messageId)
                put("group_id", packet.groupId)
                put("packet_json", packet.toJson())
                put("encrypted_envelope", encryptedEnvelope)
                put("priority", packet.type.priority)
                put("is_mine", if (isMine) 1 else 0)
                put("synced_gnc", if (syncedGnc) 1 else 0)
                put("synced_ble", if (syncedBle) 1 else 0)
                put("synced_nostr", if (syncedNostr) 1 else 0)
                put("timestamp_ms", packet.timestampMs)
                put("received_at_ms", System.currentTimeMillis())
            }
            db.insertWithOnConflict(TABLE_MESSAGES, null, cv, SQLiteDatabase.CONFLICT_IGNORE)
            pruneOldMessages(db, packet.groupId)
            _messagesFlow.value = queryMessagesForGroup(packet.groupId)
            return true
        }
    }

    fun markSyncedViaGnc(messageId: String, groupId: String) {
        synchronized(lock) {
            val cv = ContentValues().apply { put("synced_gnc", 1) }
            writableDatabase.update(TABLE_MESSAGES, cv, "message_id = ?", arrayOf(messageId))
            _messagesFlow.value = queryMessagesForGroup(groupId)
        }
    }

    fun markSyncedViaBle(messageId: String, groupId: String) {
        synchronized(lock) {
            val cv = ContentValues().apply { put("synced_ble", 1) }
            writableDatabase.update(TABLE_MESSAGES, cv, "message_id = ?", arrayOf(messageId))
            _messagesFlow.value = queryMessagesForGroup(groupId)
        }
    }

    fun markSyncedViaNostr(messageId: String, groupId: String) {
        synchronized(lock) {
            val cv = ContentValues().apply { put("synced_nostr", 1) }
            writableDatabase.update(TABLE_MESSAGES, cv, "message_id = ?", arrayOf(messageId))
            _messagesFlow.value = queryMessagesForGroup(groupId)
        }
    }

    fun hasMessage(messageId: String): Boolean {
        synchronized(lock) {
            readableDatabase.query(
                TABLE_MESSAGES,
                arrayOf("message_id"),
                "message_id = ?",
                arrayOf(messageId),
                null, null, null
            ).use { return it.moveToFirst() }
        }
    }

    fun getRecentInventoryItems(groupId: String, limit: Int = 200): List<InventoryItem> {
        synchronized(lock) {
            val cutoff = System.currentTimeMillis() - SYNC_WINDOW_MS
            val items = mutableListOf<InventoryItem>()
            readableDatabase.query(
                TABLE_MESSAGES,
                arrayOf("message_id", "priority"),
                "group_id = ? AND timestamp_ms >= ?",
                arrayOf(groupId, cutoff.toString()),
                null, null,
                "priority ASC, timestamp_ms DESC",
                limit.toString()
            ).use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val prio = c.getInt(1)
                    val type = PacketType.entries.firstOrNull { it.priority == prio } ?: PacketType.TEXT
                    items.add(InventoryItem(id, type))
                }
            }
            return items
        }
    }

    fun getMessagesByIdsPrioritized(groupId: String, ids: List<String>): List<StoredMessage> {
        if (ids.isEmpty()) return emptyList()
        synchronized(lock) {
            val placeholders = ids.joinToString(",") { "?" }
            val args = arrayOf(groupId) + ids.toTypedArray()
            val list = mutableListOf<StoredMessage>()
            readableDatabase.query(
                TABLE_MESSAGES,
                null,
                "group_id = ? AND message_id IN ($placeholders)",
                args,
                null, null,
                "priority ASC, timestamp_ms ASC"
            ).use { c ->
                while (c.moveToNext()) {
                    parseRow(c)?.let { list.add(it) }
                }
            }
            return list
        }
    }

    fun getPendingNostrMessages(
        groupId: String,
        includeHeavyMedia: Boolean = true,
        limit: Int = 50
    ): List<StoredMessage> {
        synchronized(lock) {
            val cutoff = System.currentTimeMillis() - SYNC_WINDOW_MS
            val list = mutableListOf<StoredMessage>()
            val where = if (includeHeavyMedia) {
                "group_id = ? AND synced_nostr = 0 AND timestamp_ms >= ?"
            } else {
                "group_id = ? AND synced_nostr = 0 AND timestamp_ms >= ? AND priority < ${PacketType.IMAGE.priority}"
            }
            readableDatabase.query(
                TABLE_MESSAGES,
                null,
                where,
                arrayOf(groupId, cutoff.toString()),
                null, null,
                "priority ASC, timestamp_ms ASC",
                limit.toString()
            ).use { c ->
                while (c.moveToNext()) {
                    parseRow(c)?.let { list.add(it) }
                }
            }
            return list
        }
    }

    /**
     * Deletes all chat messages (all types: text, image, voice, Safe, SOS, DM) up to [cutoffMs]
     * while preserving family members, revoked list, and the CLEAR_CHAT control packet itself
     * so offline peers receive the clear instruction when they reconnect.
     */
    fun clearAllMessagesUpTo(
        groupId: String,
        cutoffMs: Long,
        keepControlMessageId: String? = null
    ) {
        synchronized(lock) {
            val db = writableDatabase
            val prevCutoff = getClearCutoffLocked(groupId)
            val effectiveCutoff = maxOf(prevCutoff, cutoffMs)
            val cv = ContentValues().apply {
                put("group_id", groupId)
                put("cutoff_ms", effectiveCutoff)
            }
            db.insertWithOnConflict(
                TABLE_CLEAR_WATERMARKS,
                null,
                cv,
                SQLiteDatabase.CONFLICT_REPLACE
            )
            if (keepControlMessageId != null) {
                db.delete(
                    TABLE_MESSAGES,
                    "group_id = ? AND timestamp_ms <= ? AND message_id != ?",
                    arrayOf(groupId, effectiveCutoff.toString(), keepControlMessageId)
                )
            } else {
                db.delete(
                    TABLE_MESSAGES,
                    "group_id = ? AND timestamp_ms <= ?",
                    arrayOf(groupId, effectiveCutoff.toString())
                )
            }
            _messagesFlow.value = queryMessagesForGroup(groupId)
        }
    }

    private fun getClearCutoffLocked(groupId: String): Long {
        readableDatabase.query(
            TABLE_CLEAR_WATERMARKS,
            arrayOf("cutoff_ms"),
            "group_id = ?",
            arrayOf(groupId),
            null, null, null
        ).use { c ->
            return if (c.moveToFirst()) c.getLong(0) else 0L
        }
    }

    fun clearGroup(groupId: String) {
        synchronized(lock) {
            writableDatabase.delete(TABLE_MESSAGES, "group_id = ?", arrayOf(groupId))
            writableDatabase.delete(TABLE_MEMBERS, "group_id = ?", arrayOf(groupId))
            writableDatabase.delete(TABLE_REVOKED, "group_id = ?", arrayOf(groupId))
            writableDatabase.delete(TABLE_CLEAR_WATERMARKS, "group_id = ?", arrayOf(groupId))
            _messagesFlow.value = emptyList()
            _membersFlow.value = emptyList()
        }
    }

    private fun queryMessagesForGroup(groupId: String): List<StoredMessage> {
        val list = mutableListOf<StoredMessage>()
        readableDatabase.query(
            TABLE_MESSAGES,
            null,
            "group_id = ?",
            arrayOf(groupId),
            null, null,
            "timestamp_ms ASC"
        ).use { c ->
            while (c.moveToNext()) {
                val msg = parseRow(c) ?: continue
                if (msg.packet.type != PacketType.MEMBER_REMOVED &&
                    msg.packet.type != PacketType.CLEAR_CHAT &&
                    msg.packet.type != PacketType.GROUP_RENAMED &&
                    msg.packet.type != PacketType.PROFILE_UPDATE
                ) {
                    list.add(msg)
                }
            }
        }
        return list
    }

    private fun queryMembersForGroup(groupId: String): List<FamilyMember> {
        val list = mutableListOf<FamilyMember>()
        readableDatabase.query(
            TABLE_MEMBERS,
            null,
            "group_id = ?",
            arrayOf(groupId),
            null, null,
            "nickname ASC"
        ).use { c ->
            while (c.moveToNext()) {
                val iconIdx = c.getColumnIndex("avatar_icon")
                list.add(
                    FamilyMember(
                        deviceId = c.getString(c.getColumnIndexOrThrow("device_id")),
                        nickname = c.getString(c.getColumnIndexOrThrow("nickname")),
                        lastSeenMs = c.getLong(c.getColumnIndexOrThrow("last_seen_ms")),
                        avatarIcon = if (iconIdx >= 0) c.getString(iconIdx).orEmpty() else ""
                    )
                )
            }
        }
        return list
    }

    private fun parseRow(c: android.database.Cursor): StoredMessage? {
        return try {
            val packet = FamilyPacket.fromJson(c.getString(c.getColumnIndexOrThrow("packet_json")))
            val bleIdx = c.getColumnIndex("synced_ble")
            StoredMessage(
                packet = packet,
                encryptedEnvelope = c.getString(c.getColumnIndexOrThrow("encrypted_envelope")),
                isMine = c.getInt(c.getColumnIndexOrThrow("is_mine")) == 1,
                syncedViaGnc = c.getInt(c.getColumnIndexOrThrow("synced_gnc")) == 1,
                syncedViaBle = if (bleIdx >= 0) c.getInt(bleIdx) == 1 else false,
                syncedViaNostr = c.getInt(c.getColumnIndexOrThrow("synced_nostr")) == 1,
                receivedAtMs = c.getLong(c.getColumnIndexOrThrow("received_at_ms"))
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun pruneOldMessages(db: SQLiteDatabase, groupId: String) {
        db.execSQL(
            """
            DELETE FROM $TABLE_MESSAGES
            WHERE group_id = ? AND message_id NOT IN (
                SELECT message_id FROM $TABLE_MESSAGES
                WHERE group_id = ?
                ORDER BY timestamp_ms DESC
                LIMIT 500
            )
            """.trimIndent(),
            arrayOf(groupId, groupId)
        )
    }

    companion object {
        private const val DB_NAME = "baanlink_messages.db"
        private const val DB_VERSION = 5
        private const val TABLE_MESSAGES = "messages"
        private const val TABLE_MEMBERS = "members"
        private const val TABLE_REVOKED = "revoked_members"
        private const val TABLE_CLEAR_WATERMARKS = "clear_watermarks"
        private const val SYNC_WINDOW_MS = 72L * 60 * 60 * 1000
    }
}
