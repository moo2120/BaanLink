package com.baanlink.app.transport

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Monitors whether any Bluetooth audio output device (A2DP headphones/earbuds/car audio,
 * HFP/SCO headset, BLE Audio headset/speaker, or hearing aid) is currently connected.
 *
 * Uses AudioManager.registerAudioDeviceCallback (API 23+, zero extra runtime permissions)
 * so BaanLink can immediately enter Headset-Safe Radio Coexistence Mode whenever a user
 * connects Bluetooth headphones — preventing BT Classic Inquiry / aggressive BLE scan storms
 * from causing audio cutouts or headset disconnects.
 */
class BluetoothAudioCoexMonitor(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val bluetoothManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _isBluetoothAudioConnected = MutableStateFlow(detectBluetoothAudioConnected())
    val isBluetoothAudioConnected: StateFlow<Boolean> = _isBluetoothAudioConnected.asStateFlow()

    @Volatile
    private var registered = false

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            refresh()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            refresh()
        }
    }

    fun start() {
        if (registered) {
            refresh()
            return
        }
        try {
            audioManager?.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
            registered = true
        } catch (_: Exception) {
        }
        refresh()
    }

    fun stop() {
        if (!registered) return
        try {
            audioManager?.unregisterAudioDeviceCallback(audioDeviceCallback)
        } catch (_: Exception) {
        }
        registered = false
    }

    fun refresh(): Boolean {
        val connected = detectBluetoothAudioConnected()
        _isBluetoothAudioConnected.value = connected
        return connected
    }

    private fun detectBluetoothAudioConnected(): Boolean {
        try {
            val devices = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
            for (d in devices) {
                if (isBluetoothAudioType(d.type)) return true
            }
        } catch (_: Exception) {
        }

        // Secondary fallback via BluetoothAdapter profile states (handles headsets idle between streams)
        return try {
            val adapter: BluetoothAdapter = bluetoothManager?.adapter ?: return false
            if (!adapter.isEnabled) return false
            val a2dp = adapter.getProfileConnectionState(BluetoothProfile.A2DP)
            val headset = adapter.getProfileConnectionState(BluetoothProfile.HEADSET)
            a2dp == BluetoothProfile.STATE_CONNECTED ||
                a2dp == BluetoothProfile.STATE_CONNECTING ||
                headset == BluetoothProfile.STATE_CONNECTED ||
                headset == BluetoothProfile.STATE_CONNECTING
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        fun isBluetoothAudioType(deviceType: Int): Boolean {
            if (deviceType == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                deviceType == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            ) {
                return true
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                deviceType == AudioDeviceInfo.TYPE_HEARING_AID
            ) {
                return true
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (
                    deviceType == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        deviceType == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                        deviceType == AudioDeviceInfo.TYPE_BLE_BROADCAST
                    )
            ) {
                return true
            }
            return false
        }
    }
}
