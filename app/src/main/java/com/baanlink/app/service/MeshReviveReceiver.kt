package com.baanlink.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.baanlink.app.BaanLinkApp

/**
 * Automatically resurrects MeshForegroundService after device reboot, APK self-update,
 * or task swipe-away when Always-Active Standby is enabled (default ON).
 */
class MeshReviveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val app = context.applicationContext as? BaanLinkApp ?: return
        val cfg = app.familyPrefs.currentConfig ?: return
        if (!cfg.alwaysActiveStandby) return

        Log.d(TAG, "Revive trigger received: $action")
        MeshWatchdogWorker.schedule(context)
        try {
            MeshForegroundService.start(context, forceRestart = false)
        } catch (e: Exception) {
            // Android 12+ may restrict background FGS start on certain triggers; arm BLE hardware wake & watchdog.
            Log.w(TAG, "Deferred FGS revive ($action): ${e.message}")
            app.syncCoordinator.bleMesh.armHardwareWakeScan(cfg)
            MeshWatchdogWorker.enqueueImmediate(context)
        }
    }

    companion object {
        const val ACTION_REVIVE_MESH = "com.baanlink.app.ACTION_REVIVE_MESH"
        private const val TAG = "MeshReviveReceiver"
    }
}
