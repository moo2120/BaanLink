package com.baanlink.app.media

/**
 * Self-contained 4-bit IMA-ADPCM audio codec (4:1 compression).
 * At 8,000 Hz mono: 250ms (2,000 PCM samples = 4,000 bytes) compresses to 1,003 bytes (~1 KB),
 * enabling low-latency real-time Walkie-Talkie streaming over BOTH Bluetooth LE and GNC.
 *
 * Each packet starts with a 3-byte state header [predictorLo, predictorHi, stepIndex]
 * so any dropped packet never corrupts subsequent audio chunks.
 */
object ImaAdpcmCodec {
    private val INDEX_TABLE = intArrayOf(
        -1, -1, -1, -1, 2, 4, 6, 8,
        -1, -1, -1, -1, 2, 4, 6, 8
    )

    private val STEP_TABLE = intArrayOf(
        7, 8, 9, 10, 11, 12, 13, 14, 16, 17,
        19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
        50, 55, 60, 66, 73, 80, 88, 97, 107, 118,
        130, 143, 157, 173, 190, 209, 230, 253, 279, 307,
        337, 371, 408, 449, 494, 544, 598, 658, 724, 796,
        876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
        2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358,
        5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
        15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767
    )

    fun encode(pcm: ShortArray, sampleCount: Int = pcm.size): ByteArray {
        if (sampleCount <= 0) return ByteArray(0)
        val remaining = sampleCount - 1
        val out = ByteArray(3 + (remaining + 1) / 2)

        var predictor = pcm[0].toInt()
        var index = 0

        out[0] = (predictor and 0xFF).toByte()
        out[1] = ((predictor ushr 8) and 0xFF).toByte()
        out[2] = index.toByte()

        var outPos = 3
        var highNibble = false
        var currentByte = 0

        for (i in 1 until sampleCount) {
            val step = STEP_TABLE[index]
            var diff = pcm[i].toInt() - predictor
            var code = 0
            if (diff < 0) {
                code = 8
                diff = -diff
            }

            var vpDiff = step shr 3
            if (diff >= step) {
                code = code or 4
                diff -= step
                vpDiff += step
            }
            if (diff >= (step shr 1)) {
                code = code or 2
                diff -= (step shr 1)
                vpDiff += (step shr 1)
            }
            if (diff >= (step shr 2)) {
                code = code or 1
                vpDiff += (step shr 2)
            }

            predictor = if ((code and 8) != 0) predictor - vpDiff else predictor + vpDiff
            predictor = predictor.coerceIn(-32768, 32767)

            index = (index + INDEX_TABLE[code]).coerceIn(0, 88)

            if (!highNibble) {
                currentByte = code and 0x0F
                highNibble = true
            } else {
                currentByte = currentByte or ((code and 0x0F) shl 4)
                out[outPos++] = currentByte.toByte()
                highNibble = false
            }
        }
        if (highNibble && outPos < out.size) {
            out[outPos] = currentByte.toByte()
        }
        return out
    }

    fun decode(adpcm: ByteArray): ShortArray {
        if (adpcm.size < 3) return ShortArray(0)
        var predictor = ((adpcm[1].toInt() shl 8) or (adpcm[0].toInt() and 0xFF)).toShort().toInt()
        var index = (adpcm[2].toInt() and 0xFF).coerceIn(0, 88)

        val numNibbles = (adpcm.size - 3) * 2
        val out = ShortArray(1 + numNibbles)
        out[0] = predictor.toShort()

        var outPos = 1
        for (i in 3 until adpcm.size) {
            val byteVal = adpcm[i].toInt() and 0xFF
            for (shift in intArrayOf(0, 4)) {
                val code = (byteVal ushr shift) and 0x0F
                val step = STEP_TABLE[index]
                var vpDiff = step shr 3
                if ((code and 4) != 0) vpDiff += step
                if ((code and 2) != 0) vpDiff += (step shr 1)
                if ((code and 1) != 0) vpDiff += (step shr 2)

                predictor = if ((code and 8) != 0) predictor - vpDiff else predictor + vpDiff
                predictor = predictor.coerceIn(-32768, 32767)
                index = (index + INDEX_TABLE[code]).coerceIn(0, 88)
                out[outPos++] = predictor.toShort()
            }
        }
        return out
    }
}
