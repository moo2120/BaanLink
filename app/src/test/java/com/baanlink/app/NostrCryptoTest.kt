package com.baanlink.app

import com.baanlink.app.crypto.NostrCrypto
import com.baanlink.app.crypto.NostrCrypto.hexToBytes
import com.baanlink.app.crypto.NostrCrypto.toHex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NostrCryptoTest {

    /**
     * Official BIP-340 Test Vector #0: verifies exact secp256k1 + Schnorr compatibility
     * required by public Nostr relays (relay.damus.io, nos.lol, relay.primal.net).
     */
    @Test
    fun bip340OfficialTestVector0() {
        val secKeyHex = "0000000000000000000000000000000000000000000000000000000000000003"
        val expectedPubKeyHex = "f9308a019258c31049344f85f89d5229b531c845836f99b08601f113bce036f9"
        val auxRandHex = "0000000000000000000000000000000000000000000000000000000000000000"
        val msgHex = "0000000000000000000000000000000000000000000000000000000000000000"
        val expectedSigHex =
            "e907831f80848d1069a5371b402410364bdf1c5f8307b0084c55f1ce2dca8215" +
                "25f66a4a85ea8b71e482a74f382d2ce5ebeee8fdb2172f477df4900d310536c0"

        assertEquals(expectedPubKeyHex, NostrCrypto.getPublicKeyHex(secKeyHex))

        val sig = NostrCrypto.schnorrSign(
            msg32 = msgHex.hexToBytes(),
            privKey32 = secKeyHex.hexToBytes(),
            auxRand32 = auxRandHex.hexToBytes()
        )
        assertEquals(expectedSigHex, sig.toHex())
        assertTrue(NostrCrypto.schnorrVerify(msgHex.hexToBytes(), expectedPubKeyHex.hexToBytes(), sig))
    }

    @Test
    fun createAndVerifyNip01Event() {
        val priv = NostrCrypto.generatePrivateKeyHex()
        val event = NostrCrypto.createSignedEvent(
            privKeyHex = priv,
            kind = 30078,
            tags = listOf(listOf("d", "msg-123"), listOf("t", "bl_familytest")),
            content = "BL1:encrypted/payload+with/slashes",
            createdAtSec = 1735200000L
        )

        assertEquals(64, event.id.length)
        assertEquals(64, event.pubkey.length)
        assertEquals(128, event.sig.length)
        assertTrue(NostrCrypto.verifyEvent(event))

        // Tampering with content must invalidate signature/id verification
        val tampered = event.copy(content = "BL1:tampered")
        assertFalse(NostrCrypto.verifyEvent(tampered))

        // Cached pubkey derivation must stay deterministic across repeated signs
        val event2 = NostrCrypto.createSignedEvent(
            privKeyHex = priv,
            kind = 30078,
            tags = listOf(listOf("d", "msg-124"), listOf("t", "bl_familytest")),
            content = "BL1:second",
            createdAtSec = 1735200001L
        )
        assertEquals(event.pubkey, event2.pubkey)
        assertTrue(NostrCrypto.verifyEvent(event2))
    }
}
