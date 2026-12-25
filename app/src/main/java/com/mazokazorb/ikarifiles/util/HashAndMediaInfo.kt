package com.mazokazorb.ikarifiles.util

import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import com.mazokazorb.ikarifiles.model.FileCategory
import com.mazokazorb.ikarifiles.model.classifyExtension
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class MediaInfoItem(val label: String, val value: String)

/**
 * Offline checksum generator/verifier (SHA-256 / MD5) and EXIF/MediaInfo reader.
 */
object HashAndMediaInfo {
    fun computeHash(file: File, algorithm: String = "SHA-256"): String {
        val md = MessageDigest.getInstance(algorithm)
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun writeChecksumFile(file: File, algorithm: String = "SHA-256"): File {
        val ext = if (algorithm.equals("MD5", ignoreCase = true)) "md5" else "sha256"
        val hash = computeHash(file, algorithm)
        val out = File(file.parentFile, "${file.name}.$ext")
        out.writeText("$hash  ${file.name}\n", Charsets.UTF_8)
        return out
    }

    fun verifyChecksumFile(checksumFile: File): Pair<Boolean, String> {
        val line = runCatching { checksumFile.readLines().firstOrNull { it.isNotBlank() } }.getOrNull()
            ?: return false to "Empty checksum file"
        val parts = line.trim().split(Regex("\\s+"), limit = 2)
        if (parts.isEmpty()) return false to "Invalid format"
        val expected = parts[0].lowercase(Locale.ROOT)
        val algo = when (expected.length) {
            32 -> "MD5"
            64 -> "SHA-256"
            40 -> "SHA-1"
            else -> return false to "Unsupported hash length"
        }
        val targetName = parts.getOrNull(1)?.removePrefix("*")?.trim()
            ?: checksumFile.name.substringBeforeLast('.')
        val target = File(checksumFile.parentFile, targetName)
        if (!target.exists() || !target.isFile) return false to "Missing target: $targetName"
        val actual = runCatching { computeHash(target, algo).lowercase(Locale.ROOT) }.getOrNull()
            ?: return false to "Read error"
        return (actual == expected) to "$algo: ${if (actual == expected) "OK" else "MISMATCH"}"
    }

    fun readMediaInfo(file: File, isPt: Boolean): List<MediaInfoItem> {
        val items = mutableListOf<MediaInfoItem>()
        val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault())
        items += MediaInfoItem(if (isPt) "Nome" else "Name", file.name)
        items += MediaInfoItem(if (isPt) "Caminho" else "Path", file.absolutePath)
        items += MediaInfoItem(if (isPt) "Tamanho" else "Size", FormatUtils.formatBytes(file.length()))
        items += MediaInfoItem(if (isPt) "Modificado" else "Modified", sdf.format(Date(file.lastModified())))

        val cat = classifyExtension(file.extension)
        when (cat) {
            FileCategory.IMAGE -> {
                runCatching {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.absolutePath, opts)
                    if (opts.outWidth > 0 && opts.outHeight > 0) {
                        items += MediaInfoItem(if (isPt) "Resolução" else "Resolution", "${opts.outWidth} × ${opts.outHeight} px")
                    }
                    opts.outMimeType?.takeIf { it.isNotBlank() }?.let {
                        items += MediaInfoItem("MIME", it)
                    }
                }
            }
            FileCategory.VIDEO, FileCategory.AUDIO -> {
                val mmr = MediaMetadataRetriever()
                try {
                    mmr.setDataSource(file.absolutePath)
                    mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)?.let {
                        items += MediaInfoItem("MIME", it)
                    }
                    mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { ms ->
                        items += MediaInfoItem(if (isPt) "Duração" else "Duration", FormatUtils.formatDuration(ms))
                    }
                    val w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    val h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    if (!w.isNullOrBlank() && !h.isNullOrBlank() && w != "0") {
                        items += MediaInfoItem(if (isPt) "Resolução" else "Resolution", "$w × $h px")
                    }
                    mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()?.let { bps ->
                        items += MediaInfoItem("Bitrate", "${bps / 1000L} kbps")
                    }
                    mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }?.let {
                        items += MediaInfoItem(if (isPt) "Título" else "Title", it)
                    }
                    mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }?.let {
                        items += MediaInfoItem(if (isPt) "Artista" else "Artist", it)
                    }
                    mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }?.let {
                        items += MediaInfoItem(if (isPt) "Álbum" else "Album", it)
                    }
                    mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)?.takeIf { it.isNotBlank() }?.let {
                        items += MediaInfoItem(if (isPt) "Data" else "Date", it)
                    }
                } catch (_: Throwable) {
                } finally {
                    runCatching { mmr.release() }
                }
            }
            else -> {}
        }
        return items
    }
}
