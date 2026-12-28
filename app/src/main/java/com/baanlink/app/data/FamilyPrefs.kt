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

    val currentConfig: FamilyConfig?
        get() = _configFlow.value

    fun createNewFamily(familyName: String, nickname: String): FamilyConfig {
        val deviceId = prefs.getString(KEY_DEVICE_ID, null) ?: UUID.randomUUID().toString()
        val key = FamilyCrypto.generateFamilyKeyBase64()
        val groupId = FamilyCrypto.deriveGroupId(key)
        return saveFamily(
            familyName = familyName.trim(),
            familyKeyBase64 = key,
            groupId = groupId,
            nickname = nickname.trim(),
            adminDeviceId = deviceId,
            explicitDeviceId = deviceId
        )
    }

    fun joinFamily(
        familyName: String,
        familyKeyBase64: String,
        nickname: String,
        adminDeviceId: String = ""
    ): FamilyConfig {
        val groupId = FamilyCrypto.deriveGroupId(familyKeyBase64)
        return saveFamily(
            familyName = familyName.trim(),
            familyKeyBase64 = familyKeyBase64.trim(),
            groupId = groupId,
            nickname = nickname.trim(),
            adminDeviceId = adminDeviceId.trim()
        )
    }

    /**
     * Generates a fresh Family Secret Key (hard-revokes lost/stolen phones) while keeping
     * the same family name and host admin identity.
     */
    fun rotateFamilyKey(): FamilyConfig? {
        val cur = currentConfig ?: return null
        val newKey = FamilyCrypto.generateFamilyKeyBase64()
        val newGroupId = FamilyCrypto.deriveGroupId(newKey)
        return saveFamily(
            familyName = cur.familyName,
            familyKeyBase64 = newKey,
            groupId = newGroupId,
            nickname = cur.nickname,
            adminDeviceId = cur.deviceId,
            explicitDeviceId = cur.deviceId
        )
    }

    /**
     * Allows claiming host admin on legacy v1.0.0 groups created before adminDeviceId existed.
     */
    fun claimAdminForLegacyGroup() {
        val cur = currentConfig ?: return
        if (cur.adminDeviceId.isNotBlank()) return
        prefs.edit().putString(KEY_ADMIN_DEVICE_ID, cur.deviceId).apply()
        _configFlow.value = loadConfig()
    }

    private fun saveFamily(
        familyName: String,
        familyKeyBase64: String,
        groupId: String,
        nickname: String,
        adminDeviceId: String,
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
            .apply()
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
        val nostrPriv = prefs.getString(KEY_NOSTR_PRIV, null) ?: NostrCrypto.generatePrivateKeyHex()
        val name = prefs.getString(KEY_FAMILY_NAME, "วงครอบครัว") ?: "วงครอบครัว"
        val nickname = prefs.getString(KEY_NICKNAME, "สมาชิก") ?: "สมาชิก"
        val batterySaver = prefs.getBoolean(KEY_BATTERY_SAVER, false)
        val darkMode = prefs.getBoolean(KEY_DARK_MODE, false)
        val fontPreset = AppFontScalePreset.fromName(prefs.getString(KEY_FONT_PRESET, null))

        return FamilyConfig(
            familyName = name,
            familyKeyBase64 = key,
            groupId = groupId,
            deviceId = deviceId,
            nickname = nickname,
            adminDeviceId = adminDeviceId,
            nostrPrivKeyHex = nostrPriv,
            relays = getRelays(),
            batterySaverMode = batterySaver,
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
        private const val KEY_NICKNAME = "nickname"
        private const val KEY_NOSTR_PRIV = "nostr_priv"
        private const val KEY_RELAYS = "relays"
        private const val KEY_BATTERY_SAVER = "battery_saver"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_FONT_PRESET = "font_preset"

        val DEFAULT_RELAYS = listOf(
            "wss://relay.damus.io",
            "wss://nos.lol",
            "wss://relay.primal.net"
        )
    }
}
