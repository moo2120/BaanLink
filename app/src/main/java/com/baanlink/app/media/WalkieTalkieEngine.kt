package com.baanlink.app.media

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import android.os.PowerManager
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Base64
import java.util.UUID
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

data class IncomingSpeaker(
    val senderId: String,
    val senderName: String,
    val isPrivate: Boolean,
    val lastPacketMs: Long = System.currentTimeMillis()
)

/**
 * Background-resilient Real-Time Push-to-Talk (Walkie-Talkie) Engine:
 * - Acquires an event-driven PARTIAL_WAKE_LOCK & AudioFocus ONLY while speech is arriving/playing
 * - Cleanly releases AudioTrack, AudioFocus, and WakeLock 2s after speech ends so CPU sleeps at 0% idle drain
 */
class WalkieTalkieEngine(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager

    private val _isTransmitting = MutableStateFlow(false)
    val isTransmitting: StateFlow<Boolean> = _isTransmitting.asStateFlow()

    private val _txAudioLevel = MutableStateFlow(0f)
    val txAudioLevel: StateFlow<Float> = _txAudioLevel.asStateFlow()

    private val _incomingSpeaker = MutableStateFlow<IncomingSpeaker?>(null)
    val incomingSpeaker: StateFlow<IncomingSpeaker?> = _incomingSpeaker.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private var recordJob: Job? = null
    private var speakerCleanupJob: Job? = null
    private var audioTrack: AudioTrack? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var rxWakeLock: PowerManager.WakeLock? = null
    private var savedPrePttVolume: Int? = null
    private var appliedPttVolume: Int? = null
    private val trackLock = Any()
    private val burstPlaybackMutex = Mutex()

    @Volatile
    private var currentSessionId: String? = null
    private var lastRxSessionId: String? = null

    fun setMuted(muted: Boolean) {
        _isMuted.value = muted
        if (muted) endIncomingPlaybackSession()
    }

    @SuppressLint("MissingPermission")
    fun startTransmit(
        enableLocalChunks: Boolean = true,
        enableInternetBurst: Boolean = false,
        onChunkReady: (sessionId: String, seq: Int, adpcmBase64: String, isEnd: Boolean) -> Unit,
        onBurstReady: (sessionId: String, adpcmBase64: String, durationMs: Long) -> Unit = { _, _, _ -> }
    ): Boolean {
        if (_isTransmitting.value) return true

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(CHUNK_SAMPLES * 2)

        val recorder = listOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        ).firstNotNullOfOrNull { source ->
            try {
                val r = AudioRecord(
                    source,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
                if (r.state == AudioRecord.STATE_INITIALIZED) {
                    r
                } else {
                    try {
                        r.release()
                    } catch (_: Exception) {
                    }
                    null
                }
            } catch (e: Exception) {
                Log.w(TAG, "AudioRecord source=$source init failed: ${e.message}")
                null
            }
        }

        if (recorder == null) {
            Log.w(TAG, "Failed to initialize AudioRecord on all sources")
            return false
        }

        val sessionId = UUID.randomUUID().toString().take(12)
        currentSessionId = sessionId
        _isTransmitting.value = true
        Log.i(TAG, "PTT TX started session=$sessionId local=$enableLocalChunks internetBurst=$enableInternetBurst")
        playBeepToneAsync(freqHz = 1100.0, durationMs = 65)

        recordJob = scope.launch(Dispatchers.IO) {
            val pcmBuf = ShortArray(CHUNK_SAMPLES)
            val burstPcm = if (enableInternetBurst) ShortArray(MAX_INTERNET_BURST_SAMPLES) else null
            var burstSamples = 0
            var seq = 0
            try {
                recorder.startRecording()
                while (isActive && _isTransmitting.value) {
                    var offset = 0
                    while (offset < CHUNK_SAMPLES && isActive && _isTransmitting.value) {
                        val read = recorder.read(pcmBuf, offset, CHUNK_SAMPLES - offset)
                        if (read > 0) offset += read else break
                    }
                    if (offset > 0) {
                        var sumSq = 0.0
                        for (i in 0 until offset) {
                            val v = pcmBuf[i].toDouble()
                            sumSq += v * v
                        }
                        val rms = sqrt(sumSq / offset)
                        _txAudioLevel.value = ((rms / 6500.0).toFloat()).coerceIn(0.08f, 1f)

                        if (enableLocalChunks) {
                            val encoded = ImaAdpcmCodec.encode(pcmBuf, offset)
                            val b64 = Base64.getEncoder().encodeToString(encoded)
                            onChunkReady(sessionId, seq++, b64, false)
                        }
                        if (burstPcm != null && burstSamples < burstPcm.size) {
                            val toCopy = minOf(offset, burstPcm.size - burstSamples)
                            System.arraycopy(pcmBuf, 0, burstPcm, burstSamples, toCopy)
                            burstSamples += toCopy
                            if (!enableLocalChunks && burstSamples >= burstPcm.size) {
                                _isTransmitting.value = false
                                break
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                try {
                    recorder.stop()
                } catch (_: Exception) {
                }
                try {
                    recorder.release()
                } catch (_: Exception) {
                }
                _txAudioLevel.value = 0f
                Log.i(TAG, "PTT TX ended session=$sessionId chunks=$seq burstSamples=$burstSamples")
                if (enableLocalChunks) {
                    onChunkReady(sessionId, seq, "", true)
                }
                if (burstPcm != null && burstSamples >= MIN_INTERNET_BURST_SAMPLES) {
                    try {
                        val encodedAll = ImaAdpcmCodec.encode(burstPcm, burstSamples)
                        val b64All = Base64.getEncoder().encodeToString(encodedAll)
                        val durationMs = (burstSamples * 1000L) / SAMPLE_RATE
                        onBurstReady(sessionId, b64All, durationMs)
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed encoding Internet PTT burst: ${e.message}")
                    }
                }
                playBeepToneAsync(freqHz = 820.0, durationMs = 90, releaseAfterMs = 450L)
            }
        }
        return true
    }

    fun stopTransmit() {
        if (!_isTransmitting.value) return
        _isTransmitting.value = false
    }

    fun onIncomingAudioChunk(
        sessionId: String,
        senderId: String,
        senderName: String,
        isPrivate: Boolean,
        adpcmBase64: String,
        isEnd: Boolean
    ) {
        if (_isMuted.value || _isTransmitting.value) return

        // Wake CPU briefly ONLY while speech is active so screen-off Walkie-Talkie never drops
        acquireEventWakeLock()
        requestAudioFocus()
        boostVolumeForIncomingPtt()

        val isNewSession = sessionId != lastRxSessionId
        if (isNewSession && !isEnd) {
            lastRxSessionId = sessionId
            Log.i(TAG, "PTT RX started session=$sessionId from=$senderName")
            writeBeepSync(freqHz = 1240.0, durationMs = 55)
        }

        if (isEnd) {
            Log.i(TAG, "PTT RX ended session=$sessionId from=$senderName")
            speakerCleanupJob?.cancel()
            if (sessionId == lastRxSessionId) {
                writeBeepSync(freqHz = 780.0, durationMs = 100)
                lastRxSessionId = null
            }
            _incomingSpeaker.value = null
            // Wait ~700ms so AudioTrack drains the final speech + end beep cleanly before stopping
            speakerCleanupJob = scope.launch(Dispatchers.IO) {
                delay(700L)
                if (_incomingSpeaker.value == null && !_isTransmitting.value) {
                    endIncomingPlaybackSession()
                }
            }
            return
        }

        _incomingSpeaker.value = IncomingSpeaker(senderId, senderName, isPrivate)
        speakerCleanupJob?.cancel()
        speakerCleanupJob = scope.launch(Dispatchers.IO) {
            delay(2_600L)
            _incomingSpeaker.value = null
            lastRxSessionId = null
            endIncomingPlaybackSession()
        }

        if (adpcmBase64.isBlank()) return
        try {
            val adpcm = Base64.getDecoder().decode(adpcmBase64)
            val pcm = ImaAdpcmCodec.decode(adpcm)
            if (pcm.isNotEmpty()) {
                writePcmToSpeaker(pcm)
            }
        } catch (e: Exception) {
            Log.w(TAG, "PTT RX decode error: ${e.message}")
        }
    }

    /**
     * Auto-plays a complete encrypted Walkie-Talkie burst received over Nostr Relays (Internet)
     * out loud through the loudspeaker — even while the app is in background / screen off.
     */
    fun playIncomingBurst(
        sessionId: String,
        senderId: String,
        senderName: String,
        isPrivate: Boolean,
        adpcmBase64: String
    ) {
        if (_isMuted.value || _isTransmitting.value || adpcmBase64.isBlank()) return
        scope.launch(Dispatchers.IO) {
            burstPlaybackMutex.withLock {
                if (_isMuted.value || _isTransmitting.value) return@withLock
                val pcm = try {
                    val adpcm = Base64.getDecoder().decode(adpcmBase64)
                    ImaAdpcmCodec.decode(adpcm)
                } catch (e: Exception) {
                    Log.w(TAG, "Internet PTT burst decode error: ${e.message}")
                    return@withLock
                }
                if (pcm.isEmpty()) return@withLock

                Log.i(TAG, "Internet PTT RX burst playing session=$sessionId from=$senderName samples=${pcm.size}")
                acquireEventWakeLock()
                requestAudioFocus()
                boostVolumeForIncomingPtt()
                speakerCleanupJob?.cancel()
                _incomingSpeaker.value = IncomingSpeaker(senderId, senderName, isPrivate)

                writeBeepSync(freqHz = 1240.0, durationMs = 55)
                var pos = 0
                while (pos < pcm.size && !_isMuted.value && !_isTransmitting.value) {
                    val len = minOf(CHUNK_SAMPLES, pcm.size - pos)
                    writePcmToSpeaker(pcm.copyOfRange(pos, pos + len))
                    pos += len
                }
                if (!_isMuted.value && !_isTransmitting.value) {
                    writeBeepSync(freqHz = 780.0, durationMs = 100)
                    delay(650L)
                }
                _incomingSpeaker.value = null
                if (!_isTransmitting.value) {
                    endIncomingPlaybackSession()
                }
            }
        }
    }

    private fun writePcmToSpeaker(pcm: ShortArray) {
        synchronized(trackLock) {
            val track = getOrCreateTrack() ?: return
            try {
                val written = track.write(pcm, 0, pcm.size)
                if (written < 0) {
                    Log.w(TAG, "AudioTrack.write error code=$written; resetting track")
                    releaseTrackLocked()
                }
            } catch (e: Exception) {
                Log.w(TAG, "AudioTrack.write threw: ${e.message}")
                releaseTrackLocked()
            }
        }
    }

    private fun buildBeepTone(freqHz: Double, durationMs: Int): ShortArray {
        val numSamples = (SAMPLE_RATE * durationMs) / 1000
        return ShortArray(numSamples) { i ->
            val envelope = when {
                i < 40 -> i / 40.0
                i > numSamples - 40 -> (numSamples - i) / 40.0
                else -> 1.0
            }
            (sin(2.0 * PI * i * freqHz / SAMPLE_RATE) * 9000.0 * envelope).toInt().toShort()
        }
    }

    private fun writeBeepSync(freqHz: Double, durationMs: Int) {
        if (_isMuted.value) return
        writePcmToSpeaker(buildBeepTone(freqHz, durationMs))
    }

    private fun playBeepToneAsync(freqHz: Double, durationMs: Int, releaseAfterMs: Long = 0L) {
        if (_isMuted.value) return
        scope.launch(Dispatchers.IO) {
            writePcmToSpeaker(buildBeepTone(freqHz, durationMs))
            if (releaseAfterMs > 0L) {
                delay(releaseAfterMs)
                if (_incomingSpeaker.value == null && !_isTransmitting.value) {
                    endIncomingPlaybackSession()
                }
            }
        }
    }

    private fun getOrCreateTrack(): AudioTrack? {
        audioTrack?.let { existing ->
            if (existing.state == AudioTrack.STATE_INITIALIZED) {
                if (existing.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    existing.play()
                }
                return existing
            }
        }
        return try {
            val minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(CHUNK_SAMPLES * 2)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            track.play()
            audioTrack = track
            track
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireEventWakeLock() {
        synchronized(trackLock) {
            try {
                if (rxWakeLock == null) {
                    rxWakeLock = powerManager?.newWakeLock(
                        PowerManager.PARTIAL_WAKE_LOCK,
                        "BaanLink::WalkieTalkieRx"
                    )?.apply {
                        setReferenceCounted(false)
                    }
                }
                // Always bound with 30s safety timeout so battery can NEVER leak
                rxWakeLock?.acquire(30_000L)
            } catch (_: Exception) {
            }
        }
    }

    private fun requestAudioFocus() {
        synchronized(trackLock) {
            if (audioFocusRequest != null) return
            try {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attrs)
                    .setWillPauseWhenDucked(false)
                    .build()
                audioManager?.requestAudioFocus(req)
                audioFocusRequest = req
            } catch (_: Exception) {
            }
        }
    }

    private fun isHeadsetOrEarbudsConnected(): Boolean {
        val devices = try {
            audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        } catch (_: Exception) {
            return false
        }
        for (d in devices) {
            when (d.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> return true
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                d.type == AudioDeviceInfo.TYPE_HEARING_AID
            ) {
                return true
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (
                    d.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        d.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                        d.type == AudioDeviceInfo.TYPE_BLE_BROADCAST
                    )
            ) {
                return true
            }
        }
        return false
    }

    /**
     * Automatically boosts STREAM_MUSIC to 100% MAX volume on device loudspeaker for incoming
     * Walkie-Talkie speech (capped safely at ~70% when headphones/earbuds are worn to protect hearing).
     * Remembers original volume so [endIncomingPlaybackSession] restores it cleanly afterward.
     */
    private fun boostVolumeForIncomingPtt() {
        if (_isMuted.value) return
        val am = audioManager ?: return
        synchronized(trackLock) {
            if (savedPrePttVolume != null) return
            try {
                val currentVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                if (maxVol <= 0) return
                val targetVol = computeTargetPttVolume(
                    currentVol = currentVol,
                    maxVol = maxVol,
                    headsetConnected = isHeadsetOrEarbudsConnected()
                )
                if (targetVol > currentVol) {
                    savedPrePttVolume = currentVol
                    appliedPttVolume = targetVol
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                    Log.d(TAG, "Auto-boosted PTT volume: $currentVol -> $targetVol/$maxVol")
                }
            } catch (e: Exception) {
                // Gracefully ignore when Do Not Disturb explicitly blocks media volume changes
                savedPrePttVolume = null
                appliedPttVolume = null
                Log.d(TAG, "PTT auto-volume skipped by OS policy: ${e.message}")
            }
        }
    }

    private fun restoreVolumeAfterPttLocked() {
        val prev = savedPrePttVolume ?: return
        val applied = appliedPttVolume
        savedPrePttVolume = null
        appliedPttVolume = null
        val am = audioManager ?: return
        try {
            val nowVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            // Only restore if the user didn't manually override volume using hardware buttons during playback
            if (applied == null || nowVol == applied) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, prev, 0)
                Log.d(TAG, "Restored pre-PTT volume: $nowVol -> $prev")
            }
        } catch (_: Exception) {
        }
    }

    private fun endIncomingPlaybackSession() {
        synchronized(trackLock) {
            releaseTrackLocked()
            restoreVolumeAfterPttLocked()
            try {
                audioFocusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
            } catch (_: Exception) {
            }
            audioFocusRequest = null
            try {
                if (rxWakeLock?.isHeld == true) rxWakeLock?.release()
            } catch (_: Exception) {
            }
        }
    }

    fun release() {
        stopTransmit()
        recordJob?.cancel()
        speakerCleanupJob?.cancel()
        endIncomingPlaybackSession()
    }

    private fun releaseTrackLocked() {
        try {
            audioTrack?.stop()
        } catch (_: Exception) {
        }
        try {
            audioTrack?.release()
        } catch (_: Exception) {
        }
        audioTrack = null
    }

    companion object {
        private const val TAG = "WalkieTalkie"
        const val SAMPLE_RATE = 8000
        const val CHUNK_SAMPLES = 2000
        private const val MIN_INTERNET_BURST_SAMPLES = 2400 // 0.3s minimum
        private const val MAX_INTERNET_BURST_SAMPLES = SAMPLE_RATE * 15 // 15s max (~60KB ADPCM)

        fun computeTargetPttVolume(
            currentVol: Int,
            maxVol: Int,
            headsetConnected: Boolean
        ): Int {
            if (maxVol <= 0) return currentVol
            return if (headsetConnected) {
                val safeHeadsetCap = ((maxVol * 0.70f).toInt()).coerceIn(1, maxVol)
                maxOf(currentVol, safeHeadsetCap)
            } else {
                maxVol
            }
        }
    }
}
