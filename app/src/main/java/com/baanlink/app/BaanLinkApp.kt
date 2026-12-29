package com.baanlink.app

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.baanlink.app.data.FamilyPrefs
import com.baanlink.app.data.MessageDatabase
import com.baanlink.app.service.AppUpdateManager
import com.baanlink.app.service.MeshForegroundService
import com.baanlink.app.transport.SyncCoordinator
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class BaanLinkApp : Application() {
    lateinit var sharedHttpClient: OkHttpClient
        private set
    lateinit var familyPrefs: FamilyPrefs
        private set
    lateinit var messageDatabase: MessageDatabase
        private set
    lateinit var syncCoordinator: SyncCoordinator
        private set
    lateinit var updateManager: AppUpdateManager
        private set

    private var startedActivities = 0

    override fun onCreate() {
        super.onCreate()
        // Single shared OkHttp pool & dispatcher across Nostr, Updater & Invite fetcher (fewer idle threads)
        sharedHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        familyPrefs = FamilyPrefs(this)
        messageDatabase = MessageDatabase(this)
        syncCoordinator = SyncCoordinator(this, familyPrefs, messageDatabase, sharedHttpClient)
        updateManager = AppUpdateManager(this, sharedHttpClient)

        familyPrefs.evaluateUnexpectedKillOnLaunch(serviceAlreadyRunning = MeshForegroundService.isRunning)

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                startedActivities++
                if (startedActivities == 1) {
                    syncCoordinator.setAppInForeground(true)
                }
            }

            override fun onActivityStopped(activity: Activity) {
                startedActivities = (startedActivities - 1).coerceAtLeast(0)
                if (startedActivities == 0) {
                    syncCoordinator.setAppInForeground(false)
                    // If user manually turned OFF Always-Active Standby, stop background service cleanly
                    if (!familyPrefs.isAlwaysActiveStandby) {
                        MeshForegroundService.stop(this@BaanLinkApp)
                    }
                }
            }

            override fun onActivityCreated(a: Activity, s: Bundle?) = Unit
            override fun onActivityResumed(a: Activity) = Unit
            override fun onActivityPaused(a: Activity) = Unit
            override fun onActivitySaveInstanceState(a: Activity, out: Bundle) = Unit
            override fun onActivityDestroyed(a: Activity) = Unit
        })
    }
}
