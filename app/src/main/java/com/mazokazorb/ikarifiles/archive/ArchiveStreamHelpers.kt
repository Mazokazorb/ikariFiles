package com.mazokazorb.ikarifiles.archive

import com.mazokazorb.ikarifiles.model.ArchiveEntryItem
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream

/**
 * Low-level TAR and 7Z streaming helpers extracted from ArchiveManager.
 */
internal object ArchiveStreamHelpers {

    fun listTar(stream: InputStream): List<ArchiveEntryItem> {
        val out = mutableListOf<ArchiveEntryItem>()
        TarArchiveInputStream(stream).use { tis ->
            while (true) {
                val e = tis.nextTarEntry ?: break
                out.add(ArchiveEntryItem(e.name, e.isDirectory, e.size, -1L))
            }
        }
        return out
    }

    fun testTar(stream: InputStream, onProgress: (String) -> Unit): ArchiveTestResult {
        val buf = ByteArray(65536)
        var total = 0
        var ok = 0
        val failed = mutableListOf<String>()
        TarArchiveInputStream(stream).use { tis ->
            while (true) {
                val e = tis.nextTarEntry ?: break
                if (e.isDirectory) continue
                total++
                onProgress(e.name)
                val pass = runCatching {
                    while (true) {
                        if (tis.read(buf) <= 0) break
                    }
                }.isSuccess
                if (pass) ok++ else failed.add(e.name)
            }
        }
        return ArchiveTestResult(total, ok, failed)
    }

    fun extractTar(
        stream: InputStream,
        destDir: File,
        want: (String) -> Boolean,
        onProgress: (String) -> Unit
    ) {
        val destCanonical = destDir.canonicalPath + File.separator
        TarArchiveInputStream(stream).use { tis ->
            while (true) {
                val e = tis.nextTarEntry ?: break
                if (!want(e.name)) continue
                val outFile = File(destDir, e.name)
                if (!outFile.canonicalPath.startsWith(destCanonical)) continue
                onProgress(e.name)
                if (e.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos -> tis.copyTo(fos, 65536) }
                }
            }
        }
    }

    fun addFileTo7z(sz: SevenZOutputFile, file: File, base: File, onProgress: (String) -> Unit) {
        val rel = file.relativeTo(base).path.replace(File.separatorChar, '/')
        if (file.isDirectory) {
            file.listFiles()?.forEach { addFileTo7z(sz, it, base, onProgress) }
        } else {
            onProgress(file.name)
            val entry: SevenZArchiveEntry = sz.createArchiveEntry(file, rel)
            sz.putArchiveEntry(entry)
            FileInputStream(file).use { inp ->
                val buf = ByteArray(65536)
                while (true) {
                    val read = inp.read(buf)
                    if (read <= 0) break
                    sz.write(buf, 0, read)
                }
            }
            sz.closeArchiveEntry()
        }
    }

    fun addFileToTar(tos: TarArchiveOutputStream, file: File, base: File, onProgress: (String) -> Unit) {
        val rel = file.relativeTo(base).path.replace(File.separatorChar, '/')
        if (file.isDirectory) {
            file.listFiles()?.forEach { addFileToTar(tos, it, base, onProgress) }
        } else {
            onProgress(file.name)
            val entry = TarArchiveEntry(file, rel)
            tos.putArchiveEntry(entry)
            FileInputStream(file).use { it.copyTo(tos, 65536) }
            tos.closeArchiveEntry()
        }
    }
}
