package com.mazokazorb.ikarifiles.util

import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Lightweight offline charset detector for `.txt`, `.srt`, `.lrc`, `.log`, and config files.
 * Detects BOM (UTF-8 / UTF-16), strict UTF-8 validity, and falls back to Windows-1252 / ISO-8859-1.
 */
object CharsetDetector {
    fun detectCharsetName(file: File, maxSampleBytes: Int = 64 * 1024): String {
        val sample = runCatching {
            file.inputStream().use { input ->
                val buf = ByteArray(maxSampleBytes)
                val read = input.read(buf)
                if (read <= 0) return "UTF-8"
                buf.copyOf(read)
            }
        }.getOrNull() ?: return "UTF-8"

        // Check BOM markers first
        if (sample.size >= 3 &&
            sample[0] == 0xEF.toByte() &&
            sample[1] == 0xBB.toByte() &&
            sample[2] == 0xBF.toByte()
        ) return "UTF-8"

        if (sample.size >= 2) {
            if (sample[0] == 0xFF.toByte() && sample[1] == 0xFE.toByte()) return "UTF-16LE"
            if (sample[0] == 0xFE.toByte() && sample[1] == 0xFF.toByte()) return "UTF-16BE"
        }

        // Strict UTF-8 decoding test
        val utf8Decoder = Charset.forName("UTF-8").newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        try {
            utf8Decoder.decode(ByteBuffer.wrap(sample))
            return "UTF-8"
        } catch (_: CharacterCodingException) {
            // Fall through to single-byte heuristic
        }

        // Bytes 0x80..0x9F are printable punctuation/symbols in Windows-1252, control chars in ISO-8859-1
        val hasWin1252 = sample.any { b ->
            val v = b.toInt() and 0xFF
            v in 0x80..0x9F
        }
        return if (hasWin1252) "windows-1252" else "ISO-8859-1"
    }
}
