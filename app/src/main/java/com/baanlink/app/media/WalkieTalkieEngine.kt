package com.baanlink.app.media

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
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
    private val trackLock = Any()

    @Volatile
    private var currentSessionId: String? = null
    private var lastRxSessionId: String? = null

    fun setMuted(muted: Boolean) {
        _isMuted.value = muted
        if (muted) endIncomingPlaybackSession()
    }

    @SuppressLint("MissingPermission")
    fun startTransmit(
        onChunkReady: (sessionId: String, seq: Int, adpcmBase64: String, isEnd: Boolean) -> Unit
    ): Boolean {
        if (_isTransmitting.value) return true

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(CHUNK_SAMPLES * 2)

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        } catch (_: Exception) {
            null
        }

        if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
            try {
                recorder?.release()
            } catch (_: Exception) {
            }
            return false
        }

        val sessionId = UUID.randomUUID().toString().take(12)
        currentSessionId = sessionId
        _isTransmitting.value = true
        playBeepTone(freqHz = 1100.0, durationMs = 70)

        recordJob = scope.launch(Dispatchers.IO) {
            val pcmBuf = ShortArray(CHUNK_SAMPLES)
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

                        val encoded = ImaAdpcmCodec.encode(pcmBuf, offset)
                        val b64 = Base64.getEncoder().encodeToString(encoded)
                        onChunkReady(sessionId, seq++, b64, false)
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
                onChunkReady(sessionId, seq, "", true)
                playBeepTone(freqHz = 820.0, durationMs = 95, releaseAfter = true)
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

        val isNewSession = sessionId != lastRxSessionId
        if (isNewSession && !isEnd) {
            lastRxSessionId = sessionId
            playBeepTone(freqHz = 1240.0, durationMs = 60)
        }

        if (isEnd) {
            if (sessionId == lastRxSessionId) {
                playBeepTone(freqHz = 780.0, durationMs = 110, releaseAfter = true)
                lastRxSessionId = null
            } else {
                endIncomingPlaybackSession()
            }
            _incomingSpeaker.value = null
            speakerCleanupJob?.cancel()
            return
        }

        _incomingSpeaker.value = IncomingSpeaker(senderId, senderName, isPrivate)
        speakerCleanupJob?.cancel()
        speakerCleanupJob = scope.launch {
            delay(2_200L)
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
        } catch (_: Exception) {
        }
    }

    private fun writePcmToSpeaker(pcm: ShortArray) {
        synchronized(trackLock) {
            val track = getOrCreateTrack() ?: return
            try {
                track.write(pcm, 0, pcm.size)
            } catch (_: Exception) {
                releaseTrackLocked()
            }
        }
    }

    private fun playBeepTone(freqHz: Double, durationMs: Int, releaseAfter: Boolean = false) {
        if (_isMuted.value) return
        scope.launch(Dispatchers.IO) {
            val numSamples = (SAMPLE_RATE * durationMs) / 1000
            val tone = ShortArray(numSamples) { i ->
                val envelope = when {
                    i < 40 -> i / 40.0
                    i > numSamples - 40 -> (numSamples - i) / 40.0
                    else -> 1.0
                }
                (sin(2.0 * PI * i * freqHz / SAMPLE_RATE) * 9000.0 * envelope).toInt().toShort()
            }
            writePcmToSpeaker(tone)
            if (releaseAfter) {
                delay(280L)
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

    private fun endIncomingPlaybackSession() {
        synchronized(trackLock) {
            releaseTrackLocked()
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
        const val SAMPLE_RATE = 8000
        const val CHUNK_SAMPLES = 2000
    }
}
