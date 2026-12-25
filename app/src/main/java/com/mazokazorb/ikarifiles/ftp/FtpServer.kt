package com.mazokazorb.ikarifiles.ftp

import com.mazokazorb.ikarifiles.IkariFilesApp
import com.mazokazorb.ikarifiles.model.FtpConfig
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class FtpServer(
    private val config: FtpConfig,
    private val localIp: String,
    private val onClientsChanged: (Int) -> Unit,
    private val onEvent: (String) -> Unit
) {
    private val running = AtomicBoolean(false)
    private val clientCount = AtomicInteger(0)
    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()
    private val rootDir = File(config.rootPath).canonicalFile

    fun start() {
        if (!running.compareAndSet(false, true)) return
        serverSocket = ServerSocket(config.port)
        IkariFilesApp.log("FTP", "Server started on $localIp:${config.port} (anon=${config.anonymous})")
        onEvent("Servidor iniciado na porta ${config.port}")
        executor.execute {
            while (running.get()) {
                try {
                    val sock = serverSocket?.accept() ?: break
                    executor.execute { handleClient(sock) }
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
        onClientsChanged(0)
        onEvent("Servidor encerrado")
        IkariFilesApp.log("FTP", "Server stopped")
    }

    private fun handleClient(control: Socket) {
        val count = clientCount.incrementAndGet()
        onClientsChanged(count)
        onEvent("Cliente conectado: ${control.inetAddress?.hostAddress}")

        val reader = BufferedReader(InputStreamReader(control.getInputStream(), Charsets.UTF_8))
        val writer = BufferedWriter(OutputStreamWriter(control.getOutputStream(), Charsets.UTF_8))

        var authenticated = false
        var pendingUser: String? = null
        var currentDir = rootDir
        var renameFrom: File? = null
        var passiveSocket: ServerSocket? = null
        var activeAddr: Pair<String, Int>? = null
        var restOffset = 0L

        fun send(line: String) {
            runCatching {
                writer.write("$line\r\n")
                writer.flush()
            }
        }

        fun openDataSocket(): Socket? {
            return try {
                passiveSocket?.let { ps ->
                    ps.soTimeout = 15000
                    val s = ps.accept()
                    runCatching { ps.close() }
                    passiveSocket = null
                    s
                } ?: activeAddr?.let { (host, port) ->
                    Socket(host, port)
                }
            } catch (e: Exception) {
                IkariFilesApp.log("FTP", "Data socket error: ${e.message}")
                null
            }
        }

        fun resolvePath(raw: String): File {
            val cleaned = raw.trim().replace('\\', '/')
            val target = if (cleaned.startsWith("/")) {
                File(rootDir, cleaned.removePrefix("/"))
            } else {
                File(currentDir, cleaned)
            }
            val canonical = runCatching { target.canonicalFile }.getOrDefault(rootDir)
            return if (canonical.path.startsWith(rootDir.path)) canonical else rootDir
        }

        fun virtualPath(file: File): String {
            val c = runCatching { file.canonicalPath }.getOrDefault(rootDir.path)
            if (c == rootDir.path) return "/"
            return "/" + c.removePrefix(rootDir.path).trimStart(File.separatorChar).replace(File.separatorChar, '/')
        }

        try {
            send("220 IkariFiles FTP Server Ready")
            while (running.get()) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) continue
                val spaceIdx = line.indexOf(' ')
                val cmd = (if (spaceIdx >= 0) line.substring(0, spaceIdx) else line).uppercase(Locale.US)
                val arg = if (spaceIdx >= 0) line.substring(spaceIdx + 1) else ""

                when (cmd) {
                    "USER" -> {
                        pendingUser = arg
                        if (config.anonymous) {
                            authenticated = true
                            send("230 Anonymous login ok")
                        } else {
                            send("331 Password required for $arg")
                        }
                    }

                    "PASS" -> {
                        if (config.anonymous || (pendingUser == config.username && arg == config.password)) {
                            authenticated = true
                            send("230 User logged in")
                        } else {
                            send("530 Login incorrect")
                        }
                    }

                    "QUIT" -> {
                        send("221 Goodbye")
                        break
                    }

                    "NOOP" -> send("200 OK")
                    "SYST" -> send("215 UNIX Type: L8")
                    "FEAT" -> {
                        send("211-Features:")
                        send(" UTF8")
                        send(" MLSD")
                        send(" MLST type*;size*;modify*;")
                        send(" SIZE")
                        send(" MDTM")
                        send(" PASV")
                        send(" EPSV")
                        send(" REST STREAM")
                        send("211 End")
                    }

                    "OPTS" -> {
                        if (arg.uppercase(Locale.US).startsWith("UTF8")) {
                            send("200 UTF8 set to on")
                        } else {
                            send("200 OK")
                        }
                    }

                    "TYPE" -> send("200 Type set to ${arg.ifBlank { "I" }}")

                    else -> {
                        if (!authenticated) {
                            send("530 Not logged in")
                            continue
                        }
                        when (cmd) {
                            "PWD", "XPWD" -> send("257 \"${virtualPath(currentDir)}\" is current directory")

                            "CWD" -> {
                                val target = resolvePath(arg)
                                if (target.exists() && target.isDirectory) {
                                    currentDir = target
                                    send("250 Directory changed to ${virtualPath(currentDir)}")
                                } else {
                                    send("550 Directory not found")
                                }
                            }

                            "CDUP", "XCUP" -> {
                                val parent = currentDir.parentFile
                                if (parent != null && parent.canonicalPath.startsWith(rootDir.path)) {
                                    currentDir = parent.canonicalFile
                                }
                                send("250 Directory changed to ${virtualPath(currentDir)}")
                            }

                            "PASV" -> {
                                runCatching { passiveSocket?.close() }
                                val ps = ServerSocket(0, 1, InetAddress.getByName("0.0.0.0"))
                                passiveSocket = ps
                                val p = ps.localPort
                                val ipParts = localIp.split(".")
                                val ipCsv = if (ipParts.size == 4) ipParts.joinToString(",") else "127,0,0,1"
                                send("227 Entering Passive Mode ($ipCsv,${p / 256},${p % 256})")
                            }

                            "EPSV" -> {
                                runCatching { passiveSocket?.close() }
                                val ps = ServerSocket(0, 1, InetAddress.getByName("0.0.0.0"))
                                passiveSocket = ps
                                send("229 Entering Extended Passive Mode (|||${ps.localPort}|)")
                            }

                            "PORT" -> {
                                val parts = arg.split(",")
                                if (parts.size == 6) {
                                    val host = parts.subList(0, 4).joinToString(".")
                                    val port = parts[4].toInt() * 256 + parts[5].toInt()
                                    activeAddr = host to port
                                    send("200 PORT command successful")
                                } else {
                                    send("501 Syntax error in parameters")
                                }
                            }

                            "REST" -> {
                                restOffset = arg.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                                send("350 Restarting at $restOffset")
                            }

                            "LIST" -> {
                                val target = if (arg.isBlank() || arg.startsWith("-")) currentDir else resolvePath(arg)
                                send("150 Opening data connection for directory list")
                                val ds = openDataSocket()
                                if (ds == null) {
                                    send("425 Can't open data connection")
                                } else {
                                    ds.use { s ->
                                        val out = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
                                        val files = if (target.isDirectory) target.listFiles()?.toList().orEmpty() else listOf(target)
                                        val listFmt = SimpleDateFormat("MMM dd HH:mm", Locale.US)
                                        files.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })).forEach { f ->
                                            val perms = if (f.isDirectory) "drwxr-xr-x" else "-rw-r--r--"
                                            val size = if (f.isDirectory) 4096L else f.length()
                                            val date = listFmt.format(Date(f.lastModified()))
                                            out.write("$perms 1 user group $size $date ${f.name}\r\n")
                                        }
                                        out.flush()
                                    }
                                    send("226 Transfer complete")
                                }
                            }

                            "MLSD" -> {
                                val target = if (arg.isBlank()) currentDir else resolvePath(arg)
                                send("150 Opening data connection for MLSD")
                                val ds = openDataSocket()
                                if (ds == null) {
                                    send("425 Can't open data connection")
                                } else {
                                    ds.use { s ->
                                        val out = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
                                        val files = target.listFiles()?.toList().orEmpty()
                                        val mlsdFmt = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
                                            timeZone = TimeZone.getTimeZone("UTC")
                                        }
                                        files.forEach { f ->
                                            val type = if (f.isDirectory) "dir" else "file"
                                            val mod = mlsdFmt.format(Date(f.lastModified()))
                                            out.write("type=$type;size=${f.length()};modify=$mod; ${f.name}\r\n")
                                        }
                                        out.flush()
                                    }
                                    send("226 Transfer complete")
                                }
                            }

                            "NLST" -> {
                                val target = if (arg.isBlank()) currentDir else resolvePath(arg)
                                send("150 Opening data connection for NLST")
                                val ds = openDataSocket()
                                if (ds == null) {
                                    send("425 Can't open data connection")
                                } else {
                                    ds.use { s ->
                                        val out = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
                                        target.listFiles()?.forEach { out.write("${it.name}\r\n") }
                                        out.flush()
                                    }
                                    send("226 Transfer complete")
                                }
                            }

                            "SIZE" -> {
                                val f = resolvePath(arg)
                                if (f.exists() && f.isFile) send("213 ${f.length()}") else send("550 File not found")
                            }

                            "MDTM" -> {
                                val f = resolvePath(arg)
                                if (f.exists()) {
                                    val fmt = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
                                        timeZone = TimeZone.getTimeZone("UTC")
                                    }
                                    send("213 ${fmt.format(Date(f.lastModified()))}")
                                } else {
                                    send("550 File not found")
                                }
                            }

                            "RETR" -> {
                                val f = resolvePath(arg)
                                if (!f.exists() || !f.isFile) {
                                    send("550 File not found")
                                } else {
                                    send("150 Opening binary data connection for ${f.name}")
                                    val ds = openDataSocket()
                                    if (ds == null) {
                                        send("425 Can't open data connection")
                                    } else {
                                        ds.use { s ->
                                            FileInputStream(f).use { fis ->
                                                if (restOffset > 0) fis.skip(restOffset)
                                                restOffset = 0L
                                                fis.copyTo(s.getOutputStream(), 65536)
                                            }
                                        }
                                        send("226 Transfer complete")
                                        onEvent("Enviado: ${f.name}")
                                    }
                                }
                            }

                            "STOR", "APPE" -> {
                                if (config.readOnly) {
                                    send("550 Server is read-only")
                                } else {
                                    val f = resolvePath(arg)
                                    f.parentFile?.mkdirs()
                                    send("150 Ready to receive ${f.name}")
                                    val ds = openDataSocket()
                                    if (ds == null) {
                                        send("425 Can't open data connection")
                                    } else {
                                        ds.use { s ->
                                            FileOutputStream(f, cmd == "APPE").use { fos ->
                                                s.getInputStream().copyTo(fos, 65536)
                                            }
                                        }
                                        send("226 Transfer complete")
                                        onEvent("Recebido: ${f.name}")
                                    }
                                }
                            }

                            "DELE" -> {
                                if (config.readOnly) send("550 Read-only") else {
                                    val f = resolvePath(arg)
                                    if (f.exists() && f.isFile && f.delete()) {
                                        send("250 Deleted")
                                    } else {
                                        send("550 Cannot delete")
                                    }
                                }
                            }

                            "MKD", "XMKD" -> {
                                if (config.readOnly) send("550 Read-only") else {
                                    val d = resolvePath(arg)
                                    if (d.mkdirs() || d.isDirectory) {
                                        send("257 \"${virtualPath(d)}\" created")
                                    } else {
                                        send("550 Cannot create directory")
                                    }
                                }
                            }

                            "RMD", "XRMD" -> {
                                if (config.readOnly) send("550 Read-only") else {
                                    val d = resolvePath(arg)
                                    if (d.exists() && d.isDirectory && d.deleteRecursively()) {
                                        send("250 Removed")
                                    } else {
                                        send("550 Cannot remove directory")
                                    }
                                }
                            }

                            "RNFR" -> {
                                val f = resolvePath(arg)
                                if (f.exists()) {
                                    renameFrom = f
                                    send("350 Ready for destination name")
                                } else {
                                    send("550 File not found")
                                }
                            }

                            "RNTO" -> {
                                val src = renameFrom
                                renameFrom = null
                                if (config.readOnly) send("550 Read-only")
                                else if (src != null && src.renameTo(resolvePath(arg))) {
                                    send("250 Rename successful")
                                } else {
                                    send("550 Rename failed")
                                }
                            }

                            else -> send("502 Command not implemented")
                        }
                    }
                }
            }
        } catch (e: Exception) {
            IkariFilesApp.log("FTP", "Client error: ${e.message}")
        } finally {
            runCatching { passiveSocket?.close() }
            runCatching { control.close() }
            val left = clientCount.decrementAndGet().coerceAtLeast(0)
            onClientsChanged(left)
        }
    }
}
