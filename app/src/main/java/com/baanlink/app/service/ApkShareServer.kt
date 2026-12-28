package com.baanlink.app.service

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket

/**
 * Offline APK Distribution helper:
 * 1. Exports the running app's own APK via FileProvider for Android Share / Bluetooth / Quick Share
 * 2. Runs a tiny embedded HTTP server on port 8787 so another phone on the same Wi-Fi/Hotspot
 *    can scan a QR code and download BaanLink.apk directly in a browser with zero internet.
 */
object ApkShareHelper {
    private const val SERVER_PORT = 8787
    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null

    fun prepareApkFile(context: Context): File? {
        return try {
            val sourceApk = File(context.applicationInfo.sourceDir)
            if (!sourceApk.exists()) return null
            val dir = File(context.cacheDir, "apk_share").apply { mkdirs() }
            val outFile = File(dir, "BaanLink.apk")
            sourceApk.copyTo(outFile, overwrite = true)
            outFile
        } catch (_: Exception) {
            null
        }
    }

    fun createShareIntent(context: Context): Intent? {
        val apkFile = prepareApkFile(context) ?: return null
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "ติดตั้งแอป BaanLink (สื่อสารครอบครัวไร้เน็ต)")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun getLocalIpAddress(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            for (ni in interfaces) {
                if (!ni.isUp || ni.isLoopback) continue
                for (addr in ni.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                            return ip
                        }
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    fun startLocalHttpServer(context: Context, scope: CoroutineScope): String? {
        stopLocalHttpServer()
        val apkFile = prepareApkFile(context) ?: return null
        val ip = getLocalIpAddress() ?: return null

        return try {
            val socket = ServerSocket(SERVER_PORT)
            serverSocket = socket
            serverJob = scope.launch(Dispatchers.IO) {
                while (isActive && !socket.isClosed) {
                    val client = try {
                        socket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch(Dispatchers.IO) {
                        try {
                            val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                            val requestLine = reader.readLine() ?: ""
                            val out = client.getOutputStream()
                            if (requestLine.contains("/BaanLink.apk")) {
                                val header = buildString {
                                    append("HTTP/1.1 200 OK\r\n")
                                    append("Content-Type: application/vnd.android.package-archive\r\n")
                                    append("Content-Disposition: attachment; filename=\"BaanLink.apk\"\r\n")
                                    append("Content-Length: ${apkFile.length()}\r\n")
                                    append("Connection: close\r\n\r\n")
                                }
                                out.write(header.toByteArray())
                                apkFile.inputStream().use { it.copyTo(out) }
                                out.flush()
                            } else {
                                val html = """
                                    <!DOCTYPE html>
                                    <html lang="th"><head><meta charset="utf-8">
                                    <meta name="viewport" content="width=device-width,initial-scale=1">
                                    <title>ดาวน์โหลด BaanLink</title>
                                    <style>body{font-family:sans-serif;text-align:center;padding:40px 20px;background:#f0fdfa;color:#134e4a}
                                    a{display:inline-block;margin-top:20px;padding:16px 32px;background:#0f766e;color:#fff;text-decoration:none;border-radius:14px;font-size:20px;font-weight:bold}</style>
                                    </head><body>
                                    <h1>BaanLink</h1>
                                    <p>แอปสื่อสารครอบครัวแบบไร้เน็ต (Bluetooth / Wi-Fi Direct / Nostr)</p>
                                    <a href="/BaanLink.apk">ดาวน์โหลดไฟล์ BaanLink.apk</a>
                                    </body></html>
                                """.trimIndent().toByteArray()
                                val header = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${html.size}\r\nConnection: close\r\n\r\n"
                                out.write(header.toByteArray())
                                out.write(html)
                                out.flush()
                            }
                        } catch (_: Exception) {
                        } finally {
                            try {
                                client.close()
                            } catch (_: Exception) {
                            }
                        }
                    }
                }
            }
            "http://$ip:$SERVER_PORT/"
        } catch (_: Exception) {
            stopLocalHttpServer()
            null
        }
    }

    fun stopLocalHttpServer() {
        serverJob?.cancel()
        serverJob = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
    }
}
