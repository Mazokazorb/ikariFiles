package com.mazokazorb.ikarifiles.ftp

import android.os.Build
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

data class DiscoveredFtpHost(
    val name: String,
    val ip: String,
    val port: Int,
    val anonymous: Boolean,
    val httpPort: Int = MediaHttpServer.httpPortFor(port)
)

/**
 * Lightweight UDP LAN discovery so Android TV finds a phone running IkariFiles FTP Host
 * in one tap — zero QR code scanning or IP typing required.
 */
object FtpDiscovery {
    const val DISCOVERY_PORT = 21220
    private const val REQUEST_MAGIC = "IKARI_FTP_DISCOVER"
    private const val RESPONSE_PREFIX = "IKARI_FTP_HOST|"

    class Responder(
        private val ipProvider: () -> String,
        private val portProvider: () -> Int,
        private val anonymousProvider: () -> Boolean,
        private val httpPortProvider: () -> Int = { MediaHttpServer.httpPortFor(portProvider()) }
    ) {
        @Volatile
        private var running = false
        private var socket: DatagramSocket? = null
        private var worker: Thread? = null

        fun start() {
            if (running) return
            running = true
            worker = Thread({
                runCatching {
                    val s = DatagramSocket(DISCOVERY_PORT).apply {
                        broadcast = true
                        reuseAddress = true
                    }
                    socket = s
                    val buf = ByteArray(512)
                    val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "IkariFiles" }
                        .replace("|", " ")
                    while (running) {
                        val pkt = DatagramPacket(buf, buf.size)
                        s.receive(pkt)
                        val msg = String(pkt.data, pkt.offset, pkt.length, Charsets.UTF_8).trim()
                        if (msg == REQUEST_MAGIC) {
                            val ip = ipProvider()
                            if (ip.isNotBlank()) {
                                val payload = "$RESPONSE_PREFIX$deviceName|$ip|${portProvider()}|${anonymousProvider()}|${httpPortProvider()}"
                                val bytes = payload.toByteArray(Charsets.UTF_8)
                                val reply = DatagramPacket(bytes, bytes.size, pkt.address, pkt.port)
                                runCatching { s.send(reply) }
                            }
                        }
                    }
                }
                stop()
            }, "IkariFtpDiscoveryResponder").apply { isDaemon = true; start() }
        }

        fun stop() {
            running = false
            runCatching { socket?.close() }
            socket = null
            worker = null
        }
    }

    fun scan(localIp: String, timeoutMs: Int = 1500): List<DiscoveredFtpHost> {
        val found = LinkedHashMap<String, DiscoveredFtpHost>()
        var sock: DatagramSocket? = null
        try {
            sock = DatagramSocket().apply {
                broadcast = true
                soTimeout = 350
            }
            val req = REQUEST_MAGIC.toByteArray(Charsets.UTF_8)
            val targets = buildList {
                add("255.255.255.255")
                val parts = localIp.split(".")
                if (parts.size == 4) {
                    add("${parts[0]}.${parts[1]}.${parts[2]}.255")
                }
            }.distinct()

            targets.forEach { target ->
                runCatching {
                    val addr = InetAddress.getByName(target)
                    sock.send(DatagramPacket(req, req.size, addr, DISCOVERY_PORT))
                }
            }

            val deadline = System.currentTimeMillis() + timeoutMs
            val buf = ByteArray(512)
            while (System.currentTimeMillis() < deadline) {
                try {
                    val pkt = DatagramPacket(buf, buf.size)
                    sock.receive(pkt)
                    val msg = String(pkt.data, pkt.offset, pkt.length, Charsets.UTF_8).trim()
                    if (msg.startsWith(RESPONSE_PREFIX)) {
                        val fields = msg.removePrefix(RESPONSE_PREFIX).split("|")
                        if (fields.size >= 4) {
                            val name = fields[0].ifBlank { "IkariFiles" }
                            val ip = fields[1].ifBlank { pkt.address.hostAddress ?: "" }
                            if (ip.isBlank()) continue
                            val port = fields[2].toIntOrNull() ?: 2121
                            val anon = fields[3].toBoolean()
                            val httpPort = fields.getOrNull(4)?.toIntOrNull() ?: MediaHttpServer.httpPortFor(port)
                            found["$ip:$port"] = DiscoveredFtpHost(name, ip, port, anon, httpPort)
                        }
                    }
                } catch (_: SocketTimeoutException) {
                    // keep listening until deadline
                }
            }
        } catch (_: Exception) {
            // network unavailable or blocked
        } finally {
            runCatching { sock?.close() }
        }
        return found.values.toList()
    }
}
