package com.mazokazorb.ikarifiles.ftp

import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Loopback HTTP Range proxy that streams remote FTP files directly in RAM chunks
 * so large videos/audio/images open on TV without downloading the full file to disk.
 */
class FtpStreamProxy(
    private val connectionParamsProvider: () -> FtpConnectionParams?
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()

    var port: Int = 0
        private set

    fun start(): Int {
        if (running.get() && port > 0) return port
        val ss = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        serverSocket = ss
        port = ss.localPort
        running.set(true)
        executor.execute {
            while (running.get()) {
                try {
                    val sock = ss.accept()
                    executor.execute { handle(sock) }
                } catch (_: Exception) {
                    if (!running.get()) break
                }
            }
        }
        return port
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        port = 0
        executor.shutdownNow()
    }

    fun urlFor(remotePath: String, totalSize: Long): String {
        val p = start()
        val enc = java.net.URLEncoder.encode(remotePath, "UTF-8")
        return "http://127.0.0.1:$p/ftp?path=$enc&size=$totalSize"
    }

    private fun handle(sock: Socket) {
        sock.soTimeout = 30000
        var tempClient: FtpClient? = null
        try {
            val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
            val out = BufferedOutputStream(sock.getOutputStream())
            val reqLine = reader.readLine() ?: return
            val parts = reqLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val target = parts[1]

            var rangeHeader: String? = null
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Range:", ignoreCase = true)) {
                    rangeHeader = line.substringAfter(":").trim()
                }
            }

            val query = target.substringAfter('?', "")
            val params = buildMap {
                query.split("&").forEach { pair ->
                    val idx = pair.indexOf('=')
                    if (idx > 0) {
                        val k = runCatching { URLDecoder.decode(pair.substring(0, idx), "UTF-8") }.getOrDefault("")
                        val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault("")
                        if (k.isNotEmpty()) put(k, v)
                    }
                }
            }

            val remotePath = params["path"] ?: return
            val total = params["size"]?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val connParams = connectionParamsProvider() ?: return

            var startOffset = 0L
            var endOffset = if (total > 0L) total - 1L else Long.MAX_VALUE
            var partial = false

            if (rangeHeader != null && rangeHeader.startsWith("bytes=") && total > 0L) {
                val spec = rangeHeader.removePrefix("bytes=").substringBefore(",").trim()
                val dash = spec.indexOf('-')
                if (dash >= 0) {
                    val sStr = spec.substring(0, dash).trim()
                    val eStr = spec.substring(dash + 1).trim()
                    startOffset = sStr.toLongOrNull() ?: 0L
                    endOffset = if (eStr.isNotEmpty()) eStr.toLongOrNull() ?: (total - 1L) else (total - 1L)
                    if (startOffset >= total) startOffset = total - 1L
                    if (endOffset >= total) endOffset = total - 1L
                    if (startOffset <= endOffset) partial = true
                }
            }

            val ext = remotePath.substringAfterLast('.', "")
            val mime = MediaHttpServer.guessMime(ext)
            val contentLen = if (total > 0L) (endOffset - startOffset + 1L) else -1L

            val header = buildString {
                if (partial && total > 0L) {
                    append("HTTP/1.1 206 Partial Content\r\n")
                    append("Content-Range: bytes $startOffset-$endOffset/$total\r\n")
                } else {
                    append("HTTP/1.1 200 OK\r\n")
                }
                append("Content-Type: $mime\r\n")
                if (contentLen >= 0L) append("Content-Length: $contentLen\r\n")
                append("Accept-Ranges: bytes\r\n")
                append("Connection: close\r\n\r\n")
            }
            out.write(header.toByteArray(Charsets.US_ASCII))
            out.flush()
            if (method == "HEAD") return

            tempClient = FtpClient()
            tempClient.connect(connParams)
            val dataSock = tempClient.openReadStream(remotePath, startOffset)
            dataSock.use { s ->
                val inp = s.getInputStream()
                val buf = ByteArray(64 * 1024)
                var remaining = if (contentLen >= 0L) contentLen else Long.MAX_VALUE
                while (remaining > 0L) {
                    val toRead = if (remaining < buf.size) remaining.toInt() else buf.size
                    val read = inp.read(buf, 0, toRead)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    remaining -= read
                }
                out.flush()
            }
            runCatching { tempClient.finishDataReply() }
        } catch (_: Exception) {
            // Player seek or client disconnect
        } finally {
            runCatching { tempClient?.disconnect() }
            runCatching { sock.close() }
        }
    }
}
