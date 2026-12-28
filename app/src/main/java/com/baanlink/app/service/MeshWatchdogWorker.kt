package com.baanlink.app.service

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.baanlink.app.BaanLinkApp
import java.util.concurrent.TimeUnit

/**
 * Periodic 15-minute WorkManager health watchdog.
 * Checks if MeshForegroundService was silently killed by OEM battery killers and heals
 * BLE hardware wake-up scan + restarts service whenever Android permits.
 */
class MeshWatchdogWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? BaanLinkApp ?: return Result.success()
        val cfg = app.familyPrefs.currentConfig
        if (cfg == null || !cfg.alwaysActiveStandby) {
            cancel(applicationContext)
            return Result.success()
        }

        if (!MeshForegroundService.isRunning) {
            app.syncCoordinator.bleMesh.armHardwareWakeScan(cfg)
            try {
                MeshForegroundService.start(applicationContext, forceRestart = false)
            } catch (e: Exception) {
                Log.w(TAG, "Watchdog FGS start blocked by OS (${e.javaClass.simpleName}); hardware BLE wake stays armed")
            }
        } else {
            app.syncCoordinator.ensureMeshHealthy()
            app.familyPrefs.recordServiceHeartbeat()
        }
        // Quietly check GitHub Releases at most once per 12h (internet-only, zero extra wakeups)
        app.updateManager.checkForUpdatesInBackgroundAndNotify()
        return Result.success()
    }

    companion object {
        private const val TAG = "MeshWatchdogWorker"
        private const val PERIODIC_NAME = "baanlink_mesh_watchdog"
        private const val IMMEDIATE_NAME = "baanlink_mesh_watchdog_once"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<MeshWatchdogWorker>(15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun enqueueImmediate(context: Context) {
            val request = OneTimeWorkRequestBuilder<MeshWatchdogWorker>()
                .setInitialDelay(3, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_NAME)
            WorkManager.getInstance(context).cancelUniqueWork(IMMEDIATE_NAME)
        }
    }
}
