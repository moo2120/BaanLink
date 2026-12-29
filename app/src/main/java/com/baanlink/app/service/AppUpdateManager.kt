package com.baanlink.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import com.baanlink.app.BuildConfig
import com.baanlink.app.MainActivity
import com.baanlink.app.model.AppUpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

sealed class UpdateCheckState {
    data object Idle : UpdateCheckState()
    data object Checking : UpdateCheckState()
    data object UpToDate : UpdateCheckState()
    data class Available(val info: AppUpdateInfo) : UpdateCheckState()
    data class Downloading(val info: AppUpdateInfo, val progressPct: Int) : UpdateCheckState()
    data class ReadyToInstall(val info: AppUpdateInfo, val apkFile: File) : UpdateCheckState()
    data class Error(val message: String) : UpdateCheckState()
}

/**
 * Checks GitHub Releases on moo2120/BaanLink for newer BaanLink APK releases,
 * downloads the APK with live progress, and triggers Android's native installer.
 * Completely offline-safe: never drains battery or blocks when internet is unavailable.
 */
class AppUpdateManager(
    private val context: Context,
    baseHttpClient: OkHttpClient? = null
) {
    private val prefs = context.getSharedPreferences("baanlink_update_prefs", Context.MODE_PRIVATE)
    private val client = (baseHttpClient?.newBuilder() ?: OkHttpClient.Builder())
        .pingInterval(0, TimeUnit.MILLISECONDS)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _state = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val state: StateFlow<UpdateCheckState> = _state.asStateFlow()

    suspend fun checkForUpdates(manual: Boolean = false) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val lastCheck = prefs.getLong(KEY_LAST_CHECK_MS, 0L)
        if (!manual && now - lastCheck < AUTO_CHECK_INTERVAL_MS) {
            return@withContext
        }

        if (!hasInternetConnection()) {
            if (manual) {
                _state.value = UpdateCheckState.Error("ไม่มีอินเทอร์เน็ตสำหรับตรวจหาเวอร์ชันใหม่")
            }
            return@withContext
        }

        // Don't interrupt an active download or already-downloaded ready-to-install state on passive checks
        if (!manual && (_state.value is UpdateCheckState.Downloading || _state.value is UpdateCheckState.ReadyToInstall)) {
            return@withContext
        }

        if (manual) _state.value = UpdateCheckState.Checking

        try {
            val req = Request.Builder()
                .url(RELEASES_API_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "BaanLink-Android/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    if (manual) {
                        _state.value = UpdateCheckState.Error("ตรวจหาอัปเดตไม่สำเร็จ (HTTP ${resp.code})")
                    }
                    return@withContext
                }
                val body = resp.body?.string().orEmpty()
                prefs.edit().putLong(KEY_LAST_CHECK_MS, now).apply()

                val latest = parseLatestApkRelease(body)
                if (latest != null && isNewerVersion(latest.versionName, BuildConfig.VERSION_NAME)) {
                    _state.value = UpdateCheckState.Available(latest)
                } else if (manual) {
                    _state.value = UpdateCheckState.UpToDate
                }
            }
        } catch (_: Exception) {
            if (manual) {
                _state.value = UpdateCheckState.Error("ไม่มีอินเทอร์เน็ตสำหรับตรวจหาเวอร์ชันใหม่")
            }
        }
    }

    /**
     * Piggybacks on MeshWatchdogWorker (at most once every 12h when internet is available):
     * posts at most ONE quiet, dismissible notification per new release tag for always-active phones.
     */
    suspend fun checkForUpdatesInBackgroundAndNotify() = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val lastBgCheck = prefs.getLong(KEY_LAST_BG_CHECK_MS, 0L)
        if (now - lastBgCheck < BACKGROUND_NOTIFY_INTERVAL_MS) return@withContext
        if (!hasInternetConnection()) return@withContext

        try {
            val req = Request.Builder()
                .url(RELEASES_API_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "BaanLink-Android/${BuildConfig.VERSION_NAME}")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext
                val body = resp.body?.string().orEmpty()
                prefs.edit()
                    .putLong(KEY_LAST_BG_CHECK_MS, now)
                    .putLong(KEY_LAST_CHECK_MS, now)
                    .apply()
                val latest = parseLatestApkRelease(body) ?: return@withContext
                if (!isNewerVersion(latest.versionName, BuildConfig.VERSION_NAME)) return@withContext

                if (_state.value !is UpdateCheckState.Downloading && _state.value !is UpdateCheckState.ReadyToInstall) {
                    _state.value = UpdateCheckState.Available(latest)
                }
                val lastNotified = prefs.getString(KEY_LAST_NOTIFIED_TAG, null)
                if (lastNotified != latest.tagName) {
                    prefs.edit().putString(KEY_LAST_NOTIFIED_TAG, latest.tagName).apply()
                    showQuietUpdateNotification(latest)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun hasInternetConnection(): Boolean {
        return try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    private fun showQuietUpdateNotification(info: AppUpdateInfo) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_UPDATE,
                "แจ้งเตือนอัปเดต BaanLink",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "แจ้งเตือนแบบเงียบเมื่อมี BaanLink เวอร์ชันใหม่พร้อมติดตั้ง"
            }
            nm.createNotificationChannel(channel)

            val openIntent = PendingIntent.getActivity(
                context,
                UPDATE_NOTIF_ID,
                Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val notif = NotificationCompat.Builder(context, CHANNEL_UPDATE)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("มี BaanLink เวอร์ชันใหม่ v${info.versionName}")
                .setContentText("แตะเพื่อเปิดแอปและกดอัปเดต (ไม่บังคับ)")
                .setAutoCancel(true)
                .setSilent(true)
                .setContentIntent(openIntent)
                .build()
            nm.notify(UPDATE_NOTIF_ID, notif)
        } catch (_: Exception) {
        }
    }

    suspend fun downloadUpdate(info: AppUpdateInfo): File? = withContext(Dispatchers.IO) {
        _state.value = UpdateCheckState.Downloading(info, 0)
        try {
            val req = Request.Builder()
                .url(info.apkDownloadUrl)
                .header("User-Agent", "BaanLink-Android/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    _state.value = UpdateCheckState.Error("ดาวน์โหลดไม่สำเร็จ (HTTP ${resp.code})")
                    return@withContext null
                }
                val body = resp.body ?: run {
                    _state.value = UpdateCheckState.Error("ไม่พบไฟล์ APK บน GitHub")
                    return@withContext null
                }
                val totalBytes = body.contentLength().takeIf { it > 0 } ?: info.apkSizeBytes
                val dir = File(context.cacheDir, "apk_share").apply { mkdirs() }
                val outFile = File(dir, "BaanLink-${info.versionName}.apk")

                body.byteStream().use { input ->
                    FileOutputStream(outFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var downloaded = 0L
                        var lastPct = -1
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0) {
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    _state.value = UpdateCheckState.Downloading(info, pct)
                                }
                            }
                        }
                        output.flush()
                    }
                }
                _state.value = UpdateCheckState.ReadyToInstall(info, outFile)
                outFile
            }
        } catch (_: Exception) {
            _state.value = UpdateCheckState.Error("ดาวน์โหลดสะดุด กรุณาลองใหม่เมื่อมีเน็ต")
            null
        }
    }

    fun canInstallApks(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun buildInstallPermissionIntent(): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun buildInstallApkIntent(apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun dismissNotice() {
        _state.value = UpdateCheckState.Idle
    }

    companion object {
        const val GITHUB_REPO = "moo2120/BaanLink"
        private const val RELEASES_API_URL =
            "https://api.github.com/repos/$GITHUB_REPO/releases?per_page=10"
        private const val KEY_LAST_CHECK_MS = "last_check_ms"
        private const val KEY_LAST_BG_CHECK_MS = "last_bg_check_ms"
        private const val KEY_LAST_NOTIFIED_TAG = "last_notified_tag"
        private const val AUTO_CHECK_INTERVAL_MS = 60L * 60 * 1000 // 1 hour on app resume
        private const val BACKGROUND_NOTIFY_INTERVAL_MS = 12L * 60 * 60 * 1000 // 12 hours quiet bg notify
        private const val CHANNEL_UPDATE = "baanlink_app_update"
        private const val UPDATE_NOTIF_ID = 3099

        /**
         * Parses GitHub /releases JSON array and returns the newest non-draft release
         * that carries an .apk asset (supports both vX.Y.Z and emergency-comm-vX.Y.Z tags).
         */
        fun parseLatestApkRelease(jsonBody: String): AppUpdateInfo? {
            return try {
                val arr = JSONArray(jsonBody)
                for (i in 0 until arr.length()) {
                    val rel = arr.getJSONObject(i)
                    if (rel.optBoolean("draft", false) || rel.optBoolean("prerelease", false)) continue
                    val tag = rel.optString("tag_name", "").trim()
                    val version = extractSemVer(tag) ?: continue
                    val assets = rel.optJSONArray("assets") ?: continue
                    for (j in 0 until assets.length()) {
                        val asset = assets.getJSONObject(j)
                        val name = asset.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            val url = asset.optString("browser_download_url", "")
                            if (url.startsWith("https://")) {
                                return AppUpdateInfo(
                                    versionName = version,
                                    tagName = tag,
                                    apkDownloadUrl = url,
                                    releaseNotes = rel.optString("body", "").trim(),
                                    apkSizeBytes = asset.optLong("size", 0L)
                                )
                            }
                        }
                    }
                }
                null
            } catch (_: Exception) {
                null
            }
        }

        fun extractSemVer(tag: String): String? {
            val regex = Regex("""(\d+)\.(\d+)\.(\d+)""")
            val match = regex.find(tag) ?: return null
            return match.value
        }

        fun isNewerVersion(remote: String, current: String): Boolean {
            val r = parseVersionTuple(remote) ?: return false
            val c = parseVersionTuple(current) ?: return false
            if (r.first != c.first) return r.first > c.first
            if (r.second != c.second) return r.second > c.second
            return r.third > c.third
        }

        private fun parseVersionTuple(ver: String): Triple<Int, Int, Int>? {
            val clean = extractSemVer(ver) ?: return null
            val parts = clean.split(".")
            if (parts.size != 3) return null
            return Triple(parts[0].toInt(), parts[1].toInt(), parts[2].toInt())
        }
    }
}
