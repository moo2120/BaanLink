package com.baanlink.app.data

import android.content.Context
import com.baanlink.app.crypto.FamilyCrypto
import com.baanlink.app.crypto.NostrCrypto
import com.baanlink.app.model.FamilyConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

class FamilyPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("baanlink_prefs", Context.MODE_PRIVATE)

    private val _configFlow = MutableStateFlow(loadConfig())
    val configFlow: StateFlow<FamilyConfig?> = _configFlow.asStateFlow()

    val currentConfig: FamilyConfig?
        get() = _configFlow.value

    fun createNewFamily(familyName: String, nickname: String): FamilyConfig {
        val key = FamilyCrypto.generateFamilyKeyBase64()
        val groupId = FamilyCrypto.deriveGroupId(key)
        return saveFamily(familyName.trim(), key, groupId, nickname.trim())
    }

    fun joinFamily(familyName: String, familyKeyBase64: String, nickname: String): FamilyConfig {
        val groupId = FamilyCrypto.deriveGroupId(familyKeyBase64)
        return saveFamily(familyName.trim(), familyKeyBase64.trim(), groupId, nickname.trim())
    }

    private fun saveFamily(
        familyName: String,
        familyKeyBase64: String,
        groupId: String,
        nickname: String
    ): FamilyConfig {
        val deviceId = prefs.getString(KEY_DEVICE_ID, null) ?: UUID.randomUUID().toString()
        val nostrPrivKey = prefs.getString(KEY_NOSTR_PRIV, null) ?: NostrCrypto.generatePrivateKeyHex()
        val relays = getRelays()
        val batterySaver = prefs.getBoolean(KEY_BATTERY_SAVER, false)

        prefs.edit()
            .putString(KEY_FAMILY_NAME, familyName.ifBlank { "วงครอบครัว" })
            .putString(KEY_FAMILY_KEY, familyKeyBase64)
            .putString(KEY_GROUP_ID, groupId)
            .putString(KEY_DEVICE_ID, deviceId)
            .putString(KEY_NICKNAME, nickname.ifBlank { "สมาชิก" })
            .putString(KEY_NOSTR_PRIV, nostrPrivKey)
            .putString(KEY_RELAYS, relays.joinToString("\n"))
            .apply()

        val cfg = loadConfig()!!
        _configFlow.value = cfg
        return cfg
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

    fun updateNickname(nickname: String) {
        val clean = nickname.trim().ifBlank { return }
        prefs.edit().putString(KEY_NICKNAME, clean).apply()
        _configFlow.value = loadConfig()
    }

    fun leaveFamily() {
        prefs.edit()
            .remove(KEY_FAMILY_NAME)
            .remove(KEY_FAMILY_KEY)
            .remove(KEY_GROUP_ID)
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
        val nostrPriv = prefs.getString(KEY_NOSTR_PRIV, null) ?: NostrCrypto.generatePrivateKeyHex()
        val name = prefs.getString(KEY_FAMILY_NAME, "วงครอบครัว") ?: "วงครอบครัว"
        val nickname = prefs.getString(KEY_NICKNAME, "สมาชิก") ?: "สมาชิก"
        val batterySaver = prefs.getBoolean(KEY_BATTERY_SAVER, false)

        return FamilyConfig(
            familyName = name,
            familyKeyBase64 = key,
            groupId = groupId,
            deviceId = deviceId,
            nickname = nickname,
            nostrPrivKeyHex = nostrPriv,
            relays = getRelays(),
            batterySaverMode = batterySaver
        )
    }

    companion object {
        private const val KEY_FAMILY_NAME = "family_name"
        private const val KEY_FAMILY_KEY = "family_key"
        private const val KEY_GROUP_ID = "group_id"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_NICKNAME = "nickname"
        private const val KEY_NOSTR_PRIV = "nostr_priv"
        private const val KEY_RELAYS = "relays"
        private const val KEY_BATTERY_SAVER = "battery_saver"

        val DEFAULT_RELAYS = listOf(
            "wss://relay.damus.io",
            "wss://nos.lol",
            "wss://relay.primal.net"
        )
    }
}
