package com.baanlink.app.service

import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.baanlink.app.BaanLinkApp

/**
 * Hardware-offloaded BLE PendingIntent wake-up receiver (Android 8+).
 * Even if the BaanLink process was suspended or killed in standby, the Bluetooth controller chip
 * continues filtering for the family's Service UUID and wakes this receiver when a nearby member appears.
 */
class BleWakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val app = context.applicationContext as? BaanLinkApp ?: return
        val cfg = app.familyPrefs.currentConfig ?: return
        if (!cfg.alwaysActiveStandby) return

        val errorCode = intent.getIntExtra(BluetoothLeScanner.EXTRA_ERROR_CODE, -1)
        if (errorCode != -1) {
            Log.w(TAG, "Hardware BLE wake scan error: $errorCode")
            return
        }

        val results: List<ScanResult>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT, ScanResult::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra(BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT)
        }

        if (results.isNullOrEmpty()) return

        Log.d(TAG, "Hardware BLE wake matched ${results.size} nearby family beacon(s)")
        if (!MeshForegroundService.isRunning) {
            try {
                MeshForegroundService.start(context, forceRestart = false)
            } catch (e: Exception) {
                Log.w(TAG, "BLE wake FGS start deferred: ${e.message}")
                app.syncCoordinator.startIfConfigured(forceRestart = false)
            }
        } else {
            app.syncCoordinator.ensureMeshHealthy()
        }
    }

    companion object {
        private const val TAG = "BleWakeReceiver"
    }
}
