package com.mazokazorb.ikarifiles.ftp

import com.mazokazorb.ikarifiles.IkariFilesApp
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Built-in HTTP/1.1 Range-streaming companion server running alongside FtpServerService.
 * Enables instant video, audio, image, PDF, and subtitle streaming on Android TV and Smart TV browsers.
 */
class MediaHttpServer(
    rootPath: String,
    val port: Int
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()
    private val rootDir = File(rootPath).canonicalFile

    fun start() {
        if (!running.compareAndSet(false, true)) return
        serverSocket = ServerSocket(port)
        IkariFilesApp.log("HTTP", "MediaHttpServer started on port $port (root=${rootDir.path})")
        executor.execute {
            while (running.get()) {
                try {
                    val sock = serverSocket?.accept() ?: break
                    executor.execute { handle(sock) }
                } catch (_: Exception) {
                    if (!running.get()) break
                }
            }
        }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        executor.shutdownNow()
        IkariFilesApp.log("HTTP", "MediaHttpServer stopped")
    }

    private fun handle(sock: Socket) {
        sock.soTimeout = 30000
        try {
            val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
            val out = BufferedOutputStream(sock.getOutputStream())
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val fullTarget = parts[1]

            var rangeHeader: String? = null
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Range:", ignoreCase = true)) {
                    rangeHeader = line.substringAfter(":").trim()
                }
            }

            val qIdx = fullTarget.indexOf('?')
            val pathOnly = if (qIdx >= 0) fullTarget.substring(0, qIdx) else fullTarget
            val query = if (qIdx >= 0) fullTarget.substring(qIdx + 1) else ""
            val params = parseQuery(query)

            when (pathOnly) {
                "/ping" -> {
                    val body = "IKARI_HTTP_OK".toByteArray(Charsets.UTF_8)
                    writeHeaders(out, 200, "OK", "text/plain; charset=utf-8", body.size.toLong(), acceptRanges = false)
                    if (method != "HEAD") out.write(body)
                    out.flush()
                }
                "/stream" -> {
                    val rel = params["path"] ?: "/"
                    val target = resolveSafe(rel)
                    if (target == null || !target.isFile || !target.canRead()) {
                        writeSimple(out, 404, "Not Found", "Arquivo não encontrado")
                        return
                    }
                    serveFile(out, target, method == "HEAD", rangeHeader)
                }
                "/sub" -> {
                    val rel = params["path"] ?: return
                    val videoOrSub = resolveSafe(rel)
                    val subFile = findSubtitleFile(videoOrSub)
                    if (subFile == null || !subFile.isFile || !subFile.canRead()) {
                        writeSimple(out, 404, "Not Found", "Legenda não encontrada")
                        return
                    }
                    serveFile(out, subFile, method == "HEAD", rangeHeader)
                }
                "/subcheck" -> {
                    val rel = params["path"] ?: ""
                    val videoOrSub = resolveSafe(rel)
                    val subFile = findSubtitleFile(videoOrSub)
                    if (subFile != null && subFile.isFile) {
                        val subRel = "/" + subFile.relativeTo(rootDir).path.replace('\\', '/')
                        val body = subRel.toByteArray(Charsets.UTF_8)
                        writeHeaders(out, 200, "OK", "text/plain; charset=utf-8", body.size.toLong(), acceptRanges = false)
                        if (method != "HEAD") out.write(body)
                        out.flush()
                    } else {
                        writeSimple(out, 404, "Not Found", "")
                    }
                }
                "/", "/browse" -> {
                    val rel = params["path"] ?: "/"
                    val dir = resolveSafe(rel)
                    if (dir == null || !dir.isDirectory) {
                        writeSimple(out, 404, "Not Found", "Pasta não encontrada")
                        return
                    }
                    serveDirectoryHtml(out, dir, rel, method == "HEAD")
                }
                else -> {
                    val decoded = runCatching { URLDecoder.decode(pathOnly, "UTF-8") }.getOrDefault(pathOnly)
                    val target = resolveSafe(decoded)
                    if (target != null && target.isFile) {
                        serveFile(out, target, method == "HEAD", rangeHeader)
                    } else if (target != null && target.isDirectory) {
                        serveDirectoryHtml(out, target, decoded, method == "HEAD")
                    } else {
                        writeSimple(out, 404, "Not Found", "Não encontrado")
                    }
                }
            }
        } catch (_: Exception) {
            // client closed connection mid-stream (normal during video seek)
        } finally {
            runCatching { sock.close() }
        }
    }

    private fun findSubtitleFile(target: File?): File? {
        if (target == null) return null
        if (target.isFile && target.extension.lowercase() in listOf("srt", "vtt")) return target
        val parent = target.parentFile ?: return null
        val base = target.nameWithoutExtension
        val candidates = listOf("$base.srt", "$base.vtt", "$base.pt.srt", "$base.pt-BR.srt", "$base.pt.vtt")
        return candidates.map { File(parent, it) }.firstOrNull { it.isFile && it.canRead() }
    }

    private fun resolveSafe(rawRel: String): File? {
        val cleaned = rawRel.trim().replace('\\', '/').removePrefix("/")
        val candidate = if (cleaned.isEmpty()) rootDir else File(rootDir, cleaned)
        val canonical = runCatching { candidate.canonicalFile }.getOrNull() ?: return null
        return if (canonical.path == rootDir.path || canonical.path.startsWith(rootDir.path + File.separator)) {
            canonical
        } else null
    }

    private fun serveFile(out: BufferedOutputStream, file: File, headOnly: Boolean, rangeHeader: String?) {
        val total = file.length()
        val mime = guessMime(file.extension)
        var start = 0L
        var end = (total - 1L).coerceAtLeast(0L)
        var partial = false

        if (rangeHeader != null && rangeHeader.startsWith("bytes=") && total > 0L) {
            val spec = rangeHeader.removePrefix("bytes=").substringBefore(",").trim()
            val dash = spec.indexOf('-')
            if (dash >= 0) {
                val sStr = spec.substring(0, dash).trim()
                val eStr = spec.substring(dash + 1).trim()
                start = sStr.toLongOrNull() ?: 0L
                end = if (eStr.isNotEmpty()) eStr.toLongOrNull() ?: end else end
                if (start >= total) start = total - 1L
                if (end >= total) end = total - 1L
                if (start <= end) partial = true
            }
        }

        val contentLen = if (total == 0L) 0L else (end - start + 1L)
        if (partial) {
            writeHeaders(
                out, 206, "Partial Content", mime, contentLen,
                acceptRanges = true,
                contentRange = "bytes $start-$end/$total"
            )
        } else {
            writeHeaders(out, 200, "OK", mime, total, acceptRanges = true)
        }
        out.flush()
        if (headOnly || total == 0L) return

        FileInputStream(file).use { fis ->
            var skipRemaining = start
            while (skipRemaining > 0) {
                val skipped = fis.skip(skipRemaining)
                if (skipped <= 0) break
                skipRemaining -= skipped
            }
            val buf = ByteArray(64 * 1024)
            var left = contentLen
            while (left > 0) {
                val read = fis.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (read <= 0) break
                out.write(buf, 0, read)
                left -= read
            }
            out.flush()
        }
    }

    private fun serveDirectoryHtml(out: BufferedOutputStream, dir: File, relPath: String, headOnly: Boolean) {
        val entries = dir.listFiles()
            ?.filter { !it.name.startsWith(".") }
            ?.sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
            .orEmpty()
        val normRel = "/" + relPath.trim('/').replace('\\', '/')
        val sb = StringBuilder()
        sb.append("<!doctype html><html><head><meta charset='utf-8'>")
        sb.append("<meta name='viewport' content='width=device-width,initial-scale=1'>")
        sb.append("<title>IkariFiles</title>")
        sb.append("<style>body{background:#0b1211;color:#e8f5f2;font-family:sans-serif;margin:20px}h2{color:#1de9b6}a{display:block;padding:12px 14px;margin:6px 0;background:#13211f;color:#e8f5f2;text-decoration:none;border-radius:10px}a:hover{background:#1b332f}</style>")
        sb.append("</head><body><h2>IkariFiles — ").append(escapeHtml(normRel)).append("</h2>")
        if (normRel != "/") {
            val parent = normRel.trimEnd('/').substringBeforeLast('/').ifBlank { "/" }
            sb.append("<a href='/browse?path=").append(enc(parent)).append("'>⬅ Voltar</a>")
        }
        entries.forEach { f ->
            val childRel = if (normRel == "/") "/${f.name}" else "$normRel/${f.name}"
            if (f.isDirectory) {
                sb.append("<a href='/browse?path=").append(enc(childRel)).append("'>📁 ").append(escapeHtml(f.name)).append("</a>")
            } else {
                sb.append("<a href='/stream?path=").append(enc(childRel)).append("'>▶ ").append(escapeHtml(f.name)).append("</a>")
            }
        }
        sb.append("</body></html>")
        val body = sb.toString().toByteArray(Charsets.UTF_8)
        writeHeaders(out, 200, "OK", "text/html; charset=utf-8", body.size.toLong(), acceptRanges = false)
        if (!headOnly) out.write(body)
        out.flush()
    }

    private fun writeHeaders(
        out: BufferedOutputStream,
        code: Int,
        status: String,
        mime: String,
        contentLength: Long,
        acceptRanges: Boolean,
        contentRange: String? = null
    ) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 $code $status\r\n")
        sb.append("Content-Type: $mime\r\n")
        sb.append("Content-Length: $contentLength\r\n")
        if (acceptRanges) sb.append("Accept-Ranges: bytes\r\n")
        if (contentRange != null) sb.append("Content-Range: $contentRange\r\n")
        sb.append("Access-Control-Allow-Origin: *\r\n")
        sb.append("Connection: close\r\n\r\n")
        out.write(sb.toString().toByteArray(Charsets.US_ASCII))
    }

    private fun writeSimple(out: BufferedOutputStream, code: Int, status: String, msg: String) {
        val body = msg.toByteArray(Charsets.UTF_8)
        writeHeaders(out, code, status, "text/plain; charset=utf-8", body.size.toLong(), acceptRanges = false)
        out.write(body)
        out.flush()
    }

    private fun parseQuery(q: String): Map<String, String> {
        if (q.isBlank()) return emptyMap()
        return buildMap {
            q.split("&").forEach { pair ->
                val idx = pair.indexOf('=')
                if (idx > 0) {
                    val k = runCatching { URLDecoder.decode(pair.substring(0, idx), "UTF-8") }.getOrDefault("")
                    val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault("")
                    if (k.isNotEmpty()) put(k, v)
                }
            }
        }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
    private fun escapeHtml(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    companion object {
        fun guessMime(ext: String): String = when (ext.lowercase()) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "3gp" -> "video/3gpp"
            "ts", "mts" -> "video/mp2t"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            "ogg", "opus" -> "audio/ogg"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "pdf" -> "application/pdf"
            "srt" -> "application/x-subrip; charset=utf-8"
            "vtt" -> "text/vtt; charset=utf-8"
            "txt", "md", "log", "json", "xml" -> "text/plain; charset=utf-8"
            else -> "application/octet-stream"
        }

        fun httpPortFor(ftpPort: Int): Int = (ftpPort + 10).coerceIn(1024, 65535)

        fun streamUrl(host: String, httpPort: Int, remotePath: String): String {
            val encoded = URLEncoder.encode(remotePath, "UTF-8")
            return "http://$host:$httpPort/stream?path=$encoded"
        }

        fun subtitleCheckUrl(host: String, httpPort: Int, remoteVideoPath: String): String {
            val encoded = URLEncoder.encode(remoteVideoPath, "UTF-8")
            return "http://$host:$httpPort/subcheck?path=$encoded"
        }

        fun subtitleUrl(host: String, httpPort: Int, remoteSubPath: String): String {
            val encoded = URLEncoder.encode(remoteSubPath, "UTF-8")
            return "http://$host:$httpPort/sub?path=$encoded"
        }

        fun findSubtitleUrl(host: String, httpPort: Int, remoteVideoPath: String): String? = runCatching {
            val url = java.net.URL(subtitleCheckUrl(host, httpPort, remoteVideoPath))
            val conn = (url.openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 700
                readTimeout = 700
                requestMethod = "GET"
            }
            val code = conn.responseCode
            val result = if (code == 200) {
                val subPath = conn.inputStream.bufferedReader(Charsets.UTF_8).readText().trim()
                if (subPath.isNotBlank()) subtitleUrl(host, httpPort, subPath) else null
            } else null
            conn.disconnect()
            result
        }.getOrNull()

        fun ping(host: String, httpPort: Int, timeoutMs: Int = 900): Boolean = runCatching {
            val url = java.net.URL("http://$host:$httpPort/ping")
            val conn = (url.openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                requestMethod = "GET"
            }
            val code = conn.responseCode
            conn.disconnect()
            code == 200
        }.getOrDefault(false)
    }
}
