package com.baanlink.app.data

import android.content.Context
import com.baanlink.app.crypto.FamilyCrypto
import com.baanlink.app.crypto.NostrCrypto
import com.baanlink.app.model.AppFontScalePreset
import com.baanlink.app.model.FamilyConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

class FamilyPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("baanlink_prefs", Context.MODE_PRIVATE)

    private val _configFlow = MutableStateFlow(loadConfig())
    val configFlow: StateFlow<FamilyConfig?> = _configFlow.asStateFlow()

    private val _darkModeFlow = MutableStateFlow(prefs.getBoolean(KEY_DARK_MODE, false))
    val darkModeFlow: StateFlow<Boolean> = _darkModeFlow.asStateFlow()

    private val _fontPresetFlow = MutableStateFlow(
        AppFontScalePreset.fromName(prefs.getString(KEY_FONT_PRESET, null))
    )
    val fontPresetFlow: StateFlow<AppFontScalePreset> = _fontPresetFlow.asStateFlow()

    private val _oemWizardCompletedFlow = MutableStateFlow(prefs.getBoolean(KEY_OEM_WIZARD_DONE, false))
    val oemWizardCompletedFlow: StateFlow<Boolean> = _oemWizardCompletedFlow.asStateFlow()

    private val _wasUnexpectedlyKilledFlow = MutableStateFlow(prefs.getBoolean(KEY_UNEXPECTED_KILL, false))
    val wasUnexpectedlyKilledFlow: StateFlow<Boolean> = _wasUnexpectedlyKilledFlow.asStateFlow()

    val currentConfig: FamilyConfig?
        get() = _configFlow.value

    val isAlwaysActiveStandby: Boolean
        get() = prefs.getBoolean(KEY_ALWAYS_ACTIVE_STANDBY, true)

    fun createNewFamily(familyName: String, nickname: String): FamilyConfig {
        val deviceId = prefs.getString(KEY_DEVICE_ID, null) ?: UUID.randomUUID().toString()
        val key = FamilyCrypto.generateFamilyKeyBase64()
        val groupId = FamilyCrypto.deriveGroupId(key)
        val adminSecret = FamilyCrypto.generateAdminSecretBase64()
        val adminSecretHash = FamilyCrypto.deriveAdminSecretHash(adminSecret)
        return saveFamily(
            familyName = familyName.trim(),
            familyKeyBase64 = key,
            groupId = groupId,
            nickname = nickname.trim(),
            adminDeviceId = deviceId,
            adminSecretBase64 = adminSecret,
            adminSecretHash = adminSecretHash,
            explicitDeviceId = deviceId
        )
    }

    fun joinFamily(
        familyName: String,
        familyKeyBase64: String,
        nickname: String,
        adminDeviceId: String = "",
        adminSecretHash: String = ""
    ): FamilyConfig {
        val groupId = FamilyCrypto.deriveGroupId(familyKeyBase64)
        return saveFamily(
            familyName = familyName.trim(),
            familyKeyBase64 = familyKeyBase64.trim(),
            groupId = groupId,
            nickname = nickname.trim(),
            adminDeviceId = adminDeviceId.trim(),
            adminSecretBase64 = "",
            adminSecretHash = adminSecretHash.trim()
        )
    }

    /**
     * Restores full Host Admin identity on a freshly installed / replacement phone using
     * the secret Admin Recovery URI (`baanlink://admin-v1?...`).
     */
    fun restoreAdminFromRecovery(
        recovery: com.baanlink.app.crypto.FamilyAdminRecovery,
        fallbackNickname: String
    ): FamilyConfig {
        val effectiveNick = fallbackNickname.trim().ifBlank {
            recovery.nickname.ifBlank { "เจ้าบ้าน" }
        }
        val cfg = saveFamily(
            familyName = recovery.familyName,
            familyKeyBase64 = recovery.familyKeyBase64,
            groupId = recovery.groupId,
            nickname = effectiveNick,
            adminDeviceId = recovery.adminDeviceId,
            adminSecretBase64 = recovery.adminSecretBase64,
            adminSecretHash = recovery.adminSecretHash,
            explicitDeviceId = recovery.adminDeviceId
        )
        if (recovery.avatarIcon.isNotBlank()) {
            return setAvatarIcon(recovery.avatarIcon) ?: cfg
        }
        return cfg
    }

    /**
     * Promotes an already-joined device in-place back to Host Admin after verifying
     * a matching Admin Recovery URI (`baanlink://admin-v1?...`), preserving local chat history.
     */
    fun promoteCurrentDeviceWithRecovery(
        recovery: com.baanlink.app.crypto.FamilyAdminRecovery
    ): Result<FamilyConfig> {
        val cur = currentConfig ?: return Result.failure(IllegalStateException("ยังไม่ได้เข้าร่วมวงครอบครัว"))
        if (recovery.groupId != cur.groupId) {
            return Result.failure(IllegalArgumentException("รหัสกู้คืนเจ้าบ้านนี้เป็นของวงครอบครัวอื่น"))
        }
        if (cur.adminSecretHash.isNotBlank() && recovery.adminSecretHash != cur.adminSecretHash) {
            return Result.failure(SecurityException("รหัสลับกู้คืนเจ้าบ้านไม่ตรงกับกลุ่มนี้"))
        }
        if (cur.adminDeviceId.isNotBlank() && recovery.adminDeviceId != cur.adminDeviceId) {
            return Result.failure(SecurityException("รหัสเครื่องเจ้าบ้านในลิงก์ไม่ตรงกับกลุ่มนี้"))
        }
        prefs.edit()
            .putString(KEY_DEVICE_ID, recovery.adminDeviceId)
            .putString(KEY_ADMIN_DEVICE_ID, recovery.adminDeviceId)
            .putString(KEY_ADMIN_SECRET, recovery.adminSecretBase64)
            .putString(KEY_ADMIN_SECRET_HASH, recovery.adminSecretHash)
            .apply()
        val updated = loadConfig()!!
        _configFlow.value = updated
        return Result.success(updated)
    }

    /**
     * One-time migration recovery for legacy pre-v1.0.11 groups where no Admin Recovery Key existed yet
     * (`adminSecretHash` is blank). Restores the original Host Admin deviceId and immediately seals
     * the group with a fresh 256-bit cryptographic adminSecret + adminSecretHash.
     */
    fun restoreLegacyHostAdmin(): FamilyConfig? {
        val cur = currentConfig ?: return null
        if (cur.isAdmin) return cur
        if (cur.adminSecretHash.isNotBlank()) return null
        val targetAdminId = cur.adminDeviceId.ifBlank { cur.deviceId }
        val newSecret = FamilyCrypto.generateAdminSecretBase64()
        val newHash = FamilyCrypto.deriveAdminSecretHash(newSecret)
        prefs.edit()
            .putString(KEY_DEVICE_ID, targetAdminId)
            .putString(KEY_ADMIN_DEVICE_ID, targetAdminId)
            .putString(KEY_ADMIN_SECRET, newSecret)
            .putString(KEY_ADMIN_SECRET_HASH, newHash)
            .apply()
        val updated = loadConfig()
        _configFlow.value = updated
        return updated
    }

    /**
     * Permanently locks a member phone onto the Host Admin's cryptographic secret hash
     * once synced from the authenticated Host Admin, disabling legacy fallback recovery forever.
     */
    fun applyRemoteAdminSecretHash(hash: String): Boolean {
        val clean = hash.trim()
        if (clean.isEmpty()) return false
        val cur = currentConfig ?: return false
        if (cur.adminSecretHash == clean) return false
        // Only lock if not yet locked (or if we are not admin and host rotated)
        if (cur.isAdmin) return false
        prefs.edit().putString(KEY_ADMIN_SECRET_HASH, clean).apply()
        _configFlow.value = loadConfig()
        return true
    }

    /**
     * Generates a fresh Family Secret Key (hard-revokes lost/stolen phones) while keeping
     * the same family name and host admin identity, and rotates the Admin Recovery Secret too.
     */
    fun rotateFamilyKey(): FamilyConfig? {
        val cur = currentConfig ?: return null
        val newKey = FamilyCrypto.generateFamilyKeyBase64()
        val newGroupId = FamilyCrypto.deriveGroupId(newKey)
        val newAdminSecret = FamilyCrypto.generateAdminSecretBase64()
        val newAdminHash = FamilyCrypto.deriveAdminSecretHash(newAdminSecret)
        return saveFamily(
            familyName = cur.familyName,
            familyKeyBase64 = newKey,
            groupId = newGroupId,
            nickname = cur.nickname,
            adminDeviceId = cur.deviceId,
            adminSecretBase64 = newAdminSecret,
            adminSecretHash = newAdminHash,
            explicitDeviceId = cur.deviceId
        )
    }

    /**
     * Allows claiming host admin on legacy v1.0.0 groups created before adminDeviceId existed.
     */
    fun claimAdminForLegacyGroup() {
        val cur = currentConfig ?: return
        if (cur.adminDeviceId.isNotBlank()) return
        val newSecret = FamilyCrypto.generateAdminSecretBase64()
        val newHash = FamilyCrypto.deriveAdminSecretHash(newSecret)
        prefs.edit()
            .putString(KEY_ADMIN_DEVICE_ID, cur.deviceId)
            .putString(KEY_ADMIN_SECRET, newSecret)
            .putString(KEY_ADMIN_SECRET_HASH, newHash)
            .apply()
        _configFlow.value = loadConfig()
    }

    /**
     * Updates the current user's personal avatar icon preset and immediately updates reactive UI state.
     */
    fun setAvatarIcon(iconKey: String): FamilyConfig? {
        val clean = iconKey.trim()
        prefs.edit().putString(KEY_AVATAR_ICON, clean).apply()
        val cfg = loadConfig()
        _configFlow.value = cfg
        return cfg
    }

    /**
     * Updates the family group display name locally (instant UI refresh via StateFlow, zero cold start).
     */
    fun updateFamilyName(newName: String, tsMs: Long = System.currentTimeMillis()): FamilyConfig? {
        val clean = newName.trim()
        if (clean.isEmpty()) return currentConfig
        prefs.edit()
            .putString(KEY_FAMILY_NAME, clean)
            .putLong(KEY_LAST_GROUP_RENAME_TS, tsMs)
            .apply()
        val cfg = loadConfig()
        _configFlow.value = cfg
        return cfg
    }

    /**
     * Applies a remote Host Admin group rename ONLY if its timestamp is newer than our last applied rename
     * so stale out-of-order Nostr/BLE history can never revert a newer group name.
     */
    fun applyRemoteGroupRename(newName: String, tsMs: Long): Boolean {
        val clean = newName.trim()
        if (clean.isEmpty()) return false
        val lastTs = prefs.getLong(KEY_LAST_GROUP_RENAME_TS, 0L)
        if (tsMs <= lastTs) return false
        prefs.edit()
            .putString(KEY_FAMILY_NAME, clean)
            .putLong(KEY_LAST_GROUP_RENAME_TS, tsMs)
            .apply()
        _configFlow.value = loadConfig()
        return true
    }

    private fun saveFamily(
        familyName: String,
        familyKeyBase64: String,
        groupId: String,
        nickname: String,
        adminDeviceId: String,
        adminSecretBase64: String = "",
        adminSecretHash: String = "",
        explicitDeviceId: String? = null
    ): FamilyConfig {
        val deviceId = explicitDeviceId ?: prefs.getString(KEY_DEVICE_ID, null) ?: UUID.randomUUID().toString()
        val nostrPrivKey = prefs.getString(KEY_NOSTR_PRIV, null) ?: NostrCrypto.generatePrivateKeyHex()
        val relays = getRelays()

        prefs.edit()
            .putString(KEY_FAMILY_NAME, familyName.ifBlank { "วงครอบครัว" })
            .putString(KEY_FAMILY_KEY, familyKeyBase64)
            .putString(KEY_GROUP_ID, groupId)
            .putString(KEY_DEVICE_ID, deviceId)
            .putString(KEY_ADMIN_DEVICE_ID, adminDeviceId)
            .putString(KEY_ADMIN_SECRET, adminSecretBase64)
            .putString(KEY_ADMIN_SECRET_HASH, adminSecretHash)
            .putString(KEY_NICKNAME, nickname.ifBlank { "สมาชิก" })
            .putString(KEY_NOSTR_PRIV, nostrPrivKey)
            .putString(KEY_RELAYS, relays.joinToString("\n"))
            .apply()

        val cfg = loadConfig()!!
        _configFlow.value = cfg
        return cfg
    }

    fun setDarkMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DARK_MODE, enabled).apply()
        _darkModeFlow.value = enabled
        _configFlow.value = loadConfig()
    }

    fun setFontScalePreset(preset: AppFontScalePreset) {
        prefs.edit().putString(KEY_FONT_PRESET, preset.name).apply()
        _fontPresetFlow.value = preset
        _configFlow.value = loadConfig()
    }

    fun setBatterySaver(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BATTERY_SAVER, enabled).apply()
        _configFlow.value = loadConfig()
    }

    fun setAlwaysActiveStandby(enabled: Boolean) {
        prefs.edit()
            .putBoolean(KEY_ALWAYS_ACTIVE_STANDBY, enabled)
            .putBoolean(KEY_GRACEFUL_STOP, !enabled)
            .apply()
        if (!enabled) {
            clearUnexpectedKillWarning()
        }
        _configFlow.value = loadConfig()
    }

    fun markOemWizardCompleted() {
        prefs.edit().putBoolean(KEY_OEM_WIZARD_DONE, true).apply()
        _oemWizardCompletedFlow.value = true
    }

    fun recordServiceHeartbeat(nowMs: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putLong(KEY_LAST_SERVICE_HEARTBEAT, nowMs)
            .putBoolean(KEY_GRACEFUL_STOP, false)
            .apply()
    }

    fun markGracefulStop() {
        prefs.edit().putBoolean(KEY_GRACEFUL_STOP, true).apply()
    }

    /**
     * Checks on cold app launch whether the OS forcibly terminated our background service
     * while Always-Active Standby was enabled (heartbeat stale > 4 min without graceful stop).
     */
    fun evaluateUnexpectedKillOnLaunch(serviceAlreadyRunning: Boolean, nowMs: Long = System.currentTimeMillis()) {
        if (serviceAlreadyRunning || currentConfig == null || !isAlwaysActiveStandby) return
        val lastBeat = prefs.getLong(KEY_LAST_SERVICE_HEARTBEAT, 0L)
        val graceful = prefs.getBoolean(KEY_GRACEFUL_STOP, true)
        if (!graceful && lastBeat > 0L && (nowMs - lastBeat) > UNEXPECTED_KILL_THRESHOLD_MS) {
            prefs.edit().putBoolean(KEY_UNEXPECTED_KILL, true).apply()
            _wasUnexpectedlyKilledFlow.value = true
        }
    }

    fun clearUnexpectedKillWarning() {
        prefs.edit().putBoolean(KEY_UNEXPECTED_KILL, false).apply()
        _wasUnexpectedlyKilledFlow.value = false
    }

    fun updateRelays(relays: List<String>) {
        val cleaned = relays.map { it.trim() }
            .filter { it.startsWith("wss://") || it.startsWith("ws://") }
            .distinct()
            .ifEmpty { DEFAULT_RELAYS }
        prefs.edit().putString(KEY_RELAYS, cleaned.joinToString("\n")).apply()
        _configFlow.value = loadConfig()
    }

    fun leaveFamily() {
        prefs.edit()
            .remove(KEY_FAMILY_NAME)
            .remove(KEY_FAMILY_KEY)
            .remove(KEY_GROUP_ID)
            .remove(KEY_ADMIN_DEVICE_ID)
            .remove(KEY_ADMIN_SECRET)
            .remove(KEY_ADMIN_SECRET_HASH)
            .remove(KEY_LAST_GROUP_RENAME_TS)
            .putBoolean(KEY_GRACEFUL_STOP, true)
            .putBoolean(KEY_UNEXPECTED_KILL, false)
            .apply()
        _wasUnexpectedlyKilledFlow.value = false
        _configFlow.value = null
    }

    private fun getRelays(): List<String> {
        val stored = prefs.getString(KEY_RELAYS, null)
        if (stored.isNullOrBlank()) return DEFAULT_RELAYS
        return stored.lines().map { it.trim() }.filter { it.isNotBlank() }.ifEmpty { DEFAULT_RELAYS }
    }

    private fun loadConfig(): FamilyConfig? {
        val key = prefs.getString(KEY_FAMILY_KEY, null) ?: return null
        val groupId = prefs.getString(KEY_GROUP_ID, null) ?: FamilyCrypto.deriveGroupId(key)
        val deviceId = prefs.getString(KEY_DEVICE_ID, null) ?: UUID.randomUUID().toString()
        val adminDeviceId = prefs.getString(KEY_ADMIN_DEVICE_ID, "") ?: ""
        var adminSecret = prefs.getString(KEY_ADMIN_SECRET, "") ?: ""
        var adminSecretHash = prefs.getString(KEY_ADMIN_SECRET_HASH, "") ?: ""
        // Auto-provision Admin Recovery Secret for existing Host Admins upgrading from <= v1.0.10
        if (adminDeviceId.isNotBlank() && adminDeviceId == deviceId && adminSecret.isBlank()) {
            adminSecret = FamilyCrypto.generateAdminSecretBase64()
            adminSecretHash = FamilyCrypto.deriveAdminSecretHash(adminSecret)
            prefs.edit()
                .putString(KEY_ADMIN_SECRET, adminSecret)
                .putString(KEY_ADMIN_SECRET_HASH, adminSecretHash)
                .apply()
        } else if (adminSecret.isNotBlank() && adminSecretHash.isBlank()) {
            adminSecretHash = FamilyCrypto.deriveAdminSecretHash(adminSecret)
            prefs.edit().putString(KEY_ADMIN_SECRET_HASH, adminSecretHash).apply()
        }
        val nostrPriv = prefs.getString(KEY_NOSTR_PRIV, null) ?: NostrCrypto.generatePrivateKeyHex()
        val name = prefs.getString(KEY_FAMILY_NAME, "วงครอบครัว") ?: "วงครอบครัว"
        val nickname = prefs.getString(KEY_NICKNAME, "สมาชิก") ?: "สมาชิก"
        val avatarIcon = prefs.getString(KEY_AVATAR_ICON, "") ?: ""
        val batterySaver = prefs.getBoolean(KEY_BATTERY_SAVER, false)
        val alwaysActive = prefs.getBoolean(KEY_ALWAYS_ACTIVE_STANDBY, true)
        val darkMode = prefs.getBoolean(KEY_DARK_MODE, false)
        val fontPreset = AppFontScalePreset.fromName(prefs.getString(KEY_FONT_PRESET, null))

        return FamilyConfig(
            familyName = name,
            familyKeyBase64 = key,
            groupId = groupId,
            deviceId = deviceId,
            nickname = nickname,
            avatarIcon = avatarIcon,
            adminDeviceId = adminDeviceId,
            adminSecretBase64 = adminSecret,
            adminSecretHash = adminSecretHash,
            nostrPrivKeyHex = nostrPriv,
            relays = getRelays(),
            batterySaverMode = batterySaver,
            alwaysActiveStandby = alwaysActive,
            darkMode = darkMode,
            fontScalePreset = fontPreset
        )
    }

    companion object {
        private const val KEY_FAMILY_NAME = "family_name"
        private const val KEY_FAMILY_KEY = "family_key"
        private const val KEY_GROUP_ID = "group_id"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_ADMIN_DEVICE_ID = "admin_device_id"
        private const val KEY_ADMIN_SECRET = "admin_secret"
        private const val KEY_ADMIN_SECRET_HASH = "admin_secret_hash"
        private const val KEY_NICKNAME = "nickname"
        private const val KEY_AVATAR_ICON = "avatar_icon"
        private const val KEY_LAST_GROUP_RENAME_TS = "last_group_rename_ts"
        private const val KEY_NOSTR_PRIV = "nostr_priv"
        private const val KEY_RELAYS = "relays"
        private const val KEY_BATTERY_SAVER = "battery_saver"
        private const val KEY_ALWAYS_ACTIVE_STANDBY = "always_active_standby"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_FONT_PRESET = "font_preset"
        private const val KEY_OEM_WIZARD_DONE = "oem_wizard_done"
        private const val KEY_LAST_SERVICE_HEARTBEAT = "last_service_heartbeat"
        private const val KEY_GRACEFUL_STOP = "graceful_stop"
        private const val KEY_UNEXPECTED_KILL = "unexpected_kill"
        private const val UNEXPECTED_KILL_THRESHOLD_MS = 9 * 60_000L

        val DEFAULT_RELAYS = listOf(
            "wss://relay.damus.io",
            "wss://nos.lol",
            "wss://relay.primal.net"
        )

        /**
         * Live-verified open-policy backup relays (no NIP-42 AUTH, no payment, clean EOSE on kind 30078).
         * Kept in zero-battery STANDBY until a primary relay fails while internet is online,
         * and ordered identically on every phone so sender & receiver fail over to the same relay.
         */
        val BACKUP_RELAYS = listOf(
            "wss://relay.snort.social",
            "wss://nostr.oxtr.dev",
            "wss://relay.nostr.wirednet.jp",
            "wss://relay.nostr.net",
            "wss://relay.noswhere.com"
        )
    }
}
