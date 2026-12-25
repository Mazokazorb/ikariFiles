package com.mazokazorb.ikarifiles.cast

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.RandomAccessFile
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.net.URLDecoder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

data class DlnaDevice(
    val name: String,
    val host: String,
    val locationUrl: String,
    val controlUrl: String,
    val renderingControlUrl: String? = null
)

data class CastPlaybackState(
    val commandSeq: Int = 0,
    val action: String = "play", // play, pause, seek, volume, mute, speed, stop, reload
    val targetSec: Double = 0.0,
    val volume: Float = 1.0f,
    val muted: Boolean = false,
    val speed: Float = 1.0f,
    val tvCurrentSec: Double = 0.0,
    val tvDurationSec: Double = 0.0,
    val tvPlaying: Boolean = false,
    val tvConnected: Boolean = false,
    val fileName: String = ""
)

/**
 * Rock-solid dual-mode LAN TV casting server:
 * 1) Universal Smart TV Web Player (HTTP Range-206 + HEAD support + remote control polling API)
 * 2) DLNA / UPnP SSDP Discovery + AVTransport (DIDL-Lite, Play/Pause/Seek/Stop/GetPositionInfo)
 *    + RenderingControl (SetVolume/SetMute)
 */
object TvCastServer {
    private var serverSocket: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    private val seq = AtomicInteger(0)

    @Volatile var running: Boolean = false
        private set
    @Volatile var currentFile: File? = null
        private set
    @Volatile var port: Int = 8999
        private set
    @Volatile var ipAddress: String = ""
        private set
    @Volatile var state: CastPlaybackState = CastPlaybackState()
        private set

    val watchUrl: String
        get() = if (running && ipAddress.isNotBlank()) "http://$ipAddress:$port/" else ""

    val streamUrl: String
        get() = if (running && ipAddress.isNotBlank()) "http://$ipAddress:$port/video" else ""

    fun getLocalIp(): String = runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces()
        for (intf in interfaces) {
            if (!intf.isUp || intf.isLoopback) continue
            for (addr in intf.inetAddresses) {
                if (addr is Inet4Address && !addr.isLoopbackAddress) {
                    val s = addr.hostAddress.orEmpty()
                    if (s.startsWith("192.168.") || s.startsWith("10.") || s.startsWith("172.")) return s
                }
            }
        }
        "127.0.0.1"
    }.getOrDefault("127.0.0.1")

    @Synchronized
    fun startOrSwitch(videoFile: File): String {
        val activeSock = serverSocket
        if (running && activeSock != null && !activeSock.isClosed) {
            currentFile = videoFile
            state = state.copy(
                commandSeq = seq.incrementAndGet(),
                action = "reload",
                targetSec = 0.0,
                tvCurrentSec = 0.0,
                tvDurationSec = 0.0,
                tvPlaying = true,
                fileName = videoFile.nameWithoutExtension
            )
            return watchUrl
        }
        stop()
        currentFile = videoFile
        ipAddress = getLocalIp()
        val ss = ServerSocket(0)
        port = ss.localPort
        serverSocket = ss
        running = true
        state = CastPlaybackState(
            commandSeq = seq.incrementAndGet(),
            action = "play",
            tvPlaying = true,
            fileName = videoFile.nameWithoutExtension
        )

        pool.execute {
            while (running && !ss.isClosed) {
                try {
                    val client = ss.accept()
                    pool.execute { handleClient(client) }
                } catch (_: Exception) {
                    break
                }
            }
        }
        return watchUrl
    }

    @Synchronized
    fun stop() {
        running = false
        runCatching { serverSocket?.close() }
        serverSocket = null
        state = CastPlaybackState(
            commandSeq = seq.incrementAndGet(),
            action = "stop",
            tvPlaying = false,
            tvConnected = false
        )
    }

    fun sendCommand(
        action: String,
        targetSec: Double = state.targetSec,
        volume: Float = state.volume,
        muted: Boolean = state.muted,
        speed: Float = state.speed
    ) {
        state = state.copy(
            commandSeq = seq.incrementAndGet(),
            action = action,
            targetSec = targetSec.coerceAtLeast(0.0),
            volume = volume.coerceIn(0f, 1f),
            muted = muted,
            speed = speed.coerceIn(0.25f, 4f),
            tvPlaying = when (action) {
                "play", "reload" -> true
                "pause", "stop" -> false
                else -> state.tvPlaying
            }
        )
    }

    private fun mimeFor(file: File): String = when (file.extension.lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "avi" -> "video/x-msvideo"
        "mov" -> "video/quicktime"
        "3gp" -> "video/3gpp"
        "ts", "mts" -> "video/mp2t"
        else -> "video/mp4"
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
            val reqLine = reader.readLine() ?: return
            val parts = reqLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val path = parts[1].substringBefore("?")
            val query = parts[1].substringAfter("?", "")

            val headers = mutableMapOf<String, String>()
            var line = reader.readLine()
            while (!line.isNullOrEmpty()) {
                val idx = line.indexOf(':')
                if (idx > 0) headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                line = reader.readLine()
            }

            val out = BufferedOutputStream(s.getOutputStream())
            when (path) {
                "/", "/index.html" -> sendHtml(out, buildTvHtml(), headOnly = method == "HEAD")
                "/video" -> sendVideo(out, headers["range"], headOnly = method == "HEAD")
                "/api/state" -> {
                    val json = JSONObject().apply {
                        put("seq", state.commandSeq)
                        put("action", state.action)
                        put("targetSec", state.targetSec)
                        put("volume", state.volume.toDouble())
                        put("muted", state.muted)
                        put("speed", state.speed.toDouble())
                        put("title", state.fileName)
                    }.toString()
                    sendJson(out, json)
                }
                "/api/report" -> {
                    val params = parseQuery(query)
                    val cur = params["t"]?.toDoubleOrNull() ?: state.tvCurrentSec
                    val dur = params["d"]?.toDoubleOrNull() ?: state.tvDurationSec
                    val playing = params["p"] == "1"
                    state = state.copy(
                        tvCurrentSec = cur,
                        tvDurationSec = dur,
                        tvPlaying = playing,
                        tvConnected = true
                    )
                    sendJson(out, "{\"ok\":true}")
                }
                else -> {
                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".toByteArray())
                    out.flush()
                }
            }
        }
    }

    private fun parseQuery(q: String): Map<String, String> =
        q.split("&").mapNotNull {
            val eq = it.indexOf('=')
            if (eq > 0) URLDecoder.decode(it.substring(0, eq), "UTF-8") to URLDecoder.decode(it.substring(eq + 1), "UTF-8") else null
        }.toMap()

    private fun sendHtml(out: BufferedOutputStream, html: String, headOnly: Boolean) {
        val bytes = html.toByteArray(Charsets.UTF_8)
        val hdr = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n"
        out.write(hdr.toByteArray())
        if (!headOnly) out.write(bytes)
        out.flush()
    }

    private fun sendJson(out: BufferedOutputStream, json: String) {
        val bytes = json.toByteArray(Charsets.UTF_8)
        val hdr = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nAccess-Control-Allow-Origin: *\r\nContent-Length: ${bytes.size}\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n"
        out.write(hdr.toByteArray())
        out.write(bytes)
        out.flush()
    }

    private fun sendVideo(out: BufferedOutputStream, rangeHeader: String?, headOnly: Boolean) {
        val file = currentFile ?: return
        if (!file.exists()) return
        val total = file.length()
        val mime = mimeFor(file)

        var start = 0L
        var end = total - 1
        val isPartial = !headOnly && rangeHeader != null && rangeHeader.startsWith("bytes=")
        if (isPartial) {
            val rangeSpec = rangeHeader.orEmpty().removePrefix("bytes=").substringBefore(",")
            val s = rangeSpec.substringBefore("-")
            val e = rangeSpec.substringAfter("-", "")
            start = s.toLongOrNull() ?: 0L
            end = if (e.isNotBlank()) (e.toLongOrNull() ?: (total - 1)).coerceAtMost(total - 1) else total - 1
        }
        val length = (end - start + 1).coerceAtLeast(0L)
        val status = if (isPartial) "206 Partial Content" else "200 OK"
        val hdr = buildString {
            append("HTTP/1.1 $status\r\n")
            append("Content-Type: $mime\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("transferMode.dlna.org: Streaming\r\n")
            append("contentFeatures.dlna.org: DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n")
            if (isPartial) append("Content-Range: bytes $start-$end/$total\r\n")
            append("Content-Length: $length\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(hdr.toByteArray())
        if (headOnly) {
            out.flush()
            return
        }

        RandomAccessFile(file, "r").use { raf ->
            raf.seek(start)
            val buf = ByteArray(64 * 1024)
            var remaining = length
            while (remaining > 0 && running) {
                val read = raf.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                if (read <= 0) break
                out.write(buf, 0, read)
                remaining -= read
            }
        }
        out.flush()
    }

    private fun buildTvHtml(): String {
        val title = (currentFile?.nameWithoutExtension ?: "IkariFiles TV").replace("<", "&lt;")
        return """
            <!doctype html>
            <html lang="pt-BR">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width,initial-scale=1">
              <title>$title — IkariFiles TV</title>
              <style>
                * { box-sizing: border-box; margin: 0; padding: 0; }
                body { background: #000; color: #fff; font-family: system-ui, sans-serif; height: 100vh; overflow: hidden; display: flex; align-items: center; justify-content: center; }
                video { width: 100vw; height: 100vh; object-fit: contain; background: #000; }
                .hud { position: fixed; top: 18px; left: 18px; background: rgba(0,0,0,.72); padding: 9px 15px; border-radius: 12px; font-size: 15px; color: #26C6DA; opacity: .95; transition: opacity .35s; pointer-events: none; z-index: 9; }
                .fs { position: fixed; top: 18px; right: 18px; background: rgba(255,255,255,.15); color: #fff; border: 1px solid rgba(255,255,255,.3); padding: 8px 14px; border-radius: 10px; font-size: 13px; cursor: pointer; z-index: 10; }
              </style>
            </head>
            <body>
              <div class="hud" id="hud">$title</div>
              <button class="fs" onclick="toggleFs()">⛶ Tela cheia</button>
              <video id="v" src="/video" controls autoplay playsinline></video>
              <script>
                const v = document.getElementById('v');
                const hud = document.getElementById('hud');
                let lastSeq = 0;
                function flash(txt) {
                  hud.textContent = txt;
                  hud.style.opacity = '1';
                  clearTimeout(window._ht);
                  window._ht = setTimeout(() => hud.style.opacity = '0.15', 2200);
                }
                function toggleFs() {
                  if (!document.fullscreenElement) document.documentElement.requestFullscreen?.().catch(()=>{});
                  else document.exitFullscreen?.().catch(()=>{});
                }
                document.addEventListener('keydown', (e) => {
                  if (e.key === 'ArrowRight') { v.currentTime += 10; flash('⏩ +10s'); }
                  else if (e.key === 'ArrowLeft') { v.currentTime = Math.max(0, v.currentTime - 10); flash('⏪ -10s'); }
                  else if (e.key === 'Enter' || e.key === ' ') { if (v.paused) v.play(); else v.pause(); }
                });
                flash('$title');
                setInterval(async () => {
                  try {
                    const r = await fetch('/api/state', { cache: 'no-store' });
                    const st = await r.json();
                    if (st.seq !== lastSeq) {
                      lastSeq = st.seq;
                      if (st.action === 'reload') {
                        v.src = '/video?t=' + Date.now();
                        v.load();
                        v.play().catch(()=>{});
                        flash('▶ ' + (st.title || 'Novo vídeo'));
                      } else if (st.action === 'play') { v.play().catch(()=>{}); flash('▶ Reproduzindo'); }
                      else if (st.action === 'pause') { v.pause(); flash('⏸ Pausado'); }
                      else if (st.action === 'seek') { v.currentTime = Math.max(0, st.targetSec); flash('⏩ ' + Math.round(st.targetSec) + 's'); }
                      else if (st.action === 'volume') { v.volume = st.volume; v.muted = false; flash('🔊 ' + Math.round(st.volume*100) + '%'); }
                      else if (st.action === 'mute') { v.muted = st.muted; flash(st.muted ? '🔇 Mudo' : '🔊 Som ativo'); }
                      else if (st.action === 'speed') { v.playbackRate = st.speed; flash('⚡ ' + st.speed + 'x'); }
                      else if (st.action === 'stop') { v.pause(); v.currentTime = 0; flash('⏹ Parado'); }
                    }
                    const p = v.paused ? 0 : 1;
                    fetch('/api/report?t=' + (v.currentTime||0).toFixed(1) + '&d=' + (v.duration||0).toFixed(1) + '&p=' + p).catch(()=>{});
                  } catch (e) { console.debug(e); }
                }, 500);
              </script>
            </body>
            </html>
        """.trimIndent()
    }

    // === DLNA / UPnP SSDP DISCOVERY & SOAP CONTROL ===
    suspend fun discoverDlnaDevices(timeoutMs: Int = 2500): List<DlnaDevice> = withContext(Dispatchers.IO) {
        val found = LinkedHashMap<String, DlnaDevice>()
        runCatching {
            val socket = DatagramSocket()
            socket.soTimeout = 700
            val targets = listOf(
                "urn:schemas-upnp-org:device:MediaRenderer:1",
                "urn:schemas-upnp-org:service:AVTransport:1"
            )
            val group = InetAddress.getByName("239.255.255.250")
            targets.forEach { st ->
                val msg = buildString {
                    append("M-SEARCH * HTTP/1.1\r\n")
                    append("HOST: 239.255.255.250:1900\r\n")
                    append("MAN: \"ssdp:discover\"\r\n")
                    append("MX: 2\r\n")
                    append("ST: $st\r\n\r\n")
                }.toByteArray()
                socket.send(DatagramPacket(msg, msg.size, group, 1900))
            }
            val end = System.currentTimeMillis() + timeoutMs
            val buf = ByteArray(2048)
            while (System.currentTimeMillis() < end) {
                val pkt = DatagramPacket(buf, buf.size)
                try {
                    socket.receive(pkt)
                    val resp = String(pkt.data, 0, pkt.length)
                    val loc = Regex("(?i)LOCATION:\\s*(.+)").find(resp)?.groupValues?.get(1)?.trim() ?: continue
                    if (!found.containsKey(loc)) {
                        parseDlnaDevice(loc)?.let { found[loc] = it }
                    }
                } catch (e: Exception) { android.util.Log.w("TvCastServer", "Erro no streaming HTTP", e) }
            }
            socket.close()
        }
        found.values.toList()
    }

    private fun parseDlnaDevice(locationUrl: String): DlnaDevice? = runCatching {
        val conn = (URL(locationUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 1600
            readTimeout = 1600
        }
        val xml = conn.inputStream.bufferedReader().readText()
        conn.disconnect()
        val name = Regex("<friendlyName>(.*?)</friendlyName>", RegexOption.DOT_MATCHES_ALL)
            .find(xml)?.groupValues?.get(1)?.trim() ?: "Smart TV"
        val avMatch = Regex(
            "<serviceType>[^<]*AVTransport:1</serviceType>.*?<controlURL>(.*?)</controlURL>",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        ).find(xml)?.groupValues?.get(1)?.trim() ?: return null
        val rcMatch = Regex(
            "<serviceType>[^<]*RenderingControl:1</serviceType>.*?<controlURL>(.*?)</controlURL>",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        ).find(xml)?.groupValues?.get(1)?.trim()
        val base = URL(locationUrl)
        DlnaDevice(
            name = name,
            host = base.host,
            locationUrl = locationUrl,
            controlUrl = URL(base, avMatch).toString(),
            renderingControlUrl = rcMatch?.let { URL(base, it).toString() }
        )
    }.getOrNull()

    private fun escapeXml(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    suspend fun dlnaSetUriAndPlay(device: DlnaDevice, videoFile: File, videoUrl: String): Boolean =
        withContext(Dispatchers.IO) {
            val mime = mimeFor(videoFile)
            val title = escapeXml(videoFile.nameWithoutExtension)
            val escapedUrl = escapeXml(videoUrl)
            val didl = """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"><item id="0" parentID="-1" restricted="1"><dc:title>$title</dc:title><upnp:class>object.item.videoItem</upnp:class><res protocolInfo="http-get:*:$mime:DLNA.ORG_OP=01;DLNA.ORG_CI=0">$escapedUrl</res></item></DIDL-Lite>"""
            val body = """
                <u:SetAVTransportURI xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
                  <InstanceID>0</InstanceID>
                  <CurrentURI>$escapedUrl</CurrentURI>
                  <CurrentURIMetaData>${escapeXml(didl)}</CurrentURIMetaData>
                </u:SetAVTransportURI>
            """.trimIndent()
            val ok = sendSoap(device.controlUrl, "urn:schemas-upnp-org:service:AVTransport:1#SetAVTransportURI", body)
            if (ok) dlnaPlay(device) else false
        }

    suspend fun dlnaPlay(device: DlnaDevice): Boolean = withContext(Dispatchers.IO) {
        sendSoap(device.controlUrl, "urn:schemas-upnp-org:service:AVTransport:1#Play",
            """<u:Play xmlns:u="urn:schemas-upnp-org:service:AVTransport:1"><InstanceID>0</InstanceID><Speed>1</Speed></u:Play>""")
    }

    suspend fun dlnaPause(device: DlnaDevice): Boolean = withContext(Dispatchers.IO) {
        sendSoap(device.controlUrl, "urn:schemas-upnp-org:service:AVTransport:1#Pause",
            """<u:Pause xmlns:u="urn:schemas-upnp-org:service:AVTransport:1"><InstanceID>0</InstanceID></u:Pause>""")
    }

    suspend fun dlnaStop(device: DlnaDevice): Boolean = withContext(Dispatchers.IO) {
        sendSoap(device.controlUrl, "urn:schemas-upnp-org:service:AVTransport:1#Stop",
            """<u:Stop xmlns:u="urn:schemas-upnp-org:service:AVTransport:1"><InstanceID>0</InstanceID></u:Stop>""")
    }

    suspend fun dlnaSeek(device: DlnaDevice, seconds: Long): Boolean = withContext(Dispatchers.IO) {
        val target = "%02d:%02d:%02d".format(seconds / 3600, (seconds % 3600) / 60, seconds % 60)
        sendSoap(device.controlUrl, "urn:schemas-upnp-org:service:AVTransport:1#Seek",
            """<u:Seek xmlns:u="urn:schemas-upnp-org:service:AVTransport:1"><InstanceID>0</InstanceID><Unit>REL_TIME</Unit><Target>$target</Target></u:Seek>""")
    }

    suspend fun dlnaSetVolume(device: DlnaDevice, volume0to100: Int): Boolean = withContext(Dispatchers.IO) {
        val url = device.renderingControlUrl ?: return@withContext false
        val vol = volume0to100.coerceIn(0, 100)
        sendSoap(url, "urn:schemas-upnp-org:service:RenderingControl:1#SetVolume",
            """<u:SetVolume xmlns:u="urn:schemas-upnp-org:service:RenderingControl:1"><InstanceID>0</InstanceID><Channel>Master</Channel><DesiredVolume>$vol</DesiredVolume></u:SetVolume>""")
    }

    suspend fun dlnaSetMute(device: DlnaDevice, muted: Boolean): Boolean = withContext(Dispatchers.IO) {
        val url = device.renderingControlUrl ?: return@withContext false
        sendSoap(url, "urn:schemas-upnp-org:service:RenderingControl:1#SetMute",
            """<u:SetMute xmlns:u="urn:schemas-upnp-org:service:RenderingControl:1"><InstanceID>0</InstanceID><Channel>Master</Channel><DesiredMute>${if (muted) 1 else 0}</DesiredMute></u:SetMute>""")
    }

    suspend fun dlnaGetPositionInfo(device: DlnaDevice): Pair<Double, Double>? = withContext(Dispatchers.IO) {
        val resp = sendSoapResponse(device.controlUrl, "urn:schemas-upnp-org:service:AVTransport:1#GetPositionInfo",
            """<u:GetPositionInfo xmlns:u="urn:schemas-upnp-org:service:AVTransport:1"><InstanceID>0</InstanceID></u:GetPositionInfo>""") ?: return@withContext null
        val rel = Regex("<RelTime>([^<]+)</RelTime>").find(resp)?.groupValues?.get(1) ?: return@withContext null
        val dur = Regex("<TrackDuration>([^<]+)</TrackDuration>").find(resp)?.groupValues?.get(1) ?: return@withContext null
        parseHms(rel) to parseHms(dur)
    }

    private fun parseHms(hms: String): Double {
        val p = hms.trim().split(":")
        if (p.size != 3) return 0.0
        val h = p[0].toDoubleOrNull() ?: 0.0
        val m = p[1].toDoubleOrNull() ?: 0.0
        val s = p[2].toDoubleOrNull() ?: 0.0
        return h * 3600.0 + m * 60.0 + s
    }

    private fun sendSoap(controlUrl: String, action: String, innerBody: String): Boolean =
        sendSoapResponse(controlUrl, action, innerBody) != null

    private fun sendSoapResponse(controlUrl: String, action: String, innerBody: String): String? = runCatching {
        val envelope = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>$innerBody</s:Body>
            </s:Envelope>
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val conn = (URL(controlUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 2500
            readTimeout = 2500
            setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
            setRequestProperty("SOAPAction", "\"$action\"")
        }
        conn.outputStream.use { it.write(envelope) }
        val code = conn.responseCode
        val text = if (code in 200..299) conn.inputStream.bufferedReader().readText() else null
        conn.disconnect()
        text
    }.getOrNull()
}
