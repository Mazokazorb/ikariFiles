package com.mazokazorb.ikarifiles.storage

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import com.mazokazorb.ikarifiles.model.ApkInfoItem
import com.mazokazorb.ikarifiles.model.DuplicateGroup
import com.mazokazorb.ikarifiles.model.FileCategory
import com.mazokazorb.ikarifiles.model.InstalledAppItem
import com.mazokazorb.ikarifiles.model.JunkItem
import com.mazokazorb.ikarifiles.model.JunkType
import com.mazokazorb.ikarifiles.model.classifyExtension
import com.mazokazorb.ikarifiles.util.FormatUtils
import java.io.File

object StorageTools {

    fun calculateFolderSize(dir: File, maxDepth: Int = 8): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        if (maxDepth <= 0) return 0L
        var total = 0L
        val children = runCatching { dir.listFiles() }.getOrNull() ?: return 0L
        for (c in children) {
            total += if (c.isDirectory) calculateFolderSize(c, maxDepth - 1) else c.length()
        }
        return total
    }

    data class StorageBreakdown(
        val byCategory: Map<FileCategory, Long>,
        val largestFiles: List<File>,
        val totalScanned: Long
    )

    @Volatile
    private var cachedBreakdown: StorageBreakdown? = null
    @Volatile
    private var cachedBreakdownAtMs: Long = 0L
    private const val BREAKDOWN_TTL_MS = 5L * 60L * 1000L

    fun analyzeStorage(
        root: File = Environment.getExternalStorageDirectory(),
        forceRefresh: Boolean = false
    ): StorageBreakdown {
        val now = System.currentTimeMillis()
        val cached = cachedBreakdown
        if (!forceRefresh && cached != null && (now - cachedBreakdownAtMs) < BREAKDOWN_TTL_MS) {
            return cached
        }
        val catMap = mutableMapOf<FileCategory, Long>()
        val topFiles = mutableListOf<File>()
        var total = 0L
        root.walkTopDown()
            .onEnter { it.name != "proc" && it.name != "sys" }
            .filter { it.isFile }
            .forEach { f ->
                val len = f.length()
                total += len
                val cat = classifyExtension(f.extension)
                catMap[cat] = (catMap[cat] ?: 0L) + len
                topFiles.add(f)
            }
        val sortedTop = topFiles.sortedByDescending { it.length() }.take(50)
        val result = StorageBreakdown(catMap, sortedTop, total)
        cachedBreakdown = result
        cachedBreakdownAtMs = System.currentTimeMillis()
        return result
    }

    fun findDuplicates(
        root: File = Environment.getExternalStorageDirectory(),
        minSizeBytes: Long = 1024L,
        onProgress: (Int) -> Unit = {}
    ): List<DuplicateGroup> {
        val bySize = HashMap<Long, MutableList<File>>()
        var scanned = 0
        root.walkTopDown()
            .onEnter { !it.absolutePath.contains("/Android/data/") && !it.absolutePath.contains("/Android/obb/") }
            .filter { it.isFile && it.length() >= minSizeBytes }
            .forEach { f ->
                scanned++
                if (scanned % 200 == 0) onProgress(scanned)
                bySize.getOrPut(f.length()) { mutableListOf() }.add(f)
            }
        val groups = mutableListOf<DuplicateGroup>()
        for ((size, files) in bySize) {
            if (files.size < 2) continue
            val byHash = HashMap<String, MutableList<File>>()
            for (f in files) {
                val hash = runCatching { FormatUtils.computeHash(f, "SHA-256") }.getOrNull() ?: continue
                byHash.getOrPut(hash) { mutableListOf() }.add(f)
            }
            for ((hash, dupes) in byHash) {
                if (dupes.size >= 2) {
                    groups.add(DuplicateGroup(hash, size, dupes.sortedBy { it.lastModified() }))
                }
            }
        }
        return groups.sortedByDescending { it.wastedBytes }
    }

    fun scanJunk(context: Context): List<JunkItem> {
        val items = mutableListOf<JunkItem>()
        val root = Environment.getExternalStorageDirectory()

        // 1. Own app cache
        val appCacheSize = calculateFolderSize(context.cacheDir)
        if (appCacheSize > 0) {
            items.add(JunkItem(context.cacheDir, JunkType.APP_CACHE, appCacheSize, "Cache interno do IkariFiles"))
        }
        context.externalCacheDir?.let { ext ->
            val sz = calculateFolderSize(ext)
            if (sz > 0) items.add(JunkItem(ext, JunkType.APP_CACHE, sz, "Cache externo do IkariFiles"))
        }

        // 2. Accessible Android/data/*/cache (where permitted)
        val androidData = File(root, "Android/data")
        if (androidData.exists() && androidData.canRead()) {
            androidData.listFiles()?.forEach { pkgDir ->
                val c = File(pkgDir, "cache")
                if (c.exists() && c.isDirectory && c.canRead()) {
                    val sz = calculateFolderSize(c, 4)
                    if (sz > 0) {
                        items.add(JunkItem(c, JunkType.DATA_CACHE, sz, "Cache: ${pkgDir.name}"))
                    }
                }
            }
        }

        // 3. Thumbnails, temp files, partial downloads, empty folders
        val tempExts = setOf("tmp", "temp", "bak", "log", "cache")
        val partialExts = setOf("part", "crdownload", "download")
        val emptyDirs = mutableListOf<File>()

        root.walkTopDown()
            .maxDepth(6)
            .onEnter { !it.absolutePath.contains("/Android/data/") && !it.absolutePath.contains("/Android/obb/") }
            .forEach { f ->
                if (f.isDirectory) {
                    if (f.name.equals(".thumbnails", ignoreCase = true) || f.name.equals("thumbnails", ignoreCase = true)) {
                        val sz = calculateFolderSize(f, 3)
                        if (sz > 0) items.add(JunkItem(f, JunkType.THUMBNAIL, sz, "Miniaturas: ${f.parentFile?.name ?: ""}/${f.name}"))
                    } else if (f != root && (f.listFiles()?.isEmpty() == true) && !f.name.startsWith("DCIM") && !f.name.startsWith("Download")) {
                        emptyDirs.add(f)
                    }
                } else {
                    val ext = f.extension.lowercase()
                    when {
                        ext in tempExts -> items.add(JunkItem(f, JunkType.TEMP_FILE, f.length(), "Temp: ${f.name}"))
                        ext in partialExts -> items.add(JunkItem(f, JunkType.PARTIAL_DOWNLOAD, f.length(), "Download incompleto: ${f.name}"))
                    }
                }
            }

        emptyDirs.take(80).forEach { dir ->
            items.add(JunkItem(dir, JunkType.EMPTY_FOLDER, 0L, "Pasta vazia: ${dir.name}", selected = false))
        }
        return items.sortedByDescending { it.sizeBytes }
    }

    fun cleanJunk(items: List<JunkItem>): Pair<Int, Long> {
        var count = 0
        var freed = 0L
        items.filter { it.selected }.forEach { item ->
            val ok = runCatching {
                if (item.type == JunkType.APP_CACHE) {
                    item.file.listFiles()?.forEach { it.deleteRecursively() }
                    true
                } else {
                    runCatching { item.file.deleteRecursively() }.getOrDefault(false)
                }
            }.getOrDefault(false)
            if (ok) {
                count++
                freed += item.sizeBytes
            }
        }
        return count to freed
    }

    fun findApks(context: Context, root: File = Environment.getExternalStorageDirectory()): List<ApkInfoItem> {
        val pm = context.packageManager
        val list = mutableListOf<ApkInfoItem>()
        root.walkTopDown()
            .onEnter { !it.absolutePath.contains("/Android/data/") && !it.absolutePath.contains("/Android/obb/") }
            .filter { it.isFile && it.extension.equals("apk", ignoreCase = true) }
            .forEach { f ->
                val info = runCatching { pm.getPackageArchiveInfo(f.absolutePath, 0) }.getOrNull()
                if (info != null) {
                    val appInfo = info.applicationInfo
                    appInfo?.sourceDir = f.absolutePath
                    appInfo?.publicSourceDir = f.absolutePath
                    val label = runCatching { appInfo?.let { pm.getApplicationLabel(it).toString() } }.getOrNull() ?: f.nameWithoutExtension
                    val icon = runCatching { appInfo?.let { pm.getApplicationIcon(it) } }.getOrNull()
                    val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
                    val status = runCatching {
                        val inst = pm.getPackageInfo(info.packageName, 0)
                        val instCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) inst.longVersionCode else @Suppress("DEPRECATION") inst.versionCode.toLong()
                        when {
                            instCode == vCode -> "Instalado (mesma versão)"
                            instCode > vCode -> "Antigo (instalada v${inst.versionName})"
                            else -> "Atualização (instalada v${inst.versionName})"
                        }
                    }.getOrDefault("Não instalado")
                    list.add(
                        ApkInfoItem(
                            file = f,
                            appName = label,
                            packageName = info.packageName,
                            versionName = info.versionName ?: "?",
                            versionCode = vCode,
                            sizeBytes = f.length(),
                            installedStatus = status,
                            icon = icon
                        )
                    )
                } else {
                    list.add(
                        ApkInfoItem(
                            file = f,
                            appName = f.name,
                            packageName = "Pacote inválido/corrompido",
                            versionName = "-",
                            versionCode = 0L,
                            sizeBytes = f.length(),
                            installedStatus = "Não verificado"
                        )
                    )
                }
            }
        return list.sortedByDescending { it.sizeBytes }
    }

    fun listInstalledApps(context: Context, includeSystem: Boolean): List<InstalledAppItem> {
        val pm = context.packageManager
        val packages = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        return packages.mapNotNull { app ->
            val isSys = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (!includeSystem && isSys) return@mapNotNull null
            val pkgInfo = runCatching { pm.getPackageInfo(app.packageName, 0) }.getOrNull() ?: return@mapNotNull null
            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pkgInfo.longVersionCode else @Suppress("DEPRECATION") pkgInfo.versionCode.toLong()
            val apkFile = File(app.sourceDir)
            InstalledAppItem(
                appName = runCatching { pm.getApplicationLabel(app).toString() }.getOrDefault(app.packageName),
                packageName = app.packageName,
                versionName = pkgInfo.versionName ?: "?",
                versionCode = vCode,
                apkPath = app.sourceDir,
                sizeBytes = apkFile.length(),
                installTime = pkgInfo.firstInstallTime,
                isSystem = isSys,
                targetSdk = app.targetSdkVersion,
                icon = runCatching { pm.getApplicationIcon(app) }.getOrNull()
            )
        }.sortedBy { it.appName.lowercase() }
    }

    fun exportInstalledApk(app: InstalledAppItem): File {
        val destDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        destDir.mkdirs()
        val safeName = app.appName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val dest = File(destDir, "${safeName}_v${app.versionName}.apk")
        File(app.apkPath).copyTo(dest, overwrite = true)
        return dest
    }
}
