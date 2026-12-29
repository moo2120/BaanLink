package com.baanlink.app.service

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.baanlink.app.BaanLinkApp
import com.baanlink.app.MainActivity
import com.baanlink.app.model.FamilyPacket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MeshForegroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectorsStarted = false
    private var heartbeatJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createNotificationChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as BaanLinkApp
        if (intent?.action == ACTION_STOP) {
            app.familyPrefs.markGracefulStop()
            MeshWatchdogWorker.cancel(this)
            app.syncCoordinator.bleMesh.disarmHardwareWakeScan()
            app.syncCoordinator.stop()
            isRunning = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildStatusNotification(nearbyCount = 0, connectedRelays = 0, totalRelays = 3)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                STATUS_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                STATUS_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(STATUS_NOTIFICATION_ID, notification)
        }

        isRunning = true
        val forceRestart = intent?.getBooleanExtra(EXTRA_FORCE_RESTART, false) == true
        val coordinator = app.syncCoordinator
        val cfg = app.familyPrefs.currentConfig
        coordinator.startIfConfigured(forceRestart = forceRestart)

        if (cfg != null && cfg.alwaysActiveStandby) {
            app.familyPrefs.recordServiceHeartbeat()
            MeshWatchdogWorker.schedule(this)
            startHeartbeatLoop(app)
        }

        if (!collectorsStarted) {
            collectorsStarted = true
            serviceScope.launch {
                @OptIn(FlowPreview::class)
                combine(coordinator.peers, coordinator.relayStatuses, coordinator.isBackgroundPowerMode) { peers, relays, bgMode ->
                    val rawRelays = relays.count { it.connected }
                    Triple(
                        peers.count { it.connected },
                        effectiveNotificationRelayCount(rawRelays, bgMode),
                        bgMode
                    )
                }.distinctUntilChanged().debounce(1_500L).collect { (nearbyCount, connectedRelays, bgMode) ->
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    nm.notify(
                        STATUS_NOTIFICATION_ID,
                        buildStatusNotification(nearbyCount, connectedRelays, coordinator.relayStatuses.value.size, bgMode)
                    )
                }
            }

            serviceScope.launch {
                coordinator.incomingSosAlerts.collect { packet ->
                    showSosNotification(packet)
                }
            }
        }

        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val app = application as? BaanLinkApp
        val cfg = app?.familyPrefs?.currentConfig
        if (cfg != null && cfg.alwaysActiveStandby) {
            app.syncCoordinator.bleMesh.armHardwareWakeScan(cfg)
            scheduleSelfRevival()
            MeshWatchdogWorker.enqueueImmediate(this)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        isRunning = false
        heartbeatJob?.cancel()
        val app = application as? BaanLinkApp
        val cfg = app?.familyPrefs?.currentConfig
        if (cfg != null && cfg.alwaysActiveStandby) {
            app.syncCoordinator.bleMesh.armHardwareWakeScan(cfg)
            MeshWatchdogWorker.enqueueImmediate(this)
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startHeartbeatLoop(app: BaanLinkApp) {
        if (heartbeatJob?.isActive == true) return
        heartbeatJob = serviceScope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(600_000L)
                if (app.familyPrefs.isAlwaysActiveStandby && app.familyPrefs.currentConfig != null) {
                    app.familyPrefs.recordServiceHeartbeat()
                }
            }
        }
    }

    private fun scheduleSelfRevival() {
        try {
            val reviveIntent = Intent(this, MeshReviveReceiver::class.java).apply {
                action = MeshReviveReceiver.ACTION_REVIVE_MESH
            }
            val pi = PendingIntent.getBroadcast(
                this,
                REVIVE_REQUEST_CODE,
                reviveIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val am = getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            am.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + 2_000L,
                pi
            )
        } catch (_: Exception) {
        }
    }

    private fun buildStatusNotification(
        nearbyCount: Int,
        connectedRelays: Int,
        totalRelays: Int,
        backgroundPowerMode: Boolean = false
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val statusText = when {
            backgroundPowerMode && nearbyCount > 0 && connectedRelays > 0 ->
                "พร้อมรับ ว.2 + SOS • ใกล้ตัว $nearbyCount • ออนไลน์"
            backgroundPowerMode && nearbyCount > 0 ->
                "พร้อมรับ ว.2 และ SOS ($nearbyCount เครื่องใกล้ตัว)"
            backgroundPowerMode && connectedRelays > 0 ->
                "ออนไลน์เบื้องหลัง • พร้อมรับข้อความและ SOS"
            backgroundPowerMode ->
                "เฝ้ารับเสียงวิทยุ ว.2 และ SOS เบื้องหลัง"
            nearbyCount > 0 && connectedRelays > 0 ->
                "ใกล้ตัว $nearbyCount เครื่อง • ออนไลน์ $connectedRelays/$totalRelays"
            nearbyCount > 0 ->
                "โหมดไร้เน็ต • เชื่อมต่อใกล้ตัว $nearbyCount เครื่อง"
            connectedRelays > 0 ->
                "ออนไลน์ • พร้อมสื่อสารครอบครัว"
            else ->
                "กำลังค้นหาเครื่องในครอบครัวใกล้ตัว..."
        }
        return NotificationCompat.Builder(this, CHANNEL_STATUS)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("BaanLink พร้อมรับ ว.2 และ SOS")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .build()
    }

    private fun showSosNotification(packet: FamilyPacket) {
        val openIntent = PendingIntent.getActivity(
            this, 1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val body = buildString {
            append("${packet.senderName} ส่งสัญญาณขอความช่วยเหลือฉุกเฉิน!")
            if (packet.lat != null && packet.lng != null) {
                append(" พิกัด: %.5f, %.5f".format(packet.lat, packet.lng))
            }
            if (packet.batteryPct != null) {
                append(" (แบต ${packet.batteryPct}%)")
            }
        }
        val notif = NotificationCompat.Builder(this, CHANNEL_SOS)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("SOS ฉุกเฉินจาก ${packet.senderName}")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(SOS_NOTIFICATION_ID + (packet.messageId.hashCode() and 0xFF), notif)
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val statusChannel = NotificationChannel(
            CHANNEL_STATUS,
            "สถานะการเชื่อมต่อ BaanLink",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "แจ้งสถานะการรับวิทยุ ว.2 และ SOS เบื้องหลัง"
        }
        val sosChannel = NotificationChannel(
            CHANNEL_SOS,
            "แจ้งเตือนฉุกเฉิน SOS",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "แจ้งเตือนทันทีเมื่อสมาชิกในครอบครัวส่งสัญญาณ SOS"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 400, 200, 400, 200, 600)
        }
        nm.createNotificationChannel(statusChannel)
        nm.createNotificationChannel(sosChannel)
    }

    companion object {
        @Volatile
        var isRunning: Boolean = false
            private set

        private const val CHANNEL_STATUS = "baanlink_mesh_status"
        private const val CHANNEL_SOS = "baanlink_sos_alert"
        private const val STATUS_NOTIFICATION_ID = 1001
        private const val SOS_NOTIFICATION_ID = 2000
        private const val REVIVE_REQUEST_CODE = 3001
        private const val ACTION_STOP = "com.baanlink.app.STOP_MESH"
        private const val EXTRA_FORCE_RESTART = "force_restart"

        /**
         * In background mode, the status notification only distinguishes online (>0) vs offline (0),
         * so collapse relay count fluctuations (3 -> 2 -> 1 -> 3) to avoid waking NotificationManagerService.
         */
        fun effectiveNotificationRelayCount(connectedRelays: Int, backgroundPowerMode: Boolean): Int =
            if (backgroundPowerMode) {
                if (connectedRelays > 0) 1 else 0
            } else {
                connectedRelays
            }

        fun start(context: Context, forceRestart: Boolean = false) {
            val intent = Intent(context, MeshForegroundService::class.java).apply {
                putExtra(EXTRA_FORCE_RESTART, forceRestart)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, MeshForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
