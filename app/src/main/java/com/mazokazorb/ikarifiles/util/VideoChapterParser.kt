package com.mazokazorb.ikarifiles.util

import com.mazokazorb.ikarifiles.model.VideoChapter
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Lightweight embedded chapter parser for MKV/WebM (Matroska EBML Chapters)
 * and MP4/M4V/MOV (Nero chpl atom). Supports both local files and HTTP Range streams
 * so large movies streamed from phone to TV show real chapter names & timestamps.
 */
object VideoChapterParser {

    private interface ByteRangeReader {
        val length: Long
        fun read(offset: Long, size: Int): ByteArray
    }

    private class LocalFileReader(file: File) : ByteRangeReader {
        private val raf = RandomAccessFile(file, "r")
        override val length: Long = file.length()
        override fun read(offset: Long, size: Int): ByteArray {
            if (offset < 0L || offset >= length || size <= 0) return ByteArray(0)
            val actual = minOf(size.toLong(), length - offset).toInt()
            val buf = ByteArray(actual)
            raf.seek(offset)
            val read = raf.read(buf)
            return if (read == actual) buf else if (read > 0) buf.copyOf(read) else ByteArray(0)
        }
        fun close() { runCatching { raf.close() } }
    }

    private class HttpRangeReader(private val urlStr: String) : ByteRangeReader {
        override val length: Long = probeLength(urlStr)
        override fun read(offset: Long, size: Int): ByteArray {
            if (offset < 0L || size <= 0) return ByteArray(0)
            if (length > 0L && offset >= length) return ByteArray(0)
            val end = if (length > 0L) minOf(length - 1L, offset + size - 1L) else offset + size - 1L
            return runCatching {
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 2500
                    readTimeout = 4000
                    setRequestProperty("Range", "bytes=$offset-$end")
                }
                val code = conn.responseCode
                val bytes = if (code == 206 || code == 200) {
                    conn.inputStream.use { it.readBytes() }
                } else ByteArray(0)
                conn.disconnect()
                bytes
            }.getOrDefault(ByteArray(0))
        }

        private fun probeLength(urlStr: String): Long = runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 2000
                readTimeout = 2000
                requestMethod = "HEAD"
            }
            val len = conn.contentLengthLong
            conn.disconnect()
            len.coerceAtLeast(0L)
        }.getOrDefault(0L)
    }

    fun parse(path: String, isRemoteStream: Boolean, totalDurationMs: Long = 0L): List<VideoChapter> {
        return runCatching {
            if (isRemoteStream) {
                val reader = HttpRangeReader(path)
                val cleanName = runCatching {
                    android.net.Uri.parse(path).getQueryParameter("path")
                        ?.substringAfterLast('/') ?: path
                }.getOrDefault(path)
                parseWithReader(reader, cleanName.lowercase(), totalDurationMs)
            } else {
                val file = File(path)
                if (!file.isFile || !file.canRead()) return emptyList()
                val reader = LocalFileReader(file)
                try {
                    parseWithReader(reader, file.extension.lowercase(), totalDurationMs)
                } finally {
                    reader.close()
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseWithReader(reader: ByteRangeReader, extHint: String, totalDurationMs: Long): List<VideoChapter> {
        val head = reader.read(0, 64)
        if (head.size < 8) return emptyList()

        // Detect Matroska/WebM EBML magic (1A 45 DF A3)
        val isMkv = (head[0].toInt() and 0xFF) == 0x1A &&
            (head[1].toInt() and 0xFF) == 0x45 &&
            (head[2].toInt() and 0xFF) == 0xDF &&
            (head[3].toInt() and 0xFF) == 0xA3

        val raw = when {
            isMkv || extHint.endsWith("mkv") || extHint.endsWith("webm") -> parseMatroskaChapters(reader)
            else -> parseMp4ChplChapters(reader)
        }
        if (raw.isEmpty()) return emptyList()

        val sorted = raw.sortedBy { it.first }
        return sorted.mapIndexed { idx, (startMs, title) ->
            val endMs = if (idx < sorted.lastIndex) sorted[idx + 1].first else totalDurationMs.coerceAtLeast(startMs)
            VideoChapter(
                index = idx + 1,
                title = title.ifBlank { "Capítulo ${idx + 1}" },
                startMs = startMs,
                endMs = endMs,
                isCustom = false
            )
        }
    }

    // ---------- MATROSKA / MKV EBML PARSER ----------
    private fun parseMatroskaChapters(reader: ByteRangeReader): List<Pair<Long, String>> {
        val chunkSize = 512 * 1024
        val headBuf = reader.read(0, minOf(chunkSize, reader.length.toInt().coerceAtLeast(chunkSize)))
        val fromHead = findChaptersElement(headBuf)
        if (fromHead.isNotEmpty()) return fromHead

        // MKV commonly places Chapters near the end of the file
        if (reader.length > chunkSize) {
            val tailStart = (reader.length - chunkSize).coerceAtLeast(0L)
            val tailBuf = reader.read(tailStart, chunkSize)
            val fromTail = findChaptersElement(tailBuf)
            if (fromTail.isNotEmpty()) return fromTail
        }

        // Fallback: try slightly larger head (up to 2 MB) for files with big attachments/headers
        if (reader.length > chunkSize) {
            val bigHeadSize = minOf(2 * 1024 * 1024, reader.length.toInt())
            val bigHead = reader.read(0, bigHeadSize)
            return findChaptersElement(bigHead)
        }
        return emptyList()
    }

    private fun findChaptersElement(data: ByteArray): List<Pair<Long, String>> {
        // Chapters element ID = 0x10 0x43 0xA7 0x70
        var i = 0
        while (i + 5 < data.size) {
            if ((data[i].toInt() and 0xFF) == 0x10 &&
                (data[i + 1].toInt() and 0xFF) == 0x43 &&
                (data[i + 2].toInt() and 0xFF) == 0xA7 &&
                (data[i + 3].toInt() and 0xFF) == 0x70
            ) {
                val (size, hdrLen) = readEbmlVintSize(data, i + 4) ?: return emptyList()
                val contentStart = i + 4 + hdrLen
                val contentEnd = if (size < 0L) data.size else minOf(data.size, (contentStart + size).toInt())
                val parsed = parseChaptersBody(data, contentStart, contentEnd)
                if (parsed.isNotEmpty()) return parsed
                i = contentEnd
            } else {
                i++
            }
        }
        return emptyList()
    }

    private fun parseChaptersBody(data: ByteArray, start: Int, end: Int): List<Pair<Long, String>> {
        val result = mutableListOf<Pair<Long, String>>()
        var pos = start
        while (pos < end) {
            val (id, idLen) = readEbmlId(data, pos, end) ?: break
            val (size, szLen) = readEbmlVintSize(data, pos + idLen, end) ?: break
            val valStart = pos + idLen + szLen
            val valEnd = if (size < 0L) end else minOf(end, (valStart + size).toInt())
            when (id) {
                0x45B9 -> result.addAll(parseChaptersBody(data, valStart, valEnd)) // EditionEntry
                0xB6 -> parseChapterAtom(data, valStart, valEnd)?.let { result.add(it) } // ChapterAtom
            }
            if (valEnd <= pos) break
            pos = valEnd
        }
        return result
    }

    private fun parseChapterAtom(data: ByteArray, start: Int, end: Int): Pair<Long, String>? {
        var timeStartNs: Long? = null
        var title = ""
        var pos = start
        while (pos < end) {
            val (id, idLen) = readEbmlId(data, pos, end) ?: break
            val (size, szLen) = readEbmlVintSize(data, pos + idLen, end) ?: break
            val valStart = pos + idLen + szLen
            val valEnd = if (size < 0L) end else minOf(end, (valStart + size).toInt())
            when (id) {
                0x91 -> timeStartNs = readUnsignedLong(data, valStart, valEnd) // ChapterTimeStart (ns)
                0x80 -> { // ChapterDisplay
                    val dTitle = parseChapterDisplay(data, valStart, valEnd)
                    if (dTitle.isNotBlank() && title.isBlank()) title = dTitle
                }
            }
            if (valEnd <= pos) break
            pos = valEnd
        }
        val ns = timeStartNs ?: return null
        return (ns / 1_000_000L) to title
    }

    private fun parseChapterDisplay(data: ByteArray, start: Int, end: Int): String {
        var pos = start
        while (pos < end) {
            val (id, idLen) = readEbmlId(data, pos, end) ?: break
            val (size, szLen) = readEbmlVintSize(data, pos + idLen, end) ?: break
            val valStart = pos + idLen + szLen
            val valEnd = if (size < 0L) end else minOf(end, (valStart + size).toInt())
            if (id == 0x85) { // ChapString (UTF-8)
                return String(data, valStart, (valEnd - valStart).coerceAtLeast(0), Charsets.UTF_8).trim()
            }
            if (valEnd <= pos) break
            pos = valEnd
        }
        return ""
    }

    private fun readEbmlId(data: ByteArray, offset: Int, limit: Int = data.size): Pair<Int, Int>? {
        if (offset >= limit) return null
        val first = data[offset].toInt() and 0xFF
        val len = when {
            (first and 0x80) != 0 -> 1
            (first and 0x40) != 0 -> 2
            (first and 0x20) != 0 -> 3
            (first and 0x10) != 0 -> 4
            else -> return null
        }
        if (offset + len > limit) return null
        var value = 0
        for (i in 0 until len) {
            value = (value shl 8) or (data[offset + i].toInt() and 0xFF)
        }
        return value to len
    }

    private fun readEbmlVintSize(data: ByteArray, offset: Int, limit: Int = data.size): Pair<Long, Int>? {
        if (offset >= limit) return null
        val first = data[offset].toInt() and 0xFF
        var mask = 0x80
        var len = 1
        while (len <= 8 && (first and mask) == 0) {
            mask = mask shr 1
            len++
        }
        if (len > 8 || offset + len > limit) return null
        var value = (first and (mask - 1)).toLong()
        for (i in 1 until len) {
            value = (value shl 8) or (data[offset + i].toLong() and 0xFF)
        }
        // Check unknown size (all 1s)
        val unknownVal = (1L shl (7 * len)) - 1L
        return (if (value == unknownVal) -1L else value) to len
    }

    private fun readUnsignedLong(data: ByteArray, start: Int, end: Int): Long {
        var v = 0L
        for (i in start until end) {
            v = (v shl 8) or (data[i].toLong() and 0xFF)
        }
        return v
    }

    // ---------- MP4 / M4V / MOV (chpl Nero Chapters) ----------
    private fun parseMp4ChplChapters(reader: ByteRangeReader): List<Pair<Long, String>> {
        val chunkSize = 512 * 1024
        val head = reader.read(0, chunkSize)
        val fromHead = scanChplAtom(head)
        if (fromHead.isNotEmpty()) return fromHead
        if (reader.length > chunkSize) {
            val tail = reader.read((reader.length - chunkSize).coerceAtLeast(0L), chunkSize)
            return scanChplAtom(tail)
        }
        return emptyList()
    }

    private fun scanChplAtom(data: ByteArray): List<Pair<Long, String>> {
        // 'c','h','p','l' = 0x63 0x68 0x70 0x6C
        var i = 4
        while (i + 12 < data.size) {
            if (data[i] == 'c'.code.toByte() &&
                data[i + 1] == 'h'.code.toByte() &&
                data[i + 2] == 'p'.code.toByte() &&
                data[i + 3] == 'l'.code.toByte()
            ) {
                val bb = ByteBuffer.wrap(data, i - 4, 4).order(ByteOrder.BIG_ENDIAN)
                val boxSize = bb.int
                val version = data[i + 4].toInt() and 0xFF
                val countOffset = if (version == 1) i + 12 else i + 8
                if (boxSize in 16..512_000 && countOffset < data.size) {
                    val count = data[countOffset].toInt() and 0xFF
                    var pos = countOffset + 1
                    val list = mutableListOf<Pair<Long, String>>()
                    for (c in 0 until count) {
                        if (pos + 9 > data.size) break
                        val ts100ns = ByteBuffer.wrap(data, pos, 8).order(ByteOrder.BIG_ENDIAN).long
                        pos += 8
                        val strLen = data[pos].toInt() and 0xFF
                        pos += 1
                        if (pos + strLen > data.size) break
                        val title = String(data, pos, strLen, Charsets.UTF_8).trim()
                        pos += strLen
                        list.add((ts100ns / 10_000L) to title)
                    }
                    if (list.isNotEmpty()) return list
                }
            }
            i++
        }
        return emptyList()
    }
}
