package com.mazokazorb.ikarifiles.util

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/**
 * Surgical pure-Kotlin PDF text extractor.
 * - Caches parsed pages per (path, lastModified)
 * - Supports FlateDecode (zlib + raw deflate fallback)
 * - Parses ToUnicode CMaps (beginbfchar / beginbfrange) for Google Docs / Word / Chrome PDFs
 * - Respects TJ kerning offsets so words are separated accurately
 */
object PdfTextExtractor {
    private var cachedKey: String = ""
    private var cachedPages: List<String> = emptyList()

    @Synchronized
    fun extractAllPages(file: File, maxBytes: Long = 22L * 1024L * 1024L): List<String> {
        if (!file.exists() || file.length() > maxBytes) return emptyList()
        val key = "${file.absolutePath}:${file.lastModified()}:${file.length()}"
        if (key == cachedKey && cachedPages.isNotEmpty()) return cachedPages

        val result = runCatching {
            val bytes = file.readBytes()
            val latin = String(bytes, Charsets.ISO_8859_1)
            val decodedStreams = mutableListOf<String>()
            val cMap = mutableMapOf<Int, String>()

            var searchPos = 0
            while (searchPos < latin.length) {
                val sIdx = latin.indexOf("stream", searchPos)
                if (sIdx < 0) break
                if (sIdx >= 3 && latin.substring(sIdx - 3, sIdx) == "end") {
                    searchPos = sIdx + 6
                    continue
                }
                val eIdx = latin.indexOf("endstream", sIdx + 6)
                if (eIdx < 0) break

                val headerStart = (sIdx - 600).coerceAtLeast(0)
                val header = latin.substring(headerStart, sIdx)
                val isFlate = header.contains("/FlateDecode")
                val isImage = header.contains("/Subtype /Image") || header.contains("/Subtype/Image")

                var dataStart = sIdx + 6
                if (dataStart < bytes.size && bytes[dataStart] == '\r'.code.toByte()) dataStart++
                if (dataStart < bytes.size && bytes[dataStart] == '\n'.code.toByte()) dataStart++

                var dataEnd = eIdx
                if (dataEnd > dataStart && bytes[dataEnd - 1] == '\n'.code.toByte()) dataEnd--
                if (dataEnd > dataStart && bytes[dataEnd - 1] == '\r'.code.toByte()) dataEnd--

                if (!isImage && dataEnd > dataStart && dataEnd - dataStart < 3_000_000) {
                    val raw = bytes.copyOfRange(dataStart, dataEnd)
                    val decoded = if (isFlate) inflateWithFallback(raw) else raw
                    if (decoded != null) {
                        val content = String(decoded, Charsets.ISO_8859_1)
                        if (content.contains("beginbfchar") || content.contains("beginbfrange")) {
                            parseToUnicodeCMap(content, cMap)
                        } else if (content.contains("BT") && content.contains("ET")) {
                            decodedStreams.add(content)
                        }
                    }
                }
                searchPos = eIdx + 9
            }

            decodedStreams
                .map { parseTextOperators(it, cMap) }
                .filter { it.isNotBlank() }
        }.getOrDefault(emptyList())

        cachedKey = key
        cachedPages = result
        return result
    }

    fun extractPageApprox(file: File, pageIndex: Int, totalPages: Int): String {
        val chunks = extractAllPages(file)
        if (chunks.isEmpty()) return ""
        if (pageIndex < chunks.size && chunks.size == totalPages) return chunks[pageIndex]
        val perPage = (chunks.size.toFloat() / totalPages.coerceAtLeast(1)).coerceAtLeast(1f)
        val start = (pageIndex * perPage).toInt().coerceIn(0, chunks.lastIndex)
        val end = ((pageIndex + 1) * perPage).toInt().coerceIn(start + 1, chunks.size)
        return chunks.subList(start, end).joinToString("\n\n")
    }

    private fun inflateWithFallback(raw: ByteArray): ByteArray? =
        inflateOnce(raw, nowrap = false) ?: inflateOnce(raw, nowrap = true)

    private fun inflateOnce(raw: ByteArray, nowrap: Boolean): ByteArray? = runCatching {
        val inflater = Inflater(nowrap)
        InflaterInputStream(raw.inputStream(), inflater).use { inp ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            var read: Int
            var total = 0
            while (inp.read(buf).also { read = it } != -1 && total < 2_500_000) {
                out.write(buf, 0, read)
                total += read
            }
            inflater.end()
            out.toByteArray()
        }
    }.getOrNull()

    private fun parseToUnicodeCMap(content: String, out: MutableMap<Int, String>) {
        // beginbfchar: <0048> <0048>
        Regex("beginbfchar(.*?)endbfchar", RegexOption.DOT_MATCHES_ALL).findAll(content).forEach { blk ->
            Regex("<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>").findAll(blk.groupValues[1]).forEach { m ->
                val code = m.groupValues[1].toIntOrNull(16) ?: return@forEach
                val uni = decodeUtf16Hex(m.groupValues[2])
                if (uni.isNotEmpty()) out[code] = uni
            }
        }
        // beginbfrange: <0001> <0005> <0041>
        Regex("beginbfrange(.*?)endbfrange", RegexOption.DOT_MATCHES_ALL).findAll(content).forEach { blk ->
            Regex("<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>").findAll(blk.groupValues[1]).forEach { m ->
                val start = m.groupValues[1].toIntOrNull(16) ?: return@forEach
                val end = m.groupValues[2].toIntOrNull(16) ?: return@forEach
                var target = m.groupValues[3].toIntOrNull(16) ?: return@forEach
                if (end - start in 0..512) {
                    for (code in start..end) {
                        out[code] = target.toChar().toString()
                        target++
                    }
                }
            }
        }
    }

    private fun decodeUtf16Hex(hex: String): String = runCatching {
        val clean = if (hex.length % 2 == 1) "0$hex" else hex
        val raw = ByteArray(clean.length / 2) { idx ->
            clean.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }
        when {
            raw.size == 1 -> String(raw, Charsets.ISO_8859_1)
            raw.size >= 2 -> String(raw, Charsets.UTF_16BE)
            else -> ""
        }
    }.getOrDefault("")

    private fun parseTextOperators(stream: String, cMap: Map<Int, String>): String {
        val sb = StringBuilder()
        var pos = 0
        while (pos < stream.length) {
            val bt = stream.indexOf("BT", pos)
            if (bt < 0) break
            val et = stream.indexOf("ET", bt + 2)
            if (et < 0) break
            val block = stream.substring(bt + 2, et)
            extractTokens(block, cMap, sb)
            sb.append('\n')
            pos = et + 2
        }
        return sb.toString()
            .replace(Regex("[ \t]{2,}"), " ")
            .replace(Regex(" +\n"), "\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    private fun extractTokens(block: String, cMap: Map<Int, String>, out: StringBuilder) {
        var i = 0
        var inArray = false
        while (i < block.length) {
            val ch = block[i]
            when {
                ch == '[' -> { inArray = true; i++ }
                ch == ']' -> { inArray = false; i++ }
                inArray && (ch == '-' || ch.isDigit()) -> {
                    val start = i
                    if (ch == '-') i++
                    while (i < block.length && (block[i].isDigit() || block[i] == '.')) i++
                    val num = block.substring(start, i).toFloatOrNull() ?: 0f
                    if (num < -120f && out.isNotEmpty() && !out.endsWith(" ") && !out.endsWith("\n")) {
                        out.append(' ')
                    }
                }
                ch == '(' -> {
                    val lit = StringBuilder()
                    var depth = 1
                    i++
                    while (i < block.length && depth > 0) {
                        val c = block[i]
                        if (c == '\\' && i + 1 < block.length) {
                            i++
                            when (val esc = block[i]) {
                                'n' -> lit.append('\n')
                                'r' -> lit.append('\r')
                                't' -> lit.append('\t')
                                'b' -> lit.append('\b')
                                'f' -> lit.append('\u000C')
                                '(', ')', '\\' -> lit.append(esc)
                                in '0'..'7' -> {
                                    var oct = esc.toString()
                                    var count = 1
                                    while (count < 3 && i + 1 < block.length && block[i + 1] in '0'..'7') {
                                        i++; oct += block[i]; count++
                                    }
                                    lit.append(oct.toInt(8).toChar())
                                }
                                '\r', '\n' -> { }
                                else -> lit.append(esc)
                            }
                        } else if (c == '(') {
                            depth++; lit.append(c)
                        } else if (c == ')') {
                            depth--; if (depth > 0) lit.append(c)
                        } else {
                            lit.append(c)
                        }
                        i++
                    }
                    if (lit.isNotEmpty()) {
                        out.append(lit)
                        val tail = block.substring(i, (i + 6).coerceAtMost(block.length)).trimStart()
                        if (tail.startsWith("'") || tail.startsWith("\"")) out.append('\n')
                    }
                }
                ch == '<' && i + 1 < block.length && block[i + 1] != '<' -> {
                    val close = block.indexOf('>', i + 1)
                    if (close > i) {
                        val hex = block.substring(i + 1, close).filter { !it.isWhitespace() }
                        if (hex.length >= 2) {
                            out.append(decodeHexWithCMap(hex, cMap))
                        }
                        i = close + 1
                    } else {
                        i++
                    }
                }
                ch == 'T' && i + 1 < block.length && (block[i + 1] == 'd' || block[i + 1] == 'D' || block[i + 1] == '*') -> {
                    if (out.isNotEmpty() && !out.endsWith("\n") && !out.endsWith(" ")) {
                        out.append('\n')
                    }
                    i += 2
                }
                else -> i++
            }
        }
    }

    private fun decodeHexWithCMap(hex: String, cMap: Map<Int, String>): String {
        val clean = if (hex.length % 2 == 1) "0$hex" else hex
        if (cMap.isNotEmpty()) {
            // Try 2-byte glyph IDs first (standard CID fonts)
            if (clean.length % 4 == 0) {
                val sb = StringBuilder()
                var hit = 0
                var k = 0
                while (k + 4 <= clean.length) {
                    val code = clean.substring(k, k + 4).toIntOrNull(16)
                    if (code != null && cMap.containsKey(code)) {
                        sb.append(cMap[code]); hit++
                    }
                    k += 4
                }
                if (hit > 0) return sb.toString()
            }
            // Fallback 1-byte glyph IDs
            val sb = StringBuilder()
            var hit = 0
            var k = 0
            while (k + 2 <= clean.length) {
                val code = clean.substring(k, k + 2).toIntOrNull(16)
                if (code != null && cMap.containsKey(code)) {
                    sb.append(cMap[code]); hit++
                }
                k += 2
            }
            if (hit > 0) return sb.toString()
        }
        return runCatching {
            val raw = ByteArray(clean.length / 2) { idx ->
                clean.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
            }
            if (raw.size >= 2 && raw[0] == 0xFE.toByte() && raw[1] == 0xFF.toByte()) {
                String(raw, 2, raw.size - 2, Charsets.UTF_16BE)
            } else {
                String(raw, Charsets.ISO_8859_1)
            }
        }.getOrDefault("")
    }
}
