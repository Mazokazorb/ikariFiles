package com.mazokazorb.ikarifiles.util

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.view.PixelCopy
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import com.mazokazorb.ikarifiles.BuildConfig
import com.mazokazorb.ikarifiles.IkariFilesApp
import java.io.File
import java.io.FileOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.MessageDigest
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FormatUtils {
    private val sizeFmt = DecimalFormat("0.#")
    private val dateFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

    fun formatBytes(bytes: Long): String {
        if (bytes < 0) return "--"
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return "${sizeFmt.format(kb)} KB"
        val mb = kb / 1024.0
        if (mb < 1024) return "${sizeFmt.format(mb)} MB"
        val gb = mb / 1024.0
        return "${DecimalFormat("0.##").format(gb)} GB"
    }

    fun formatDuration(ms: Long): String {
        if (ms <= 0) return "0:00"
        val totalSec = ms / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%d:%02d", m, s)
        }
    }

    fun formatDate(timestamp: Long): String {
        if (timestamp <= 0) return "--"
        return dateFmt.format(Date(timestamp))
    }

    fun getStorageStats(): Triple<Long, Long, Long> {
        return runCatching {
            val stat = StatFs(Environment.getExternalStorageDirectory().path)
            val total = stat.totalBytes
            val free = stat.availableBytes
            val used = (total - free).coerceAtLeast(0L)
            Triple(used, free, total)
        }.getOrDefault(Triple(0L, 0L, 1L))
    }

    fun getLocalIpAddress(context: Context): String {
        // Try NetworkInterface first (works reliably on Wi-Fi, hotspot, Ethernet, TV)
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: continue
                        if (host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("172.")) {
                            return host
                        }
                    }
                }
            }
        }
        // Fallback WifiManager
        return runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            val ip = wm.connectionInfo.ipAddress
            if (ip != 0) {
                "${ip and 0xFF}.${ip shr 8 and 0xFF}.${ip shr 16 and 0xFF}.${ip shr 24 and 0xFF}"
            } else {
                "127.0.0.1"
            }
        }.getOrDefault("127.0.0.1")
    }

    fun computeHash(file: File, algorithm: String = "SHA-256"): String {
        val digest = MessageDigest.getInstance(algorithm)
        file.inputStream().buffered(65536).use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun copyToClipboard(context: Context, label: String, text: String, toastMsg: String? = null) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        if (toastMsg != null) {
            Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
        }
    }

    fun mimeTypeFor(file: File): String {
        val ext = file.extension.lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: when (ext) {
            "mkv" -> "video/x-matroska"
            "apk" -> "application/vnd.android.package-archive"
            "7z" -> "application/x-7z-compressed"
            "rar" -> "application/x-rar-compressed"
            "tar" -> "application/x-tar"
            "gz", "tgz" -> "application/gzip"
            else -> "*/*"
        }
    }

    fun openExternal(context: Context, file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeTypeFor(file))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(Intent.createChooser(intent, file.name)) }
        }.onFailure {
            Toast.makeText(context, it.localizedMessage ?: "Cannot open file", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareFile(context: Context, file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeTypeFor(file)
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching { context.startActivity(Intent.createChooser(intent, file.name)) }
        }.onFailure {
            Toast.makeText(context, it.localizedMessage ?: "Share failed", Toast.LENGTH_SHORT).show()
        }
    }

    fun installApk(context: Context, file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
        }.onFailure {
            Toast.makeText(context, it.localizedMessage ?: "Install failed", Toast.LENGTH_SHORT).show()
        }
    }

    fun hasAllFilesPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            context.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }
    }

    fun diagnosticsText(): String {
        return buildString {
            appendLine("App: IkariFiles ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Flavor: ${if (BuildConfig.IS_PLAY_STORE) "playStore" else "direct"}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
        }
    }

    fun sendBugReport(activity: Activity, description: String) {
        val reportDir = File(activity.cacheDir, "bug_reports").apply { mkdirs() }
        val logFile = File(reportDir, "ikarifiles_log.txt")
        logFile.writeText(
            diagnosticsText() + "\n--- Description ---\n$description\n\n--- Logs ---\n" + IkariFilesApp.getLogsText()
        )
        val window = activity.window
        val decor = window.decorView
        val screenshotFile = File(reportDir, "screen.jpg")
        val launchEmail: (Boolean) -> Unit = { hasShot ->
            val uris = arrayListOf(
                FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", logFile)
            )
            if (hasShot && screenshotFile.exists()) {
                uris.add(FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", screenshotFile))
            }
            val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "message/rfc822"
                putExtra(Intent.EXTRA_EMAIL, arrayOf("mazokazorb@gmail.com"))
                putExtra(Intent.EXTRA_SUBJECT, "IkariFiles Bug Report v${BuildConfig.VERSION_NAME}")
                putExtra(Intent.EXTRA_TEXT, "$description\n\n${diagnosticsText()}")
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching {
                activity.startActivity(Intent.createChooser(intent, "Enviar relatório"))
            }.onFailure {
                Toast.makeText(activity, "Nenhum app de email encontrado", Toast.LENGTH_SHORT).show()
            }
        }
        if (decor.width > 0 && decor.height > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val bmp = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
            runCatching {
                PixelCopy.request(window, bmp, { result ->
                    if (result == PixelCopy.SUCCESS) {
                        FileOutputStream(screenshotFile).use {
                            bmp.compress(Bitmap.CompressFormat.JPEG, 70, it)
                        }
                        launchEmail(true)
                    } else {
                        launchEmail(false)
                    }
                }, Handler(Looper.getMainLooper()))
            }.onFailure { launchEmail(false) }
        } else {
            launchEmail(false)
        }
    }
}
