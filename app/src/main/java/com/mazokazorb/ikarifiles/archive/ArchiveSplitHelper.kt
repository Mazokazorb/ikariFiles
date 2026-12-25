package com.mazokazorb.ikarifiles.archive

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class ArchiveTestResult(
    val totalFiles: Int,
    val okFiles: Int,
    val failedEntries: List<String> = emptyList()
) {
    val allOk: Boolean get() = failedEntries.isEmpty() && okFiles == totalFiles
}

/**
 * Pure-Kotlin helper for detecting, sorting and temporarily assembling split archive volumes
 * (`.zip.001`, `.7z.001`, `.tar.001`, generic `.001`, and `.z01` + `.zip` pairs).
 */
object ArchiveSplitHelper {

    private val NUMERIC_SPLIT_REGEX = Regex("""^(.*)\.(\d{3})$""", RegexOption.IGNORE_CASE)
    private val ZIP_LIKE_EXTS = setOf("zip", "jar", "apk", "cbz", "epub", "mtz", "apks", "xapk", "apkm")

    fun isZipLike(nameLower: String): Boolean {
        val ext = nameLower.substringAfterLast('.', "")
        return ext in ZIP_LIKE_EXTS
    }

    /** Returns true if the filename looks like a sequential `.001`, `.002`, ... volume. */
    fun isNumericSplitVolume(name: String): Boolean = NUMERIC_SPLIT_REGEX.matches(name)

    /**
     * Given any `.001` (or `.00N`) file, returns the ordered list of consecutive volume files
     * found in the same directory starting from `.001`.
     */
    fun collectNumericVolumes(file: File): List<File> {
        val match = NUMERIC_SPLIT_REGEX.matchEntire(file.name) ?: return listOf(file)
        val base = match.groupValues[1]
        val parent = file.parentFile ?: return listOf(file)
        val volumes = mutableListOf<File>()
        var idx = 1
        while (idx <= 999) {
            val suffix = "%03d".format(idx)
            val candidate = File(parent, "$base.$suffix")
            if (!candidate.exists() || !candidate.isFile) break
            volumes.add(candidate)
            idx++
        }
        return if (volumes.isEmpty()) listOf(file) else volumes
    }

    /** Strips the trailing `.001` extension so the base archive format (`.zip`, `.7z`, `.tar`) is visible. */
    /**
     * Returns a clean folder name for extraction, stripping compound archive extensions
     * such as `.tar.gz`, `.tar.bz2`, `.tar.xz`, `.tar.lz4`, `.zip.001`, and `.7z.001`.
     */
    fun suggestedExtractFolderName(fileName: String): String {
        val base = baseArchiveName(fileName)
        val lower = base.lowercase()
        for (ext in listOf(".tar.gz", ".tar.bz2", ".tar.xz", ".tar.lz4", ".tgz", ".tbz2", ".txz", ".tlz4")) {
            if (lower.endsWith(ext)) return base.dropLast(ext.length).ifBlank { "extraido" }
        }
        return base.substringBeforeLast('.').ifBlank { base }
    }

    fun baseArchiveName(fileName: String): String {
        val match = NUMERIC_SPLIT_REGEX.matchEntire(fileName) ?: return fileName
        return match.groupValues[1]
    }

    /**
     * If [archive] is a `.z01` file, resolves its companion `.zip` header file in the same folder.
     */
    fun resolveZipSplitHeader(archive: File): File {
        val nameLower = archive.name.lowercase()
        if (nameLower.endsWith(".z01") || Regex(""".*\.z\d{2}$""", RegexOption.IGNORE_CASE).matches(nameLower)) {
            val base = archive.name.substringBeforeLast('.')
            val companion = File(archive.parentFile, "$base.zip")
            if (companion.exists() && companion.isFile) return companion
        }
        return archive
    }

    /**
     * Concatenates multiple sequential split volume files into a single temporary file in [tempDir]
     * so standard archive libraries (zip4j, Commons Compress, Junrar) can inspect/extract/test them.
     */
    fun assembleToTemp(volumes: List<File>, tempDir: File): File {
        tempDir.mkdirs()
        val baseName = baseArchiveName(volumes.first().name)
        val out = File(tempDir, "joined_${System.currentTimeMillis()}_$baseName")
        val buf = ByteArray(65536)
        BufferedOutputStream(FileOutputStream(out), 65536).use { bos ->
            for (vol in volumes) {
                FileInputStream(vol).use { fis ->
                    while (true) {
                        val read = fis.read(buf)
                        if (read <= 0) break
                        bos.write(buf, 0, read)
                    }
                }
            }
        }
        return out
    }
}
