package com.mazokazorb.ikarifiles.ftp

import com.mazokazorb.ikarifiles.model.FtpRemoteEntry
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.Charset
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class FtpConnectionParams(
    val host: String,
    val port: Int = 21,
    val username: String = "USER",
    val password: String = "",
    val useFtps: Boolean = false,
    val anonymous: Boolean = false,
    val passiveMode: Boolean = true,
    val charset: String = "UTF-8",
    val initialPath: String = "/",
    val label: String = ""
) {
    fun toUrl(): String {
        val scheme = if (useFtps) "ftps" else "ftp"
        val auth = if (anonymous || username.isBlank()) "" else if (password.isBlank()) "$username@" else "$username:$password@"
        val pathPart = if (initialPath.isBlank() || initialPath == "/") "" else if (initialPath.startsWith("/")) initialPath else "/$initialPath"
        return "$scheme://$auth$host:$port$pathPart"
    }
}

class FtpClient {
    private var control: Socket? = null
    private var reader: BufferedReader? = null
    private var writer: BufferedWriter? = null
    private var currentHost: String = ""
    private var currentCharset: Charset = Charsets.UTF_8
    private var activeFtps: Boolean = false
    private var usePassive: Boolean = true
    var lastParams: FtpConnectionParams? = null
        private set

    val isConnected: Boolean get() = control?.isConnected == true && control?.isClosed == false

    private fun trustAllSslContext(): SSLContext {
        val tm = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })
        return SSLContext.getInstance("TLS").apply { init(null, tm, SecureRandom()) }
    }

    fun connect(params: FtpConnectionParams): String {
        disconnect()
        lastParams = params
        currentHost = params.host
        currentCharset = runCatching { Charset.forName(params.charset.ifBlank { "UTF-8" }) }.getOrDefault(Charsets.UTF_8)
        activeFtps = params.useFtps
        usePassive = params.passiveMode

        val rawSock = Socket()
        rawSock.connect(InetSocketAddress(params.host, params.port), 10000)
        rawSock.soTimeout = 15000
        control = rawSock
        reader = BufferedReader(InputStreamReader(rawSock.getInputStream(), currentCharset))
        writer = BufferedWriter(OutputStreamWriter(rawSock.getOutputStream(), currentCharset))

        val welcome = readReply()
        if (!welcome.startsWith("220")) throw IllegalStateException("Resposta inesperada: $welcome")

        if (params.useFtps) {
            val authReply = sendCommand("AUTH TLS")
            if (!authReply.startsWith("234") && !authReply.startsWith("334")) {
                throw IllegalStateException("Servidor não suporta FTPS (AUTH TLS): $authReply")
            }
            val sslSock = trustAllSslContext().socketFactory.createSocket(
                rawSock, params.host, params.port, true
            ) as SSLSocket
            sslSock.soTimeout = 15000
            sslSock.startHandshake()
            control = sslSock
            reader = BufferedReader(InputStreamReader(sslSock.getInputStream(), currentCharset))
            writer = BufferedWriter(OutputStreamWriter(sslSock.getOutputStream(), currentCharset))
        }

        val loginUser = if (params.anonymous) "anonymous" else params.username.ifBlank { "anonymous" }
        val loginPass = if (params.anonymous) "anonymous@" else params.password.ifBlank { "anonymous@" }
        val u = sendCommand("USER $loginUser")
        if (u.startsWith("331")) {
            val p = sendCommand("PASS $loginPass")
            if (!p.startsWith("230")) throw IllegalStateException("Falha no login: $p")
        } else if (!u.startsWith("230")) {
            throw IllegalStateException("Falha no usuário: $u")
        }

        if (params.useFtps) {
            runCatching { sendCommand("PBSZ 0") }
            runCatching { sendCommand("PROT P") }
        }
        if (currentCharset.name().equals("UTF-8", ignoreCase = true)) {
            runCatching { sendCommand("OPTS UTF8 ON") }
        }
        sendCommand("TYPE I")
        if (params.initialPath.isNotBlank() && params.initialPath != "/") {
            runCatching { sendCommand("CWD ${params.initialPath}") }
        }
        return pwd()
    }

    fun ensureConnected(): Boolean {
        if (isConnected && noop()) return true
        val p = lastParams ?: return false
        return runCatching {
            connect(p)
            true
        }.getOrDefault(false)
    }

    fun noop(): Boolean {
        if (!isConnected) return false
        return runCatching { sendCommand("NOOP").startsWith("200") }.getOrDefault(false)
    }

    fun disconnect() {
        runCatching { if (isConnected) sendCommand("QUIT") }
        runCatching { control?.close() }
        control = null
        reader = null
        writer = null
    }

    private fun readReply(): String {
        val r = reader ?: throw IllegalStateException("Not connected")
        val first = r.readLine() ?: throw IllegalStateException("Conexão encerrada")
        if (first.length >= 4 && first[3] == '-') {
            val code = first.substring(0, 3)
            while (true) {
                val line = r.readLine() ?: break
                if (line.startsWith("$code ")) return line
            }
        }
        return first
    }

    fun finishDataReply() {
        runCatching { readReply() }
    }

    private fun sendCommand(cmd: String): String {
        val w = writer ?: throw IllegalStateException("Not connected")
        w.write("$cmd\r\n")
        w.flush()
        return readReply()
    }

    private fun wrapDataSocketIfFtps(base: Socket, host: String, port: Int): Socket {
        return if (activeFtps) {
            (trustAllSslContext().socketFactory.createSocket(base, host, port, true) as SSLSocket).apply {
                soTimeout = 30000
                startHandshake()
            }
        } else {
            base
        }
    }

    private fun openDataChannel(command: String, restOffset: Long = 0L): Socket {
        if (usePassive) {
            val data = openPassiveData()
            if (restOffset > 0L) {
                val restReply = sendCommand("REST $restOffset")
                if (!restReply.startsWith("350")) {
                    // Server ignored REST; continue from 0
                }
            }
            val r = sendCommand(command)
            if (!r.startsWith("150") && !r.startsWith("125")) {
                data.close()
                throw IllegalStateException("$command falhou: $r")
            }
            return data
        }
        val rawIp = control?.localAddress?.hostAddress
            ?: throw IllegalStateException("Não conectado")
        val localIp = rawIp.removePrefix("::ffff:").substringBefore("%")
        val ipv4Parts = localIp.split(".")
        if (ipv4Parts.size != 4 || ipv4Parts.any { it.toIntOrNull() !in 0..255 } || localIp == "127.0.0.1") {
            throw IllegalStateException("Modo ativo (PORT) requer IPv4 local válido; ative o Modo passivo (PASV).")
        }
        val server = ServerSocket(0)
        server.soTimeout = 15000
        return server.use { ss ->
            val port = ss.localPort
            val ipParts = localIp.replace('.', ',')
            val portCmd = "PORT $ipParts,${port / 256},${port % 256}"
            val portReply = sendCommand(portCmd)
            if (!portReply.startsWith("200")) {
                throw IllegalStateException("PORT falhou: $portReply")
            }
            if (restOffset > 0L) {
                runCatching { sendCommand("REST $restOffset") }
            }
            val cmdReply = sendCommand(command)
            if (!cmdReply.startsWith("150") && !cmdReply.startsWith("125")) {
                throw IllegalStateException("$command falhou: $cmdReply")
            }
            val accepted = ss.accept().apply { soTimeout = 30000 }
            wrapDataSocketIfFtps(accepted, accepted.inetAddress.hostAddress ?: currentHost, accepted.port)
        }
    }

    private fun openPassiveData(): Socket {
        val reply = sendCommand("PASV")
        val start = reply.indexOf('(')
        val end = reply.indexOf(')')
        if (start >= 0 && end > start) {
            val parts = reply.substring(start + 1, end).split(",").map { it.trim().toInt() }
            if (parts.size == 6) {
                val ip = parts.subList(0, 4).joinToString(".")
                val port = parts[4] * 256 + parts[5]
                val targetHost = if (ip == "0.0.0.0" || ip == "127.0.0.1") currentHost else ip
                val base = Socket()
                base.connect(InetSocketAddress(targetHost, port), 10000)
                base.soTimeout = 30000
                return if (activeFtps) {
                    (trustAllSslContext().socketFactory.createSocket(base, targetHost, port, true) as SSLSocket).apply {
                        soTimeout = 30000
                        startHandshake()
                    }
                } else {
                    base
                }
            }
        }
        throw IllegalStateException("PASV falhou: $reply")
    }

    fun openReadStream(remotePath: String, offset: Long = 0L): Socket {
        return openDataChannel("RETR $remotePath", offset)
    }

    fun pwd(): String {
        val r = sendCommand("PWD")
        val q1 = r.indexOf('"')
        val q2 = r.lastIndexOf('"')
        return if (q1 >= 0 && q2 > q1) r.substring(q1 + 1, q2) else "/"
    }

    fun list(dirPath: String): List<FtpRemoteEntry> {
        return try {
            listInternal(dirPath)
        } catch (e: Exception) {
            if (ensureConnected()) listInternal(dirPath) else throw e
        }
    }

    private fun listInternal(dirPath: String): List<FtpRemoteEntry> {
        sendCommand("CWD $dirPath")
        val data = openDataChannel("LIST")
        val lines = mutableListOf<String>()
        data.use { s ->
            BufferedReader(InputStreamReader(s.getInputStream(), currentCharset)).use { br ->
                while (true) {
                    val line = br.readLine() ?: break
                    if (line.isNotBlank()) lines.add(line)
                }
            }
        }
        readReply() // 226
        val base = if (dirPath.endsWith("/")) dirPath else "$dirPath/"
        return lines.mapNotNull { parseUnixListLine(it, base) }
    }

    private fun parseUnixListLine(line: String, base: String): FtpRemoteEntry? {
        val tokens = line.trim().split(Regex("\\s+"), limit = 9)
        if (tokens.size < 9) return null
        val isDir = tokens[0].startsWith("d")
        val size = tokens[4].toLongOrNull() ?: 0L
        val date = "${tokens[5]} ${tokens[6]} ${tokens[7]}"
        val name = tokens[8]
        if (name == "." || name == "..") return null
        return FtpRemoteEntry(name = name, path = "$base$name", isDirectory = isDir, sizeBytes = size, rawDate = date)
    }

    fun download(
        remotePath: String,
        destFile: File,
        cancelFlag: AtomicBoolean? = null,
        onProgress: (Long) -> Unit = {}
    ) {
        val data = openDataChannel("RETR $remotePath")
        destFile.parentFile?.mkdirs()
        var total = 0L
        var cancelled = false
        data.use { s ->
            FileOutputStream(destFile).use { fos ->
                val buf = ByteArray(65536)
                val inp = s.getInputStream()
                while (true) {
                    if (cancelFlag?.get() == true) {
                        cancelled = true
                        break
                    }
                    val read = inp.read(buf)
                    if (read <= 0) break
                    fos.write(buf, 0, read)
                    total += read
                    onProgress(total)
                }
            }
        }
        if (cancelled) {
            runCatching { destFile.delete() }
            runCatching { sendCommand("ABOR") }
            throw InterruptedException("Transferência cancelada")
        }
        readReply()
    }

    fun downloadToBytes(remotePath: String, maxBytes: Int = 8 * 1024 * 1024): ByteArray {
        val data = openDataChannel("RETR $remotePath")
        val baos = java.io.ByteArrayOutputStream()
        data.use { s ->
            val buf = ByteArray(32768)
            val inp = s.getInputStream()
            while (baos.size() < maxBytes) {
                val read = inp.read(buf, 0, minOf(buf.size, maxBytes - baos.size()))
                if (read <= 0) break
                baos.write(buf, 0, read)
            }
        }
        readReply()
        return baos.toByteArray()
    }

    fun upload(
        localFile: File,
        remoteDir: String,
        targetName: String = localFile.name,
        cancelFlag: AtomicBoolean? = null,
        onProgress: (Long) -> Unit = {}
    ) {
        val base = if (remoteDir.endsWith("/")) remoteDir else "$remoteDir/"
        val data = openDataChannel("STOR $base$targetName")
        var total = 0L
        var cancelled = false
        data.use { s ->
            FileInputStream(localFile).use { fis ->
                val buf = ByteArray(65536)
                val out = s.getOutputStream()
                while (true) {
                    if (cancelFlag?.get() == true) {
                        cancelled = true
                        break
                    }
                    val read = fis.read(buf)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    total += read
                    onProgress(total)
                }
                out.flush()
            }
        }
        if (cancelled) {
            runCatching { sendCommand("ABOR") }
            throw InterruptedException("Upload cancelado")
        }
        readReply()
    }

    fun copyRemoteFile(sourceRemotePath: String, targetDir: String, cacheDir: File, fileName: String) {
        val tmp = File(cacheDir, "ftp_cp_${System.currentTimeMillis()}_$fileName")
        try {
            download(sourceRemotePath, tmp)
            upload(tmp, targetDir, targetName = fileName)
        } finally {
            runCatching { tmp.delete() }
        }
    }

    fun deleteRecursive(path: String, isDirectory: Boolean): Boolean {
        if (!isDirectory) return deleteFile(path)
        val children = runCatching { listInternal(path) }.getOrDefault(emptyList())
        for (child in children) {
            deleteRecursive(child.path, child.isDirectory)
        }
        return removeDir(path)
    }

    fun makeDir(path: String): Boolean = sendCommand("MKD $path").startsWith("257")
    fun deleteFile(path: String): Boolean = sendCommand("DELE $path").startsWith("250")
    fun removeDir(path: String): Boolean = sendCommand("RMD $path").startsWith("250")
    fun rename(oldPath: String, newPath: String): Boolean {
        val r1 = sendCommand("RNFR $oldPath")
        if (!r1.startsWith("350")) return false
        return sendCommand("RNTO $newPath").startsWith("250")
    }
}
