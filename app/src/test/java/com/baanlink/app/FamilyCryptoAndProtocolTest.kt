package com.baanlink.app

import com.baanlink.app.crypto.FamilyCrypto
import com.baanlink.app.media.ImaAdpcmCodec
import com.baanlink.app.model.FamilyPacket
import com.baanlink.app.model.InventoryItem
import com.baanlink.app.model.MeshFrame
import com.baanlink.app.model.PacketType
import com.baanlink.app.model.PttAudioPacket
import com.baanlink.app.service.AppUpdateManager
import com.baanlink.app.transport.BleChunker
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class FamilyCryptoAndProtocolTest {

    @Test
    fun encryptAndDecryptDirectAndGroupPackets() {
        val key = FamilyCrypto.generateFamilyKeyBase64()
        val groupId = FamilyCrypto.deriveGroupId(key)
        val dmPacket = FamilyPacket(
            messageId = "msg-dm-001",
            groupId = groupId,
            senderId = "dev-dad",
            senderName = "พ่อ",
            targetId = "dev-mom",
            targetName = "แม่",
            type = PacketType.TEXT,
            text = "ข้อความส่วนตัวถึงแม่",
            timestampMs = 1735200000000L,
            ttl = 7
        )

        val env1 = FamilyCrypto.encryptPacket(dmPacket, key)
        val env2 = FamilyCrypto.encryptPacket(dmPacket, key)

        assertTrue(env1.startsWith("BL1:"))
        assertNotEquals(env1, env2)

        val decrypted = FamilyCrypto.decryptPacket(env1, key)
        assertNotNull(decrypted)
        assertEquals(dmPacket, decrypted)
        assertTrue(decrypted!!.isDirectMessage)
        assertEquals("dev-mom", decrypted.targetId)

        val wrongKey = FamilyCrypto.generateFamilyKeyBase64()
        assertNull(FamilyCrypto.decryptPacket(env1, wrongKey))
    }

    @Test
    fun encryptAndDecryptPttWalkieTalkiePacket() {
        val key = FamilyCrypto.generateFamilyKeyBase64()
        val ptt = PttAudioPacket(
            sessionId = "sess-01",
            seq = 3,
            senderId = "dev-dad",
            senderName = "พ่อ",
            targetId = "dev-mom",
            adpcmBase64 = "AQIDBA==",
            isEnd = false
        )
        val env = FamilyCrypto.encryptPtt(ptt, key)
        assertTrue(env.startsWith("BLP1:"))
        val dec = FamilyCrypto.decryptPtt(env, key)
        assertEquals(ptt, dec)
        assertNull(FamilyCrypto.decryptPtt(env, FamilyCrypto.generateFamilyKeyBase64()))
    }

    @Test
    fun inviteUriEncodeAndDecodeThaiFamilyName() {
        val key = FamilyCrypto.generateFamilyKeyBase64()
        val legacyUri = FamilyCrypto.buildInviteUri("บ้านสุขสันต์", key)
        val parsedLegacy = FamilyCrypto.parseInviteUri(legacyUri)

        assertNotNull(parsedLegacy)
        assertEquals("บ้านสุขสันต์", parsedLegacy!!.familyName)
        assertEquals(key, parsedLegacy.familyKeyBase64)
        assertEquals(FamilyCrypto.deriveGroupId(key), parsedLegacy.groupId)
        assertEquals("", parsedLegacy.adminDeviceId)

        val adminUri = FamilyCrypto.buildInviteUri("บ้านสุขสันต์", key, adminDeviceId = "dev-admin-01")
        val parsedAdmin = FamilyCrypto.parseInviteUri(adminUri)

        assertNotNull(parsedAdmin)
        assertEquals("บ้านสุขสันต์", parsedAdmin!!.familyName)
        assertEquals("dev-admin-01", parsedAdmin.adminDeviceId)
        assertNull(FamilyCrypto.parseInviteUri("https://example.com"))
    }

    @Test
    fun memberRemovedControlPacketRoundTrip() {
        val key = FamilyCrypto.generateFamilyKeyBase64()
        val groupId = FamilyCrypto.deriveGroupId(key)
        val removePkt = FamilyPacket(
            messageId = "rm-001",
            groupId = groupId,
            senderId = "dev-admin-01",
            senderName = "พ่อ",
            targetId = "dev-old-phone",
            targetName = "เครื่องเก่า",
            type = PacketType.MEMBER_REMOVED,
            timestampMs = 1735200100000L,
            ttl = 8
        )

        val env = FamilyCrypto.encryptPacket(removePkt, key)
        val dec = FamilyCrypto.decryptPacket(env, key)

        assertNotNull(dec)
        assertEquals(removePkt, dec)
        assertEquals(PacketType.MEMBER_REMOVED, dec!!.type)
        assertFalse(dec.isDirectMessage)
        assertFalse(dec.type.isHeavyMedia)
        assertEquals("dev-old-phone", dec.targetId)
    }

    @Test
    fun clearChatAdminControlPacketRoundTrip() {
        val key = FamilyCrypto.generateFamilyKeyBase64()
        val groupId = FamilyCrypto.deriveGroupId(key)
        val clearPkt = FamilyPacket(
            messageId = "clr-001",
            groupId = groupId,
            senderId = "dev-admin-01",
            senderName = "พ่อ",
            type = PacketType.CLEAR_CHAT,
            text = "เครื่องหลักล้างข้อความทั้งหมดในวงครอบครัว",
            timestampMs = 1735200200000L,
            ttl = 7
        )

        val env = FamilyCrypto.encryptPacket(clearPkt, key)
        val dec = FamilyCrypto.decryptPacket(env, key)

        assertNotNull(dec)
        assertEquals(clearPkt, dec)
        assertEquals(PacketType.CLEAR_CHAT, dec!!.type)
        assertFalse(dec.isDirectMessage)
        assertFalse(dec.type.isHeavyMedia)
    }

    @Test
    fun inviteUriExtractedFromPlainTextAndRemoteUrlDetected() {
        val key = FamilyCrypto.generateFamilyKeyBase64()
        val uri = FamilyCrypto.buildInviteUri("บ้านสุขใจ", key, adminDeviceId = "dev-host-1")
        val wrappedPlainText = """
            สวัสดีทุกคน กดคัดลอกข้อความนี้ไปวางใน BaanLink ได้เลยนะ
            $uri
            ขอบคุณครับ
        """.trimIndent()

        val parsed = FamilyCrypto.parseInviteUri(wrappedPlainText)
        assertNotNull(parsed)
        assertEquals("บ้านสุขใจ", parsed!!.familyName)
        assertEquals(key, parsed.familyKeyBase64)
        assertEquals("dev-host-1", parsed.adminDeviceId)

        assertEquals(
            "https://example.com/family/baanlink-invite.txt",
            FamilyCrypto.extractRemoteHttpUrl("ลิ้งก์เชิญ: https://example.com/family/baanlink-invite.txt.")
        )
    }

    @Test
    fun groupRenamedAndProfileUpdatePacketsWithIconRoundTrip() {
        val key = FamilyCrypto.generateFamilyKeyBase64()
        val groupId = FamilyCrypto.deriveGroupId(key)

        val renamePkt = FamilyPacket(
            messageId = "ren-001",
            groupId = groupId,
            senderId = "dev-admin-01",
            senderName = "พ่อ",
            senderIcon = "HOME",
            type = PacketType.GROUP_RENAMED,
            text = "บ้านอบอุ่น 2026",
            timestampMs = 1735200300000L
        )
        val decRename = FamilyCrypto.decryptPacket(FamilyCrypto.encryptPacket(renamePkt, key), key)
        assertEquals(renamePkt, decRename)
        assertFalse(decRename!!.isDirectMessage)

        val profilePkt = FamilyPacket(
            messageId = "prof-001",
            groupId = groupId,
            senderId = "dev-mom-02",
            senderName = "แม่",
            senderIcon = "FLORIST",
            type = PacketType.PROFILE_UPDATE,
            timestampMs = 1735200400000L
        )
        val decProfile = FamilyCrypto.decryptPacket(FamilyCrypto.encryptPacket(profilePkt, key), key)
        assertEquals(profilePkt, decProfile)
        assertEquals("FLORIST", decProfile!!.senderIcon)
        assertFalse(decProfile.isDirectMessage)

        val helloWithIcon = MeshFrame.Hello("dev-mom-02", "แม่", "FLORIST")
        assertEquals(helloWithIcon, MeshFrame.fromJson(helloWithIcon.toJson()))

        val helloWithAdminHash = MeshFrame.Hello("dev-host-01", "พ่อ", "HOME", "0123456789abcdef0123456789abcdef")
        assertEquals(helloWithAdminHash, MeshFrame.fromJson(helloWithAdminHash.toJson()))

        val adminRenameMemberPkt = FamilyPacket(
            messageId = "rename_dev-mom-02_1735200500000",
            groupId = groupId,
            senderId = "dev-admin-01",
            senderName = "พ่อ",
            targetId = "dev-mom-02",
            targetName = "คุณแม่",
            type = PacketType.PROFILE_UPDATE,
            timestampMs = 1735200500000L
        )
        val decAdminRename = FamilyCrypto.decryptPacket(FamilyCrypto.encryptPacket(adminRenameMemberPkt, key), key)
        assertEquals(adminRenameMemberPkt, decAdminRename)
        assertEquals("dev-mom-02", decAdminRename!!.targetId)
        assertEquals("คุณแม่", decAdminRename.targetName)
        assertFalse(decAdminRename.isDirectMessage)

        assertEquals(9, com.baanlink.app.model.AppFontFamilyPreset.entries.size)
        assertEquals(
            com.baanlink.app.model.AppFontFamilyPreset.SARABUN,
            com.baanlink.app.model.AppFontFamilyPreset.fromName(null)
        )
        assertEquals(
            com.baanlink.app.model.AppFontFamilyPreset.BAI_JAMJUREE,
            com.baanlink.app.model.AppFontFamilyPreset.fromName("BAI_JAMJUREE")
        )
        assertEquals(
            com.baanlink.app.model.AppFontFamilyPreset.K2D,
            com.baanlink.app.model.AppFontFamilyPreset.fromName("K2D")
        )
    }

    @Test
    fun backupRelayPoolIsDistinctAndValidWss() {
        val primaries = com.baanlink.app.data.FamilyPrefs.DEFAULT_RELAYS
        val backups = com.baanlink.app.data.FamilyPrefs.BACKUP_RELAYS
        assertEquals(3, primaries.size)
        assertTrue(backups.size >= 5)
        val combined = (primaries + backups).distinct()
        assertEquals(primaries.size + backups.size, combined.size)
        assertTrue(combined.all { it.startsWith("wss://") })
        assertFalse(combined.any { it.contains("offchain.pub") || it.contains("nostr.bitcoiner.social") })
    }

    @Test
    fun adminRecoveryUriRoundTripAndMemberInviteNeverLeaksSecret() {
        val key = FamilyCrypto.generateFamilyKeyBase64()
        val adminSecret = FamilyCrypto.generateAdminSecretBase64()
        val adminHash = FamilyCrypto.deriveAdminSecretHash(adminSecret)
        assertEquals(32, adminHash.length)

        val memberInviteUri = FamilyCrypto.buildInviteUri(
            familyName = "บ้านสุขใจ",
            familyKeyBase64 = key,
            adminDeviceId = "dev-host-s23",
            adminSecretHash = adminHash
        )
        assertFalse("Member invite must NEVER contain adminSecret", memberInviteUri.contains(adminSecret))
        assertNull("Member invite must NOT parse as admin recovery", FamilyCrypto.parseAdminRecoveryUri(memberInviteUri))
        val parsedMember = FamilyCrypto.parseInviteUri(memberInviteUri)
        assertNotNull(parsedMember)
        assertEquals("dev-host-s23", parsedMember!!.adminDeviceId)
        assertEquals(adminHash, parsedMember.adminSecretHash)

        val adminRecoveryUri = FamilyCrypto.buildAdminRecoveryUri(
            familyName = "บ้านสุขใจ",
            familyKeyBase64 = key,
            adminDeviceId = "dev-host-s23",
            adminSecretBase64 = adminSecret,
            nickname = "พ่อ",
            avatarIcon = "HOME"
        )
        assertTrue(adminRecoveryUri.startsWith("baanlink://admin-v1?"))
        val wrappedText = "สำรองเจ้าบ้าน:\n$adminRecoveryUri\nห้ามแชร์"
        val parsedRecovery = FamilyCrypto.parseAdminRecoveryUri(wrappedText)
        assertNotNull(parsedRecovery)
        assertEquals("บ้านสุขใจ", parsedRecovery!!.familyName)
        assertEquals(key, parsedRecovery.familyKeyBase64)
        assertEquals("dev-host-s23", parsedRecovery.adminDeviceId)
        assertEquals(adminSecret, parsedRecovery.adminSecretBase64)
        assertEquals(adminHash, parsedRecovery.adminSecretHash)
        assertEquals("พ่อ", parsedRecovery.nickname)
        assertEquals("HOME", parsedRecovery.avatarIcon)
    }

    @Test
    fun controlPacketClassificationProtectsSyncLoopPrevention() {
        assertTrue(com.baanlink.app.data.MessageDatabase.isControlType(PacketType.CLEAR_CHAT))
        assertTrue(com.baanlink.app.data.MessageDatabase.isControlType(PacketType.PROFILE_UPDATE))
        assertTrue(com.baanlink.app.data.MessageDatabase.isControlType(PacketType.GROUP_RENAMED))
        assertTrue(com.baanlink.app.data.MessageDatabase.isControlType(PacketType.MEMBER_REMOVED))
        assertFalse(com.baanlink.app.data.MessageDatabase.isControlType(PacketType.TEXT))
        assertFalse(com.baanlink.app.data.MessageDatabase.isControlType(PacketType.SOS))
        assertFalse(com.baanlink.app.data.MessageDatabase.isControlType(PacketType.SAFE))
        assertFalse(com.baanlink.app.data.MessageDatabase.isControlType(PacketType.IMAGE))
        assertFalse(com.baanlink.app.data.MessageDatabase.isControlType(PacketType.VOICE))
    }

    @Test
    fun meshFramesIncludingPingTypedInventoryAndPtt() {
        val hello = MeshFrame.Hello("dev-123", "แม่")
        assertEquals(hello, MeshFrame.fromJson(hello.toJson()))

        val ping = MeshFrame.Ping(1735200000000L)
        assertEquals(ping, MeshFrame.fromJson(ping.toJson()))

        val inv = MeshFrame.Inventory(
            listOf(
                InventoryItem("id-sos", PacketType.SOS),
                InventoryItem("id-img", PacketType.IMAGE)
            )
        )
        assertEquals(inv, MeshFrame.fromJson(inv.toJson()))
        assertTrue(PacketType.IMAGE.isHeavyMedia)
        assertFalse(PacketType.SOS.isHeavyMedia)

        val req = MeshFrame.Request(listOf("id-sos"))
        assertEquals(req, MeshFrame.fromJson(req.toJson()))

        val pkt = MeshFrame.EncryptedPacket("id-sos", "BL1:abc", 5)
        assertEquals(pkt, MeshFrame.fromJson(pkt.toJson()))

        val ptt = MeshFrame.EncryptedPtt("BLP1:xyz")
        assertEquals(ptt, MeshFrame.fromJson(ptt.toJson()))
    }

    @Test
    fun bleChunkerHandlesDefaultMtuAndLargePayload() {
        val payload = ByteArray(4096) { (it * 31).toByte() }
        val chunksSmall = BleChunker.split(payload, maxCharacteristicBytes = 20)
        assertTrue(chunksSmall.size > 300)

        val reassembler = BleChunker.Reassembler()
        var result: ByteArray? = null
        for (chunk in chunksSmall.reversed()) {
            val done = reassembler.feed("peerA", chunk)
            if (done != null) result = done
        }
        assertNotNull(result)
        assertArrayEquals(payload, result)
    }

    @Test
    fun imaAdpcmCodecCompressesFourToOneWithCleanReconstruction() {
        val samples = 2000
        val pcm = ShortArray(samples) { i ->
            (sin(2.0 * PI * 440.0 * i / 8000.0) * 14000.0).toInt().toShort()
        }
        val encoded = ImaAdpcmCodec.encode(pcm)
        assertTrue("Encoded size should be <= 1010 bytes, was ${encoded.size}", encoded.size <= 1010)

        val decoded = ImaAdpcmCodec.decode(encoded)
        assertTrue(decoded.size >= samples)

        var totalErr = 0L
        for (i in 0 until samples) {
            totalErr += abs(pcm[i].toInt() - decoded[i].toInt())
        }
        val meanErr = totalErr.toDouble() / samples
        assertFalse("ADPCM distortion too high: $meanErr", meanErr > 1200.0)
    }

    @Test
    fun githubAutoUpdaterSemVerAndReleaseParsing() {
        assertTrue(AppUpdateManager.isNewerVersion("1.0.1", "1.0.0"))
        assertTrue(AppUpdateManager.isNewerVersion("v1.1.0", "1.0.9"))
        assertTrue(AppUpdateManager.isNewerVersion("emergency-comm-v2.0.0", "1.9.9"))
        assertFalse(AppUpdateManager.isNewerVersion("1.0.0", "1.0.0"))
        assertFalse(AppUpdateManager.isNewerVersion("0.9.9", "1.0.0"))

        val mockReleasesJson = """
            [
              {
                "tag_name": "emergency-comm-v1.0.1",
                "draft": false,
                "prerelease": false,
                "body": "แก้ไขบั๊กและประหยัดแบตมากขึ้น",
                "assets": [
                  {
                    "name": "BaanLink-v1.0.1.apk",
                    "size": 19500000,
                    "browser_download_url": "https://github.com/moo2120/BaanLink/releases/download/v1.0.1/BaanLink-v1.0.1.apk"
                  }
                ]
              }
            ]
        """.trimIndent()

        val parsed = AppUpdateManager.parseLatestApkRelease(mockReleasesJson)
        assertNotNull(parsed)
        assertEquals("1.0.1", parsed!!.versionName)
        assertEquals("emergency-comm-v1.0.1", parsed.tagName)
        assertTrue(parsed.apkDownloadUrl.endsWith("BaanLink-v1.0.1.apk"))
    }

    @Test
    fun oemStandbyProfileDetectionCoversThailandBrands() {
        val honor = com.baanlink.app.service.OemPowerHelper.detectProfile("HONOR", "HONOR")
        assertEquals(com.baanlink.app.service.OemVendor.HONOR, honor.vendor)
        assertTrue(honor.needsExtraOemStep)

        val xiaomi = com.baanlink.app.service.OemPowerHelper.detectProfile("Xiaomi", "Redmi")
        assertEquals(com.baanlink.app.service.OemVendor.XIAOMI, xiaomi.vendor)
        assertTrue(xiaomi.needsExtraOemStep)

        val oppo = com.baanlink.app.service.OemPowerHelper.detectProfile("OPPO", "realme")
        assertEquals(com.baanlink.app.service.OemVendor.OPPO_REALME_ONEPLUS, oppo.vendor)
        assertTrue(oppo.needsExtraOemStep)

        val vivo = com.baanlink.app.service.OemPowerHelper.detectProfile("vivo", "iQOO")
        assertEquals(com.baanlink.app.service.OemVendor.VIVO, vivo.vendor)
        assertTrue(vivo.needsExtraOemStep)

        val samsung = com.baanlink.app.service.OemPowerHelper.detectProfile("samsung", "samsung")
        assertEquals(com.baanlink.app.service.OemVendor.SAMSUNG, samsung.vendor)
        assertTrue(samsung.needsExtraOemStep)

        val tecno = com.baanlink.app.service.OemPowerHelper.detectProfile("TECNO", "TECNO")
        assertEquals(com.baanlink.app.service.OemVendor.TRANSSION_TECNO_INFINIX_ITEL, tecno.vendor)
        assertTrue(tecno.needsExtraOemStep)

        val asus = com.baanlink.app.service.OemPowerHelper.detectProfile("asus", "asus")
        assertEquals(com.baanlink.app.service.OemVendor.ASUS, asus.vendor)
        assertTrue(asus.needsExtraOemStep)

        val sony = com.baanlink.app.service.OemPowerHelper.detectProfile("Sony", "Sony")
        assertEquals(com.baanlink.app.service.OemVendor.SONY, sony.vendor)
        assertTrue(sony.needsExtraOemStep)

        val localBrand = com.baanlink.app.service.OemPowerHelper.detectProfile("LAVA", "AIS")
        assertEquals(com.baanlink.app.service.OemVendor.STANDARD_ANDROID, localBrand.vendor)
        assertFalse(localBrand.needsExtraOemStep)
    }

    @Test
    fun bleBeaconMfgPayloadMatchesSameGroupOnly() {
        val payload = com.baanlink.app.transport.BleDirectMeshManager.buildBeaconMfgPayload(
            groupId = "fam-group-alpha",
            deviceId = "dev-honor-v3"
        )
        assertEquals(4, payload.size)
        assertTrue(com.baanlink.app.transport.BleDirectMeshManager.matchesGroupTag(payload, "fam-group-alpha"))
        assertFalse(com.baanlink.app.transport.BleDirectMeshManager.matchesGroupTag(payload, "fam-group-other"))
        val decodedTag = ((payload[2].toInt() and 0xFF) shl 8) or (payload[3].toInt() and 0xFF)
        assertEquals(
            com.baanlink.app.transport.BleDirectMeshManager.computeDeviceTag("dev-honor-v3"),
            decodedTag
        )
    }

    @Test
    fun walkieTalkieAutoVolumeMaximizesSpeakerAndProtectsHeadsetEars() {
        // Loudspeaker: always boosts to 100% max volume
        assertEquals(15, com.baanlink.app.media.WalkieTalkieEngine.computeTargetPttVolume(3, 15, headsetConnected = false))
        assertEquals(15, com.baanlink.app.media.WalkieTalkieEngine.computeTargetPttVolume(0, 15, headsetConnected = false))
        // Headset connected: boosts up to safe 70% cap (10/15), never blasts 100%
        assertEquals(10, com.baanlink.app.media.WalkieTalkieEngine.computeTargetPttVolume(3, 15, headsetConnected = true))
        // Headset connected when already louder than 70%: never lowers current volume
        assertEquals(13, com.baanlink.app.media.WalkieTalkieEngine.computeTargetPttVolume(13, 15, headsetConnected = true))
    }

    @Test
    fun bleBackgroundBatchingAndNotificationRelayCollapseWorkSafely() {
        assertEquals(
            com.baanlink.app.transport.BleDirectMeshManager.BACKGROUND_SCAN_REPORT_DELAY_MS,
            com.baanlink.app.transport.BleDirectMeshManager.computeScanReportDelayMs(
                isBackgroundMode = true,
                useSoftwareFallback = false,
                offloadedBatchingSupported = true,
                batchingUnsupportedFallback = false
            )
        )
        // Foreground, unsupported hardware, or fallback must always stay instant (0ms)
        assertEquals(
            0L,
            com.baanlink.app.transport.BleDirectMeshManager.computeScanReportDelayMs(
                isBackgroundMode = false,
                useSoftwareFallback = false,
                offloadedBatchingSupported = true,
                batchingUnsupportedFallback = false
            )
        )
        assertEquals(
            0L,
            com.baanlink.app.transport.BleDirectMeshManager.computeScanReportDelayMs(
                isBackgroundMode = true,
                useSoftwareFallback = false,
                offloadedBatchingSupported = false,
                batchingUnsupportedFallback = false
            )
        )
        assertEquals(
            0L,
            com.baanlink.app.transport.BleDirectMeshManager.computeScanReportDelayMs(
                isBackgroundMode = true,
                useSoftwareFallback = false,
                offloadedBatchingSupported = true,
                batchingUnsupportedFallback = true
            )
        )
        // Background notification collapses 3 -> 2 -> 1 to 1 so relay jitter never wakes NotificationManager
        assertEquals(1, com.baanlink.app.service.MeshForegroundService.effectiveNotificationRelayCount(3, true))
        assertEquals(1, com.baanlink.app.service.MeshForegroundService.effectiveNotificationRelayCount(1, true))
        assertEquals(0, com.baanlink.app.service.MeshForegroundService.effectiveNotificationRelayCount(0, true))
        assertEquals(2, com.baanlink.app.service.MeshForegroundService.effectiveNotificationRelayCount(2, false))
    }

    @Test
    fun memberDualLayerOnlineStatusPrioritizesNearbyOverInternet() {
        val nearby = com.baanlink.app.model.FamilyMember("d1", "พ่อ", 1000L, isNearbyOnline = true, isInternetOnline = true)
        assertEquals(com.baanlink.app.model.MemberOnlineStatus.NEARBY, nearby.onlineStatus)
        assertTrue(nearby.isOnlineAny)

        val internetOnly = com.baanlink.app.model.FamilyMember("d2", "แม่", 1000L, isNearbyOnline = false, isInternetOnline = true)
        assertEquals(com.baanlink.app.model.MemberOnlineStatus.INTERNET, internetOnly.onlineStatus)
        assertTrue(internetOnly.isOnlineAny)

        val offline = com.baanlink.app.model.FamilyMember("d3", "น้อง", 1000L, isNearbyOnline = false, isInternetOnline = false)
        assertEquals(com.baanlink.app.model.MemberOnlineStatus.OFFLINE, offline.onlineStatus)
        assertFalse(offline.isOnlineAny)
    }
}
