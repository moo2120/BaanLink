package com.baanlink.app.media

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.location.Location
import android.location.LocationManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import kotlin.math.max
import kotlin.math.roundToInt

data class CompressedMedia(
    val base64: String,
    val mimeType: String,
    val byteSize: Int
)

data class RecordedVoice(
    val base64: String,
    val durationSec: Int,
    val byteSize: Int
)

object MediaHelper {
    private const val MAX_IMAGE_DIM = 640
    private const val MAX_IMAGE_BYTES = 36 * 1024 // ~48KB base64: fits both Nostr relays & GNC smoothly

    fun compressImageToBase64(context: Context, uri: Uri): CompressedMedia? {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, boundsOpts)
            }
            val origW = boundsOpts.outWidth
            val origH = boundsOpts.outHeight
            if (origW <= 0 || origH <= 0) return null

            var sampleSize = 1
            while (max(origW / sampleSize, origH / sampleSize) > MAX_IMAGE_DIM * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val rawBitmap = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null

            val scale = MAX_IMAGE_DIM.toFloat() / max(rawBitmap.width, rawBitmap.height).toFloat()
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    rawBitmap,
                    (rawBitmap.width * scale).roundToInt().coerceAtLeast(1),
                    (rawBitmap.height * scale).roundToInt().coerceAtLeast(1),
                    true
                ).also { rawBitmap.recycle() }
            } else {
                rawBitmap
            }

            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }

            var quality = 68
            var bytes: ByteArray
            val out = ByteArrayOutputStream()
            do {
                out.reset()
                scaled.compress(format, quality, out)
                bytes = out.toByteArray()
                quality -= 10
            } while (bytes.size > MAX_IMAGE_BYTES && quality >= 18)

            scaled.recycle()
            CompressedMedia(
                base64 = Base64.getEncoder().encodeToString(bytes),
                mimeType = "image/webp",
                byteSize = bytes.size
            )
        } catch (_: Exception) {
            null
        }
    }

    fun decodeBase64ToBitmap(base64: String): Bitmap? {
        return try {
            val bytes = Base64.getDecoder().decode(base64)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    fun getBatteryPercent(context: Context): Int? {
        return try {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?: return null
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToInt() else null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Reads best available offline GPS/network last known location.
     * Note: GPS satellite provider works even in Airplane Mode outdoors!
     */
    @SuppressLint("MissingPermission")
    fun getLastKnownLocation(context: Context): Location? {
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val providers = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            )
            var best: Location? = null
            for (provider in providers) {
                val loc = try {
                    lm.getLastKnownLocation(provider)
                } catch (_: SecurityException) {
                    null
                } catch (_: Exception) {
                    null
                }
                if (loc != null && (best == null || loc.time > best.time)) {
                    best = loc
                }
            }
            best
        } catch (_: Exception) {
            null
        }
    }
}

class VoiceNoteRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startTimeMs: Long = 0L

    fun start(): Boolean {
        stopAndDiscard()
        return try {
            val dir = File(context.cacheDir, "media").apply { mkdirs() }
            val file = File(dir, "voice_${System.currentTimeMillis()}.m4a")
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(16000)
                setAudioEncodingBitRate(16000) // ~2 KB/s: 15s voice note is ~30 KB
                setAudioChannels(1)
                setMaxDuration(15_000)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = mr
            outputFile = file
            startTimeMs = System.currentTimeMillis()
            true
        } catch (_: Exception) {
            stopAndDiscard()
            false
        }
    }

    fun stopAndEncode(): RecordedVoice? {
        val mr = recorder ?: return null
        val file = outputFile ?: return null
        val elapsedSec = (((System.currentTimeMillis() - startTimeMs) / 1000L).toInt()).coerceAtLeast(1)
        return try {
            mr.stop()
            mr.release()
            recorder = null
            val bytes = file.readBytes()
            file.delete()
            outputFile = null
            if (bytes.size < 256) return null
            RecordedVoice(
                base64 = Base64.getEncoder().encodeToString(bytes),
                durationSec = elapsedSec,
                byteSize = bytes.size
            )
        } catch (_: Exception) {
            stopAndDiscard()
            null
        }
    }

    fun stopAndDiscard() {
        try {
            recorder?.stop()
        } catch (_: Exception) {
        }
        try {
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null
        outputFile?.delete()
        outputFile = null
    }
}

class VoiceNotePlayer(private val context: Context) {
    private var player: MediaPlayer? = null
    private val _playingMessageId = MutableStateFlow<String?>(null)
    val playingMessageId: StateFlow<String?> = _playingMessageId.asStateFlow()

    fun togglePlay(messageId: String, base64Audio: String) {
        if (_playingMessageId.value == messageId) {
            stop()
            return
        }
        stop()
        try {
            val bytes = Base64.getDecoder().decode(base64Audio)
            val dir = File(context.cacheDir, "media").apply { mkdirs() }
            val file = File(dir, "play_${messageId.take(12)}.m4a")
            file.writeBytes(bytes)

            val mp = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    stop()
                    file.delete()
                }
                setOnErrorListener { _, _, _ ->
                    stop()
                    file.delete()
                    true
                }
                prepare()
                start()
            }
            player = mp
            _playingMessageId.value = messageId
        } catch (_: Exception) {
            stop()
        }
    }

    fun stop() {
        try {
            player?.stop()
        } catch (_: Exception) {
        }
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
        _playingMessageId.value = null
    }
}
