package com.baanlink.app.crypto

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom

data class NostrEvent(
    val id: String,
    val pubkey: String,
    val createdAt: Long,
    val kind: Int,
    val tags: List<List<String>>,
    val content: String,
    val sig: String
) {
    fun toJsonObject(): JSONObject {
        val tagsArray = JSONArray()
        for (tag in tags) {
            val inner = JSONArray()
            for (item in tag) inner.put(item)
            tagsArray.put(inner)
        }
        return JSONObject().apply {
            put("id", id)
            put("pubkey", pubkey)
            put("created_at", createdAt)
            put("kind", kind)
            put("tags", tagsArray)
            put("content", content)
            put("sig", sig)
        }
    }

    companion object {
        fun fromJsonObject(obj: JSONObject): NostrEvent? {
            return try {
                val tagsJson = obj.optJSONArray("tags") ?: JSONArray()
                val tags = List(tagsJson.length()) { i ->
                    val arr = tagsJson.getJSONArray(i)
                    List(arr.length()) { j -> arr.getString(j) }
                }
                NostrEvent(
                    id = obj.getString("id"),
                    pubkey = obj.getString("pubkey"),
                    createdAt = obj.getLong("created_at"),
                    kind = obj.getInt("kind"),
                    tags = tags,
                    content = obj.getString("content"),
                    sig = obj.getString("sig")
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

/**
 * Pure Kotlin secp256k1 + BIP-340 Schnorr signing/verification & NIP-01 Nostr Event builder.
 * Zero native JNI dependencies so it runs identically across all Android ABIs and JVM tests.
 */
object NostrCrypto {
    // secp256k1 domain parameters
    private val P = BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEFFFFFC2F", 16)
    private val N = BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141", 16)
    private val GX = BigInteger("79BE667EF9DCBBAC55A06295CE870B07029BFCDB2DCE28D959F2815B16F81798", 16)
    private val GY = BigInteger("483ADA7726A3C4655DA4FBFC0E1108A8FD17B448A68554199C47D08FFB10D4B8", 16)
    private val G = ECPoint(GX, GY)
    private val TWO = BigInteger.valueOf(2)
    private val THREE = BigInteger.valueOf(3)
    private val SEVEN = BigInteger.valueOf(7)
    private val SQRT_EXP = P.add(BigInteger.ONE).shiftRight(2) // (P + 1) / 4

    private val secureRandom = SecureRandom()
    private val pubKeyCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val privPointCache = java.util.concurrent.ConcurrentHashMap<String, ECPoint>()

    data class ECPoint(val x: BigInteger, val y: BigInteger) {
        val isEvenY: Boolean get() = !y.testBit(0)
    }

    fun generatePrivateKeyHex(): String {
        while (true) {
            val bytes = ByteArray(32)
            secureRandom.nextBytes(bytes)
            val d = BigInteger(1, bytes)
            if (d > BigInteger.ZERO && d < N) {
                return bytes.toHex()
            }
        }
    }

    fun getPublicKeyHex(privKeyHex: String): String {
        val key = privKeyHex.trim().lowercase()
        pubKeyCache[key]?.let { return it }
        val p = getPublicKeyPoint(key)
        val hex = bigIntTo32Bytes(p.x).toHex()
        if (pubKeyCache.size < 32) pubKeyCache[key] = hex
        return hex
    }

    private fun getPublicKeyPoint(privKeyHex: String): ECPoint {
        val key = privKeyHex.trim().lowercase()
        privPointCache[key]?.let { return it }
        val d = BigInteger(1, key.hexToBytes())
        require(d > BigInteger.ZERO && d < N) { "Invalid secp256k1 private key" }
        val p = pointMul(G, d) ?: error("Invalid public key point")
        if (privPointCache.size < 32) privPointCache[key] = p
        return p
    }

    /**
     * BIP-340 Schnorr signature over a 32-byte message.
     */
    fun schnorrSign(msg32: ByteArray, privKey32: ByteArray, auxRand32: ByteArray? = null): ByteArray {
        require(msg32.size == 32) { "Message must be 32 bytes" }
        require(privKey32.size == 32) { "Private key must be 32 bytes" }

        val dPrime = BigInteger(1, privKey32)
        require(dPrime > BigInteger.ZERO && dPrime < N) { "Private key out of range" }

        val p = getPublicKeyPoint(privKey32.toHex())
        val d = if (p.isEvenY) dPrime else N.subtract(dPrime)

        val aux = auxRand32 ?: ByteArray(32).also { secureRandom.nextBytes(it) }
        require(aux.size == 32) { "Aux randomness must be 32 bytes" }

        val t = xorBytes(bigIntTo32Bytes(d), taggedHash("BIP0340/aux", aux))
        val pxBytes = bigIntTo32Bytes(p.x)
        val rand = taggedHash("BIP0340/nonce", t + pxBytes + msg32)
        val kPrime = BigInteger(1, rand).mod(N)
        require(kPrime != BigInteger.ZERO) { "Nonce k' is zero" }

        val rPoint = pointMul(G, kPrime) ?: error("Nonce point failed")
        val k = if (rPoint.isEvenY) kPrime else N.subtract(kPrime)
        val rxBytes = bigIntTo32Bytes(rPoint.x)

        val e = BigInteger(1, taggedHash("BIP0340/challenge", rxBytes + pxBytes + msg32)).mod(N)
        val s = k.add(e.multiply(d)).mod(N)
        return rxBytes + bigIntTo32Bytes(s)
    }

    /**
     * BIP-340 Schnorr signature verification.
     */
    fun schnorrVerify(msg32: ByteArray, pubKey32: ByteArray, sig64: ByteArray): Boolean {
        if (msg32.size != 32 || pubKey32.size != 32 || sig64.size != 64) return false
        val p = liftX(BigInteger(1, pubKey32)) ?: return false
        val r = BigInteger(1, sig64.copyOfRange(0, 32))
        val s = BigInteger(1, sig64.copyOfRange(32, 64))
        if (r >= P || s >= N) return false

        val e = BigInteger(1, taggedHash("BIP0340/challenge", sig64.copyOfRange(0, 32) + pubKey32 + msg32)).mod(N)
        val sG = pointMul(G, s)
        val negEP = pointMul(p, N.subtract(e).mod(N))
        val rPoint = pointAdd(sG, negEP) ?: return false
        return rPoint.isEvenY && rPoint.x == r
    }

    /**
     * Creates a signed NIP-01 Nostr Event.
     */
    fun createSignedEvent(
        privKeyHex: String,
        kind: Int,
        tags: List<List<String>>,
        content: String,
        createdAtSec: Long = System.currentTimeMillis() / 1000L
    ): NostrEvent {
        val pubkeyHex = getPublicKeyHex(privKeyHex)
        val serialized = serializeForId(pubkeyHex, createdAtSec, kind, tags, content)
        val idBytes = sha256(serialized.toByteArray(StandardCharsets.UTF_8))
        val idHex = idBytes.toHex()
        val sigBytes = schnorrSign(idBytes, privKeyHex.hexToBytes())
        return NostrEvent(
            id = idHex,
            pubkey = pubkeyHex,
            createdAt = createdAtSec,
            kind = kind,
            tags = tags,
            content = content,
            sig = sigBytes.toHex()
        )
    }

    fun verifyEvent(event: NostrEvent): Boolean {
        return try {
            val serialized = serializeForId(event.pubkey, event.createdAt, event.kind, event.tags, event.content)
            val expectedIdBytes = sha256(serialized.toByteArray(StandardCharsets.UTF_8))
            if (!expectedIdBytes.toHex().equals(event.id, ignoreCase = true)) return false
            schnorrVerify(expectedIdBytes, event.pubkey.hexToBytes(), event.sig.hexToBytes())
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Strict NIP-01 canonical JSON serialization:
     * [0,<pubkey>,<created_at>,<kind>,<tags>,<content>]
     * Does NOT escape forward slashes, strictly follows RFC 8259 minimal escaping.
     */
    fun serializeForId(
        pubkeyHex: String,
        createdAt: Long,
        kind: Int,
        tags: List<List<String>>,
        content: String
    ): String {
        val sb = StringBuilder(256)
        sb.append("[0,")
        appendJsonString(sb, pubkeyHex)
        sb.append(',').append(createdAt)
        sb.append(',').append(kind)
        sb.append(",[")
        tags.forEachIndexed { ti, tag ->
            if (ti > 0) sb.append(',')
            sb.append('[')
            tag.forEachIndexed { ii, item ->
                if (ii > 0) sb.append(',')
                appendJsonString(sb, item)
            }
            sb.append(']')
        }
        sb.append("],")
        appendJsonString(sb, content)
        sb.append(']')
        return sb.toString()
    }

    private fun appendJsonString(sb: StringBuilder, value: String) {
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append("\\u%04x".format(ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
    }

    private fun liftX(x: BigInteger): ECPoint? {
        if (x < BigInteger.ZERO || x >= P) return null
        val c = x.modPow(THREE, P).add(SEVEN).mod(P)
        val y = c.modPow(SQRT_EXP, P)
        if (y.modPow(TWO, P) != c) return null
        val evenY = if (!y.testBit(0)) y else P.subtract(y)
        return ECPoint(x, evenY)
    }

    private fun pointAdd(p1: ECPoint?, p2: ECPoint?): ECPoint? {
        if (p1 == null) return p2
        if (p2 == null) return p1
        if (p1.x == p2.x) {
            if (p1.y != p2.y || p1.y == BigInteger.ZERO) return null
            // Point doubling
            val slope = THREE.multiply(p1.x).multiply(p1.x).mod(P)
                .multiply(TWO.multiply(p1.y).modInverse(P)).mod(P)
            val x3 = slope.multiply(slope).subtract(TWO.multiply(p1.x)).mod(P)
            val y3 = slope.multiply(p1.x.subtract(x3)).subtract(p1.y).mod(P)
            return ECPoint(x3, y3)
        }
        val slope = p2.y.subtract(p1.y).mod(P)
            .multiply(p2.x.subtract(p1.x).mod(P).modInverse(P)).mod(P)
        val x3 = slope.multiply(slope).subtract(p1.x).subtract(p2.x).mod(P)
        val y3 = slope.multiply(p1.x.subtract(x3)).subtract(p1.y).mod(P)
        return ECPoint(x3, y3)
    }

    private fun pointMul(point: ECPoint, scalar: BigInteger): ECPoint? {
        var result: ECPoint? = null
        var addend: ECPoint? = point
        var k = scalar
        while (k > BigInteger.ZERO) {
            if (k.testBit(0)) {
                result = pointAdd(result, addend)
            }
            addend = pointAdd(addend, addend)
            k = k.shiftRight(1)
        }
        return result
    }

    private fun taggedHash(tag: String, msg: ByteArray): ByteArray {
        val tagHash = sha256(tag.toByteArray(StandardCharsets.UTF_8))
        return sha256(tagHash + tagHash + msg)
    }

    private fun sha256(input: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(input)

    private fun xorBytes(a: ByteArray, b: ByteArray): ByteArray {
        val out = ByteArray(a.size)
        for (i in a.indices) out[i] = (a[i].toInt() xor b[i].toInt()).toByte()
        return out
    }

    private fun bigIntTo32Bytes(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        val out = ByteArray(32)
        if (raw.size >= 32) {
            System.arraycopy(raw, raw.size - 32, out, 0, 32)
        } else {
            System.arraycopy(raw, 0, out, 32 - raw.size, raw.size)
        }
        return out
    }

    fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    fun String.hexToBytes(): ByteArray {
        val clean = trim()
        require(clean.length % 2 == 0) { "Odd hex string length" }
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}
