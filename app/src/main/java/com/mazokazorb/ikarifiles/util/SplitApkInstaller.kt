package com.mazokazorb.ikarifiles.util

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import com.mazokazorb.ikarifiles.MainActivity
import net.lingala.zip4j.ZipFile as Zip4jFile
import java.io.File
import java.io.FileInputStream

/**
 * Installs split APK bundles (`.apks`, `.xapk`, `.apkm`) using Android's native
 * [PackageInstaller.Session] API. Works completely offline without Shizuku or root.
 */
object SplitApkInstaller {

    const val ACTION_SPLIT_INSTALL_STATUS = "com.mazokazorb.ikarifiles.ACTION_SPLIT_INSTALL_STATUS"
    private val BUNDLE_EXTS = setOf("apks", "xapk", "apkm")

    private fun toast(context: Context, msg: String, duration: Int = Toast.LENGTH_SHORT) {
        Handler(Looper.getMainLooper()).post { Toast.makeText(context, msg, duration).show() }
    }

    fun isSplitBundle(file: File): Boolean = file.extension.lowercase() in BUNDLE_EXTS

    fun install(context: Context, bundleFile: File, isPt: Boolean = true) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            toast(
                context,
                if (isPt) "Ative 'Instalar apps desconhecidos' para o IkariFiles." else "Enable 'Install unknown apps' for IkariFiles.",
                Toast.LENGTH_LONG
            )
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
            return
        }

        val tmpDir = File(context.cacheDir, "split_apk_${System.currentTimeMillis()}").apply { mkdirs() }
        var session: PackageInstaller.Session? = null
        try {
            val zf = Zip4jFile(bundleFile)
            val apkHeaders = zf.fileHeaders.filter { !it.isDirectory && it.fileName.lowercase().endsWith(".apk") }
            if (apkHeaders.isEmpty()) {
                throw IllegalArgumentException(
                    if (isPt) "Nenhum arquivo .apk encontrado dentro de ${bundleFile.name}."
                    else "No .apk entries found inside ${bundleFile.name}."
                )
            }

            apkHeaders.forEach { header -> zf.extractFile(header, tmpDir.absolutePath) }
            val apkFiles = tmpDir.walkTopDown().filter { it.isFile && it.extension.lowercase() == "apk" }.toList()
            if (apkFiles.isEmpty()) {
                throw IllegalStateException(
                    if (isPt) "Falha ao extrair os APKs do pacote." else "Failed to extract APKs from bundle."
                )
            }

            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            val sessionId = installer.createSession(params)
            session = installer.openSession(sessionId)

            val buf = ByteArray(65536)
            for (apk in apkFiles) {
                session.openWrite(apk.name, 0L, apk.length()).use { out ->
                    FileInputStream(apk).use { inp ->
                        while (true) {
                            val read = inp.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                        }
                    }
                    session.fsync(out)
                }
            }

            val callbackIntent = Intent(context, MainActivity::class.java).apply {
                action = ACTION_SPLIT_INSTALL_STATUS
            }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingIntent = PendingIntent.getActivity(context, sessionId, callbackIntent, flags)
            session.commit(pendingIntent.intentSender)
            toast(
                context,
                if (isPt) "Preparando instalação de ${apkFiles.size} parte(s)..." else "Preparing install of ${apkFiles.size} part(s)...",
                Toast.LENGTH_SHORT
            )
        } catch (t: Throwable) {
            runCatching { session?.abandon() }
            toast(
                context,
                t.localizedMessage ?: if (isPt) "Erro ao instalar pacote" else "Failed to install bundle",
                Toast.LENGTH_LONG
            )
        } finally {
            runCatching { tmpDir.deleteRecursively() }
        }
    }
}
