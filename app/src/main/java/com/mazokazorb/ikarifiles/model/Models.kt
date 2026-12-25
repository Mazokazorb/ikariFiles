package com.mazokazorb.ikarifiles.model

import android.graphics.drawable.Drawable
import android.os.Environment
import java.io.File

enum class AppThemeMode(val id: String) {
    DARK("dark"),
    LIGHT("light"),
    OLED("oled")
}

enum class AppLang(val id: String) {
    PT("pt"),
    EN("en")
}

enum class FileCategory {
    FOLDER,
    VIDEO,
    AUDIO,
    IMAGE,
    TEXT,
    PDF,
    ARCHIVE,
    APK,
    DOCUMENT,
    OTHER
}

enum class SortBy {
    NAME,
    SIZE,
    DATE,
    TYPE
}

enum class ViewMode {
    LIST,
    GRID,
    SIZE_MAP
}

enum class FileTagColor(val id: String, val hex: Long, val labelPt: String, val labelEn: String) {
    RED("red", 0xFFFF5A5F, "Vermelho", "Red"),
    AMBER("amber", 0xFFFFB74D, "Amarelo", "Yellow"),
    GREEN("green", 0xFF1DB954, "Verde", "Green"),
    BLUE("blue", 0xFF2196F3, "Azul", "Blue"),
    PURPLE("purple", 0xFFBA68C8, "Roxo", "Purple")
}

data class FileEntry(
    val file: File,
    val name: String = file.name,
    val path: String = file.absolutePath,
    val isDirectory: Boolean = file.isDirectory,
    val sizeBytes: Long = if (file.isDirectory) -1L else file.length(),
    val lastModified: Long = file.lastModified(),
    val isHidden: Boolean = file.isHidden || file.name.startsWith("."),
    val childCount: Int = -1,
    val category: FileCategory = if (file.isDirectory) FileCategory.FOLDER else classifyExtension(file.extension)
)

fun classifyExtension(extRaw: String): FileCategory {
    return when (extRaw.lowercase()) {
        "mp4", "mkv", "webm", "avi", "mov", "flv", "wmv", "m4v", "3gp", "ts", "mts" -> FileCategory.VIDEO
        "mp3", "m4a", "flac", "wav", "ogg", "opus", "aac", "wma", "amr", "mid" -> FileCategory.AUDIO
        "jpg", "jpeg", "png", "webp", "bmp", "gif", "heic", "heif" -> FileCategory.IMAGE
        "pdf" -> FileCategory.PDF
        "txt", "md", "json", "xml", "kt", "java", "py", "js", "ts", "tsx", "jsx",
        "html", "htm", "css", "csv", "log", "ini", "conf", "cfg", "sh", "yaml", "yml",
        "toml", "gradle", "pro", "sql", "c", "cpp", "h", "rs", "go", "lrc" -> FileCategory.TEXT
        "zip", "7z", "tar", "gz", "tgz", "bz2", "tbz2", "xz", "txz", "lz4", "tlz4", "rar", "cbr", "cbz", "jar", "mtz", "iso", "arj", "001", "z01" -> FileCategory.ARCHIVE
        "apk", "apks", "xapk", "apkm" -> FileCategory.APK
        "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "epub" -> FileCategory.DOCUMENT
        else -> FileCategory.OTHER
    }
}

data class FtpConfig(
    val port: Int = 2121,
    val anonymous: Boolean = false,
    val username: String = "USER",
    val password: String = "482917",
    val rootPath: String = Environment.getExternalStorageDirectory().absolutePath,
    val readOnly: Boolean = false
)

data class FtpServerState(
    val running: Boolean = false,
    val ipAddress: String = "",
    val port: Int = 2121,
    val username: String = "",
    val password: String = "",
    val anonymous: Boolean = false,
    val connectedClients: Int = 0,
    val lastEvent: String = "",
    val error: String? = null
) {
    val connectionUrl: String
        get() {
            if (ipAddress.isBlank()) return ""
            return if (anonymous) {
                "ftp://$ipAddress:$port"
            } else {
                "ftp://$username:$password@$ipAddress:$port"
            }
        }
}

data class FtpRemoteEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L,
    val rawDate: String = ""
)

data class ArchiveEntryItem(
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val compressedBytes: Long = -1L,
    val isEncrypted: Boolean = false
)

data class DuplicateGroup(
    val hash: String,
    val sizeBytes: Long,
    val files: List<File>
) {
    val wastedBytes: Long get() = sizeBytes * (files.size - 1).coerceAtLeast(0)
}

enum class JunkType {
    APP_CACHE,
    DATA_CACHE,
    TEMP_FILE,
    THUMBNAIL,
    PARTIAL_DOWNLOAD,
    EMPTY_FOLDER
}

data class JunkItem(
    val file: File,
    val type: JunkType,
    val sizeBytes: Long,
    val label: String,
    val selected: Boolean = true
)

data class ApkInfoItem(
    val file: File,
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val sizeBytes: Long,
    val installedStatus: String,
    val icon: Drawable? = null
)

data class InstalledAppItem(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val apkPath: String,
    val sizeBytes: Long,
    val installTime: Long,
    val isSystem: Boolean,
    val targetSdk: Int,
    val icon: Drawable? = null
)

data class VideoChapter(
    val index: Int,
    val title: String,
    val startMs: Long,
    val endMs: Long,
    val isCustom: Boolean = false
)

data class AudioTrackItem(
    val file: File,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long
)

data class FolderDiffItem(
    val relativePath: String,
    val fileA: File?,
    val fileB: File?,
    val status: DiffStatus
)

enum class DiffStatus {
    ONLY_A,
    ONLY_B,
    DIFFERENT,
    IDENTICAL
}

sealed class AppRoute {
    data object Home : AppRoute()
    data object MediaHub : AppRoute()
    data object ToolsHub : AppRoute()
    data class Explorer(val initialPath: String) : AppRoute()
    data class VideoPlayer(val path: String) : AppRoute()
    data class MusicPlayer(val initialPath: String? = null) : AppRoute()
    data class TextEditor(val path: String) : AppRoute()
    data class PdfViewer(val path: String) : AppRoute()
    data class EpubReader(val path: String) : AppRoute()
    data class CategoryBrowser(val category: String) : AppRoute()
    data class TvCast(val path: String) : AppRoute()
    data class ImageEditor(val path: String) : AppRoute()
    data class ArchiveBrowser(val path: String) : AppRoute()
    data object FtpHost : AppRoute()
    data class FtpClient(val initialUrl: String? = null) : AppRoute()
    data object QrScanner : AppRoute()
    data object StorageAnalyzer : AppRoute()
    data object Duplicates : AppRoute()
    data object CacheCleaner : AppRoute()
    data object ApkFinder : AppRoute()
    data object AppManager : AppRoute()
    data object PrivateVault : AppRoute()
    data object Trash : AppRoute()
    data object FolderCompare : AppRoute()
    data object FavoritesTags : AppRoute()
    data object Settings : AppRoute()
    data object About : AppRoute()
}
