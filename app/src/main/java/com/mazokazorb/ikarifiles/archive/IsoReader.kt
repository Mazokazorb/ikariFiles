package com.mazokazorb.ikarifiles.archive

import com.mazokazorb.ikarifiles.model.ArchiveEntryItem
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets

/**
 * Pure-Kotlin read-only ISO-9660 / Joliet image reader (zero external dependencies).
 * Supports listing directory trees and extracting selected or all files safely.
 */
object IsoReader {

    private const val SECTOR_SIZE = 2048L
    private const val FIRST_VOLUME_SECTOR = 16L

    private data class IsoRecord(
        val path: String,
        val isDirectory: Boolean,
        val extentLba: Long,
        val dataLength: Long
    )

    fun listEntries(isoFile: File): List<ArchiveEntryItem> {
        return RandomAccessFile(isoFile, "r").use { raf ->
            val records = readAllRecords(raf)
            records.map { r ->
                ArchiveEntryItem(
                    name = r.path,
                    isDirectory = r.isDirectory,
                    sizeBytes = if (r.isDirectory) -1L else r.dataLength,
                    compressedBytes = if (r.isDirectory) -1L else r.dataLength,
                    isEncrypted = false
                )
            }
        }
    }

    fun extract(
        isoFile: File,
        destDir: File,
        want: (String) -> Boolean,
        onProgress: (String) -> Unit = {}
    ) {
        destDir.mkdirs()
        val destCanonical = destDir.canonicalPath + File.separator
        val buf = ByteArray(65536)

        RandomAccessFile(isoFile, "r").use { raf ->
            val records = readAllRecords(raf)
            for (rec in records) {
                if (!want(rec.path)) continue
                val outFile = File(destDir, rec.path)
                if (!outFile.canonicalPath.startsWith(destCanonical)) continue
                onProgress(rec.path)
                if (rec.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    raf.seek(rec.extentLba * SECTOR_SIZE)
                    var remaining = rec.dataLength
                    FileOutputStream(outFile).use { fos ->
                        while (remaining > 0L) {
                            val toRead = minOf(remaining, buf.size.toLong()).toInt()
                            val read = raf.read(buf, 0, toRead)
                            if (read <= 0) break
                            fos.write(buf, 0, read)
                            remaining -= read
                        }
                    }
                }
            }
        }
    }

    fun verify(isoFile: File, onProgress: (String) -> Unit = {}): ArchiveTestResult {
        val buf = ByteArray(65536)
        var total = 0
        var ok = 0
        val failed = mutableListOf<String>()
        RandomAccessFile(isoFile, "r").use { raf ->
            val fileLen = raf.length()
            val records = readAllRecords(raf).filter { !it.isDirectory }
            total = records.size
            for (rec in records) {
                onProgress(rec.path)
                val endOffset = rec.extentLba * SECTOR_SIZE + rec.dataLength
                if (endOffset > fileLen || rec.extentLba < 0 || rec.dataLength < 0) {
                    failed.add(rec.path)
                    continue
                }
                val readOk = runCatching {
                    raf.seek(rec.extentLba * SECTOR_SIZE)
                    var remaining = rec.dataLength
                    while (remaining > 0L) {
                        val toRead = minOf(remaining, buf.size.toLong()).toInt()
                        val read = raf.read(buf, 0, toRead)
                        if (read <= 0) error("EOF inesperado")
                        remaining -= read
                    }
                }.isSuccess
                if (readOk) ok++ else failed.add(rec.path)
            }
        }
        return ArchiveTestResult(total, ok, failed)
    }

    private fun readAllRecords(raf: RandomAccessFile): List<IsoRecord> {
        val vd = ByteArray(SECTOR_SIZE.toInt())
        var pvdRoot: Pair<Long, Long>? = null
        var jolietRoot: Pair<Long, Long>? = null
        var sector = FIRST_VOLUME_SECTOR

        while (sector < FIRST_VOLUME_SECTOR + 16L) {
            val offset = sector * SECTOR_SIZE
            if (offset + SECTOR_SIZE > raf.length()) break
            raf.seek(offset)
            raf.readFully(vd)

            val id = String(vd, 1, 5, StandardCharsets.US_ASCII)
            if (id != "CD001") break

            val type = vd[0].toInt() and 0xFF
            if (type == 255) break // Volume Descriptor Set Terminator

            if (type == 1) {
                pvdRoot = parseRootRecord(vd)
            } else if (type == 2) {
                // Check Joliet UCS-2 escape sequence in bytes 88..90
                val esc0 = vd[88].toInt() and 0xFF
                val esc1 = vd[89].toInt() and 0xFF
                val esc2 = vd[90].toInt() and 0xFF
                if (esc0 == 0x25 && esc1 == 0x2F && (esc2 == 0x40 || esc2 == 0x43 || esc2 == 0x45)) {
                    jolietRoot = parseRootRecord(vd)
                }
            }
            sector++
        }

        val useJoliet = jolietRoot != null
        val root = jolietRoot ?: pvdRoot ?: throw IllegalArgumentException("Imagem ISO-9660 inválida.")
        val out = mutableListOf<IsoRecord>()
        val visited = mutableSetOf<Long>()
        readDirectory(raf, root.first, root.second, "", useJoliet, out, visited)
        return out
    }

    private fun parseRootRecord(vd: ByteArray): Pair<Long, Long> {
        val base = 156
        val lba = readLe32(vd, base + 2)
        val size = readLe32(vd, base + 10)
        return lba to size
    }

    private fun readDirectory(
        raf: RandomAccessFile,
        lba: Long,
        size: Long,
        prefix: String,
        useJoliet: Boolean,
        out: MutableList<IsoRecord>,
        visited: MutableSet<Long>
    ) {
        if (size <= 0L || !visited.add(lba)) return
        val dirBytes = ByteArray(size.coerceAtMost(8L * 1024L * 1024L).toInt())
        val offset = lba * SECTOR_SIZE
        if (offset + dirBytes.size > raf.length()) return
        raf.seek(offset)
        raf.readFully(dirBytes)

        var pos = 0
        while (pos < dirBytes.size) {
            val recLen = dirBytes[pos].toInt() and 0xFF
            if (recLen == 0) {
                // Jump to next 2048-byte sector boundary
                val nextSector = ((pos / SECTOR_SIZE.toInt()) + 1) * SECTOR_SIZE.toInt()
                if (nextSector <= pos || nextSector >= dirBytes.size) break
                pos = nextSector
                continue
            }
            if (pos + recLen > dirBytes.size || recLen < 33) break

            val entryLba = readLe32(dirBytes, pos + 2)
            val dataLen = readLe32(dirBytes, pos + 10)
            val flags = dirBytes[pos + 25].toInt() and 0xFF
            val isDir = (flags and 0x02) != 0
            val idLen = dirBytes[pos + 32].toInt() and 0xFF

            if (idLen > 0 && pos + 33 + idLen <= dirBytes.size) {
                val firstIdByte = dirBytes[pos + 33].toInt() and 0xFF
                val isSpecial = idLen == 1 && (firstIdByte == 0x00 || firstIdByte == 0x01)
                if (!isSpecial) {
                    val rawName = if (useJoliet) {
                        String(dirBytes, pos + 33, idLen, Charsets.UTF_16BE)
                    } else {
                        String(dirBytes, pos + 33, idLen, StandardCharsets.US_ASCII)
                    }
                    val cleanName = rawName.substringBefore(';').trimEnd('.')
                    if (cleanName.isNotEmpty()) {
                        val fullPath = if (prefix.isEmpty()) cleanName else "$prefix/$cleanName"
                        out.add(IsoRecord(fullPath, isDir, entryLba, dataLen))
                        if (isDir) {
                            readDirectory(raf, entryLba, dataLen, fullPath, useJoliet, out, visited)
                        }
                    }
                }
            }
            pos += recLen
        }
    }

    private fun readLe32(buf: ByteArray, offset: Int): Long {
        return (buf[offset].toLong() and 0xFFL) or
            ((buf[offset + 1].toLong() and 0xFFL) shl 8) or
            ((buf[offset + 2].toLong() and 0xFFL) shl 16) or
            ((buf[offset + 3].toLong() and 0xFFL) shl 24)
    }
}
