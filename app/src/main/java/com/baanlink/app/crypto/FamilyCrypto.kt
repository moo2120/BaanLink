package com.baanlink.app.crypto

import com.baanlink.app.model.FamilyPacket
import com.baanlink.app.model.PttAudioPacket
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class FamilyInvite(
    val familyName: String,
    val familyKeyBase64: String,
    val groupId: String,
    val adminDeviceId: String = ""
)

object FamilyCrypto {
    private const val AES_KEY_BYTES = 32
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val ENVELOPE_PREFIX = "BL1:"
    private const val PTT_PREFIX = "BLP1:"
    private const val INVITE_SCHEME = "baanlink://v1?"

    private val secureRandom = SecureRandom()

    fun generateFamilyKeyBase64(): String {
        val keyBytes = ByteArray(AES_KEY_BYTES)
        secureRandom.nextBytes(keyBytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(keyBytes)
    }

    /**
     * Derives a public non-reversible Group ID from the Family Secret Key.
     * Safe to broadcast in GNC Service ID, BLE Service UUID, and Nostr tags without exposing the key.
     */
    fun deriveGroupId(familyKeyBase64: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("baanlink:group:v1:$familyKeyBase64".toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun encryptPacket(packet: FamilyPacket, familyKeyBase64: String): String =
        encryptRaw(packet.toJson(), familyKeyBase64, ENVELOPE_PREFIX)

    fun decryptPacket(envelope: String, familyKeyBase64: String): FamilyPacket? {
        val json = decryptRaw(envelope, familyKeyBase64, ENVELOPE_PREFIX) ?: return null
        return try {
            FamilyPacket.fromJson(json)
        } catch (_: Exception) {
            null
        }
    }

    fun encryptPtt(ptt: PttAudioPacket, familyKeyBase64: String): String =
        encryptRaw(ptt.toJson(), familyKeyBase64, PTT_PREFIX)

    fun decryptPtt(envelope: String, familyKeyBase64: String): PttAudioPacket? {
        val json = decryptRaw(envelope, familyKeyBase64, PTT_PREFIX) ?: return null
        return PttAudioPacket.fromJson(json)
    }

    private fun encryptRaw(plaintextStr: String, familyKeyBase64: String, prefix: String): String {
        val keyBytes = decodeKey(familyKeyBase64)
        val iv = ByteArray(GCM_IV_BYTES)
        secureRandom.nextBytes(iv)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val keySpec = SecretKeySpec(keyBytes, "AES")
        val gcmSpec = GCMParameterSpec(GCM_TAG_BITS, iv)
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, gcmSpec)

        val plaintext = plaintextStr.toByteArray(StandardCharsets.UTF_8)
        val ciphertext = cipher.doFinal(plaintext)

        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)

        return prefix + Base64.getUrlEncoder().withoutPadding().encodeToString(combined)
    }

    private fun decryptRaw(envelope: String, familyKeyBase64: String, prefix: String): String? {
        if (!envelope.startsWith(prefix)) return null
        return try {
            val keyBytes = decodeKey(familyKeyBase64)
            val combined = Base64.getUrlDecoder().decode(envelope.removePrefix(prefix))
            if (combined.size <= GCM_IV_BYTES + 16) return null

            val iv = combined.copyOfRange(0, GCM_IV_BYTES)
            val ciphertext = combined.copyOfRange(GCM_IV_BYTES, combined.size)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val keySpec = SecretKeySpec(keyBytes, "AES")
            val gcmSpec = GCMParameterSpec(GCM_TAG_BITS, iv)
            cipher.init(Cipher.DECRYPT_MODE, keySpec, gcmSpec)

            val plaintext = cipher.doFinal(ciphertext)
            String(plaintext, StandardCharsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun buildInviteUri(
        familyName: String,
        familyKeyBase64: String,
        adminDeviceId: String = ""
    ): String {
        val encodedName = URLEncoder.encode(familyName.trim(), StandardCharsets.UTF_8.name())
        val base = "${INVITE_SCHEME}name=$encodedName&key=$familyKeyBase64"
        return if (adminDeviceId.isNotBlank()) {
            val encodedAdmin = URLEncoder.encode(adminDeviceId.trim(), StandardCharsets.UTF_8.name())
            "$base&admin=$encodedAdmin"
        } else {
            base
        }
    }

    private val INVITE_URI_REGEX = Regex("""baanlink://v1\?[^\s"'<>]+""", RegexOption.IGNORE_CASE)
    private val HTTP_URL_REGEX = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)

    /**
     * Extracts a baanlink://v1?... invite URI from either a direct invite string
     * or arbitrary plain text (e.g., copied chat/SMS message or remote .txt file body).
     */
    fun extractInviteUriFromText(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.startsWith(INVITE_SCHEME, ignoreCase = true)) {
            return trimmed.lineSequence().firstOrNull()?.trim()
        }
        return INVITE_URI_REGEX.find(trimmed)?.value?.trimEnd('.', ',', ';', ')', ']')
    }

    /**
     * Extracts an http(s):// URL if the user pasted a link to a remote plain-text invite file.
     */
    fun extractRemoteHttpUrl(raw: String): String? {
        val trimmed = raw.trim()
        return HTTP_URL_REGEX.find(trimmed)?.value?.trimEnd('.', ',', ';', ')', ']')
    }

    fun parseInviteUri(raw: String): FamilyInvite? {
        val extracted = extractInviteUriFromText(raw) ?: return null
        if (!extracted.startsWith(INVITE_SCHEME, ignoreCase = true)) return null
        val query = extracted.substring(INVITE_SCHEME.length)
        val params = query.split("&").mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) null else part.substring(0, idx) to part.substring(idx + 1)
        }.toMap()

        val key = params["key"]?.trim() ?: return null
        return try {
            val decoded = decodeKey(key)
            if (decoded.size != AES_KEY_BYTES) return null
            val name = params["name"]?.let {
                URLDecoder.decode(it, StandardCharsets.UTF_8.name())
            }?.takeIf { it.isNotBlank() } ?: "วงครอบครัว"
            val admin = params["admin"]?.let {
                URLDecoder.decode(it, StandardCharsets.UTF_8.name())
            }?.trim().orEmpty()
            FamilyInvite(
                familyName = name,
                familyKeyBase64 = key,
                groupId = deriveGroupId(key),
                adminDeviceId = admin
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeKey(familyKeyBase64: String): ByteArray {
        val bytes = Base64.getUrlDecoder().decode(familyKeyBase64.trim())
        require(bytes.size == AES_KEY_BYTES) { "Invalid AES-256 family key length: ${bytes.size}" }
        return bytes
    }
}
