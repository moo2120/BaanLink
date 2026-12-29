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
 * Offline-first SQLite message, family member (with custom avatar icons), revoked-member & clear-chat store (DB v6).
 * Preserves control packets (CLEAR_CHAT, PROFILE_UPDATE, GROUP_RENAMED, MEMBER_REMOVED) across chat clears
 * and pruning so previously processed control packets can NEVER resurrect into a re-broadcast storm.
 */
class MessageDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    init {
        try {
            setWriteAheadLoggingEnabled(true)
        } catch (_: Exception) {
        }
    }

    private val lock = Any()
    private val memberWriteCache = HashMap<String, Triple<String, String, Long>>()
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
                received_at_ms INTEGER NOT NULL,
                is_control INTEGER NOT NULL DEFAULT 0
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
        if (oldVersion < 6) {
            try {
                db.execSQL("ALTER TABLE $TABLE_MESSAGES ADD COLUMN is_control INTEGER NOT NULL DEFAULT 0")
            } catch (_: Exception) {
            }
            try {
                db.execSQL(
                    """
                    UPDATE $TABLE_MESSAGES SET is_control = 1
                    WHERE packet_json LIKE '%"ty":"CLEAR_CHAT"%'
                       OR packet_json LIKE '%"ty":"MEMBER_REMOVED"%'
                       OR packet_json LIKE '%"ty":"GROUP_RENAMED"%'
                       OR packet_json LIKE '%"ty":"PROFILE_UPDATE"%'
                    """.trimIndent()
                )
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
            memberWriteCache.remove("$groupId:$deviceId")
            _membersFlow.value = queryMembersForGroup(groupId)
        }
    }

    /**
     * Removes a member entry locally without revoking them (e.g., cleaning up our own
     * recovered adminDeviceId from the remote members list after Admin Recovery).
     */
    fun removeMemberEntry(groupId: String, deviceId: String) {
        if (deviceId.isBlank()) return
        synchronized(lock) {
            writableDatabase.delete(TABLE_MEMBERS, "group_id = ? AND device_id = ?", arrayOf(groupId, deviceId))
            memberWriteCache.remove("$groupId:$deviceId")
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
            val cleanName = nickname.ifBlank { "สมาชิก" }
            val cacheKey = "$groupId:$deviceId"
            val now = System.currentTimeMillis()
            val cached = memberWriteCache[cacheKey]
            val effectiveIcon = avatarIcon ?: cached?.second ?: queryMemberIconLocked(groupId, deviceId)
            // Avoid redundant SQLite writes + StateFlow churn if identity is unchanged within 60s
            if (cached != null &&
                cached.first == cleanName &&
                cached.second == effectiveIcon &&
                (now - cached.third) < MEMBER_TOUCH_THROTTLE_MS
            ) {
                return
            }
            val cv = ContentValues().apply {
                put("device_id", deviceId)
                put("group_id", groupId)
                put("nickname", cleanName)
                put("last_seen_ms", now)
                put("avatar_icon", effectiveIcon)
            }
            writableDatabase.insertWithOnConflict(TABLE_MEMBERS, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            val identityChanged = cached == null || cached.first != cleanName || cached.second != effectiveIcon
            memberWriteCache[cacheKey] = Triple(cleanName, effectiveIcon, now)
            if (identityChanged || _membersFlow.value.none { it.deviceId == deviceId }) {
                _membersFlow.value = queryMembersForGroup(groupId)
            }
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
                upsertMember(
                    groupId = packet.groupId,
                    deviceId = packet.senderId,
                    nickname = packet.senderName,
                    avatarIcon = packet.senderIcon
                )
            }

            if (packet.type == PacketType.PRESENCE) {
                return false
            }

            // Prevent deleted pre-clear messages from ever resurrecting via Nostr/BLE/GNC sync
            val isControlPacket = isControlType(packet.type)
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
                    if (!isControlPacket) {
                        _messagesFlow.value = queryMessagesForGroup(packet.groupId)
                    }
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
                put("is_control", if (isControlPacket) 1 else 0)
            }
            db.insertWithOnConflict(TABLE_MESSAGES, null, cv, SQLiteDatabase.CONFLICT_IGNORE)
            if (!isControlPacket) {
                pruneOldMessages(db, packet.groupId)
                _messagesFlow.value = queryMessagesForGroup(packet.groupId)
            }
            return true
        }
    }

    fun markSyncedViaGnc(messageId: String, groupId: String) {
        markSyncedColumn(messageId, groupId, "synced_gnc")
    }

    fun markSyncedViaBle(messageId: String, groupId: String) {
        markSyncedColumn(messageId, groupId, "synced_ble")
    }

    fun markSyncedViaNostr(messageId: String, groupId: String) {
        markSyncedColumn(messageId, groupId, "synced_nostr")
    }

    private fun markSyncedColumn(messageId: String, groupId: String, column: String) {
        synchronized(lock) {
            val cv = ContentValues().apply { put(column, 1) }
            val updated = writableDatabase.update(
                TABLE_MESSAGES,
                cv,
                "message_id = ? AND $column = 0",
                arrayOf(messageId)
            )
            if (updated > 0 && !isControlRowLocked(messageId)) {
                _messagesFlow.value = queryMessagesForGroup(groupId)
            }
        }
    }

    private fun isControlRowLocked(messageId: String): Boolean {
        readableDatabase.query(
            TABLE_MESSAGES,
            arrayOf("is_control"),
            "message_id = ?",
            arrayOf(messageId),
            null, null, null
        ).use { c ->
            return c.moveToFirst() && c.getInt(0) == 1
        }
    }

    fun findMissingMessageIds(ids: List<String>): List<String> {
        if (ids.isEmpty()) return emptyList()
        synchronized(lock) {
            val existing = HashSet<String>(ids.size)
            for (batch in ids.chunked(100)) {
                val placeholders = batch.joinToString(",") { "?" }
                readableDatabase.query(
                    TABLE_MESSAGES,
                    arrayOf("message_id"),
                    "message_id IN ($placeholders)",
                    batch.toTypedArray(),
                    null, null, null
                ).use { c ->
                    while (c.moveToNext()) {
                        existing.add(c.getString(0))
                    }
                }
            }
            return ids.filter { !existing.contains(it) }
        }
    }

    fun getClearCutoff(groupId: String): Long {
        synchronized(lock) {
            return getClearCutoffLocked(groupId)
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
     * Deletes all visible chat messages (text, image, voice, Safe, SOS, DM) up to [cutoffMs]
     * while ALWAYS preserving family members, revoked list, and ALL control packets
     * (CLEAR_CHAT, PROFILE_UPDATE, GROUP_RENAMED, MEMBER_REMOVED) so historical control packets
     * can never be deleted and resurrected into an infinite sync loop.
     */
    fun clearAllMessagesUpTo(
        groupId: String,
        cutoffMs: Long,
        keepControlMessageId: String? = null
    ): Boolean {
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
            val deleted = if (keepControlMessageId != null) {
                db.delete(
                    TABLE_MESSAGES,
                    "group_id = ? AND is_control = 0 AND timestamp_ms <= ? AND message_id != ?",
                    arrayOf(groupId, effectiveCutoff.toString(), keepControlMessageId)
                )
            } else {
                db.delete(
                    TABLE_MESSAGES,
                    "group_id = ? AND is_control = 0 AND timestamp_ms <= ?",
                    arrayOf(groupId, effectiveCutoff.toString())
                )
            }
            if (deleted > 0 || effectiveCutoff > prevCutoff) {
                _messagesFlow.value = queryMessagesForGroup(groupId)
            }
            return effectiveCutoff > prevCutoff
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
            memberWriteCache.keys.removeIf { it.startsWith("$groupId:") }
            _messagesFlow.value = emptyList()
            _membersFlow.value = emptyList()
        }
    }

    private fun queryMessagesForGroup(groupId: String): List<StoredMessage> {
        val list = mutableListOf<StoredMessage>()
        readableDatabase.query(
            TABLE_MESSAGES,
            null,
            "group_id = ? AND is_control = 0",
            arrayOf(groupId),
            null, null,
            "timestamp_ms ASC"
        ).use { c ->
            while (c.moveToNext()) {
                val msg = parseRow(c) ?: continue
                if (!isControlType(msg.packet.type)) {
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
            WHERE group_id = ? AND is_control = 0 AND message_id NOT IN (
                SELECT message_id FROM $TABLE_MESSAGES
                WHERE group_id = ? AND is_control = 0
                ORDER BY timestamp_ms DESC
                LIMIT 500
            )
            """.trimIndent(),
            arrayOf(groupId, groupId)
        )
    }

    companion object {
        private const val DB_NAME = "baanlink_messages.db"
        private const val DB_VERSION = 6
        private const val TABLE_MESSAGES = "messages"
        private const val TABLE_MEMBERS = "members"
        private const val TABLE_REVOKED = "revoked_members"
        private const val TABLE_CLEAR_WATERMARKS = "clear_watermarks"
        private const val SYNC_WINDOW_MS = 72L * 60 * 60 * 1000
        private const val MEMBER_TOUCH_THROTTLE_MS = 60_000L

        fun isControlType(type: PacketType): Boolean =
            type == PacketType.MEMBER_REMOVED ||
                type == PacketType.CLEAR_CHAT ||
                type == PacketType.GROUP_RENAMED ||
                type == PacketType.PROFILE_UPDATE
    }
}
