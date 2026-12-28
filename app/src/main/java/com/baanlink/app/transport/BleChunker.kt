package com.baanlink.app.transport

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pure Kotlin chunker/reassembler for sending arbitrary MeshFrames (text, DM, compressed images,
 * voice notes, and live PTT audio) over Bluetooth LE GATT characteristics.
 *
 * Wire header (8 bytes):
 * [0..1] Magic: 0x42, 0x4C ("BL")
 * [2..3] Frame ID (unsigned 16-bit)
 * [4..5] Chunk index (0-based unsigned 16-bit)
 * [6..7] Total chunks (unsigned 16-bit)
 */
object BleChunker {
    const val HEADER_SIZE = 8
    private const val MAGIC_0: Byte = 0x42
    private const val MAGIC_1: Byte = 0x4C
    private const val MAX_FRAME_CHUNKS = 2048
    private const val ASSEMBLY_TTL_MS = 20_000L

    private val frameCounter = AtomicInteger(1)

    fun split(payload: ByteArray, maxCharacteristicBytes: Int): List<ByteArray> {
        val safeChunkSize = maxCharacteristicBytes.coerceAtLeast(20)
        val dataPerChunk = (safeChunkSize - HEADER_SIZE).coerceAtLeast(12)
        val totalChunks = ((payload.size + dataPerChunk - 1) / dataPerChunk).coerceAtLeast(1)
        val frameId = frameCounter.incrementAndGet() and 0xFFFF

        val result = ArrayList<ByteArray>(totalChunks)
        for (i in 0 until totalChunks) {
            val start = i * dataPerChunk
            val end = minOf(start + dataPerChunk, payload.size)
            val sliceLen = end - start
            val packet = ByteArray(HEADER_SIZE + sliceLen)
            packet[0] = MAGIC_0
            packet[1] = MAGIC_1
            packet[2] = ((frameId ushr 8) and 0xFF).toByte()
            packet[3] = (frameId and 0xFF).toByte()
            packet[4] = ((i ushr 8) and 0xFF).toByte()
            packet[5] = (i and 0xFF).toByte()
            packet[6] = ((totalChunks ushr 8) and 0xFF).toByte()
            packet[7] = (totalChunks and 0xFF).toByte()
            if (sliceLen > 0) {
                System.arraycopy(payload, start, packet, HEADER_SIZE, sliceLen)
            }
            result.add(packet)
        }
        return result
    }

    class Reassembler {
        private data class PartialFrame(
            val total: Int,
            val chunks: Array<ByteArray?>,
            var receivedCount: Int = 0,
            val createdAtMs: Long = System.currentTimeMillis()
        )

        private val assemblies = ConcurrentHashMap<String, PartialFrame>()

        @Synchronized
        fun feed(peerKey: String, packet: ByteArray): ByteArray? {
            if (packet.size < HEADER_SIZE) return null
            if (packet[0] != MAGIC_0 || packet[1] != MAGIC_1) return null

            val frameId = ((packet[2].toInt() and 0xFF) shl 8) or (packet[3].toInt() and 0xFF)
            val seq = ((packet[4].toInt() and 0xFF) shl 8) or (packet[5].toInt() and 0xFF)
            val total = ((packet[6].toInt() and 0xFF) shl 8) or (packet[7].toInt() and 0xFF)

            if (total <= 0 || total > MAX_FRAME_CHUNKS || seq >= total) return null

            pruneStale()

            val data = packet.copyOfRange(HEADER_SIZE, packet.size)
            if (total == 1) return data

            val key = "$peerKey:$frameId:$total"
            val partial = assemblies.getOrPut(key) { PartialFrame(total, arrayOfNulls(total)) }
            if (partial.chunks[seq] == null) {
                partial.chunks[seq] = data
                partial.receivedCount++
            }

            if (partial.receivedCount == partial.total) {
                assemblies.remove(key)
                val totalBytes = partial.chunks.sumOf { it?.size ?: 0 }
                val out = ByteArray(totalBytes)
                var pos = 0
                for (chunk in partial.chunks) {
                    if (chunk != null) {
                        System.arraycopy(chunk, 0, out, pos, chunk.size)
                        pos += chunk.size
                    }
                }
                return out
            }
            return null
        }

        fun clearPeer(peerKey: String) {
            assemblies.keys.filter { it.startsWith("$peerKey:") }.forEach { assemblies.remove(it) }
        }

        private fun pruneStale() {
            val now = System.currentTimeMillis()
            assemblies.entries.removeIf { now - it.value.createdAtMs > ASSEMBLY_TTL_MS }
        }
    }
}
