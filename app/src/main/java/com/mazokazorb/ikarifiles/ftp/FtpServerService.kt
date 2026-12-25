package com.mazokazorb.ikarifiles.ftp

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.mazokazorb.ikarifiles.MainActivity
import com.mazokazorb.ikarifiles.R
import com.mazokazorb.ikarifiles.data.PrefsStore
import com.mazokazorb.ikarifiles.model.FtpServerState
import com.mazokazorb.ikarifiles.util.FormatUtils
import com.mazokazorb.ikarifiles.widget.IkariWidgetUpdater
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class FtpServerService : Service() {

    private var ftpServer: FtpServer? = null
    private var discoveryResponder: FtpDiscovery.Responder? = null
    private var httpServer: MediaHttpServer? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopServer()
            stopSelf()
            return START_NOT_STICKY
        }
        startServer()
        return START_STICKY
    }

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        runCatching {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (wm != null && wifiLock == null) {
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm.createWifiLock(mode, "IkariFiles:FtpWifiLock").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        }
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm != null && wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "IkariFiles:FtpWakeLock").apply {
                    setReferenceCounted(false)
                    acquire(4 * 60 * 60 * 1000L) // up to 4 hours safety timeout
                }
            }
        }
    }

    private fun releaseLocks() {
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wifiLock = null
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
    }

    private fun startServer() {
        createChannel()
        val prefs = PrefsStore(this)
        val cfg = prefs.ftpConfig
        val ip = FormatUtils.getLocalIpAddress(this)
        val url = if (cfg.anonymous) "ftp://$ip:${cfg.port}" else "ftp://${cfg.username}:${cfg.password}@$ip:${cfg.port}"

        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(url), fgType)
        acquireLocks()

        runCatching {
            ftpServer?.stop()
            val server = FtpServer(
                config = cfg,
                localIp = ip,
                onClientsChanged = { count ->
                    _state.value = _state.value.copy(connectedClients = count)
                },
                onEvent = { ev ->
                    _state.value = _state.value.copy(lastEvent = ev)
                }
            )
            server.start()
            ftpServer = server
            val httpPort = MediaHttpServer.httpPortFor(cfg.port)
            httpServer?.stop()
            httpServer = runCatching {
                MediaHttpServer(cfg.rootPath, httpPort).also { it.start() }
            }.getOrNull()
            discoveryResponder?.stop()
            discoveryResponder = FtpDiscovery.Responder(
                ipProvider = { _state.value.ipAddress.ifBlank { ip } },
                portProvider = { cfg.port },
                anonymousProvider = { cfg.anonymous },
                httpPortProvider = { httpServer?.port ?: httpPort }
            ).also { it.start() }
            _state.value = FtpServerState(
                running = true,
                ipAddress = ip,
                port = cfg.port,
                username = cfg.username,
                password = cfg.password,
                anonymous = cfg.anonymous,
                connectedClients = 0,
                lastEvent = "Ativo em $ip:${cfg.port}"
            )
            IkariWidgetUpdater.updateFtpWidgets(this, runningOverride = true)
        }.onFailure { err ->
            releaseLocks()
            _state.value = FtpServerState(running = false, error = err.localizedMessage ?: "Erro ao iniciar FTP")
            IkariWidgetUpdater.updateFtpWidgets(this, runningOverride = false)
            stopSelf()
        }
    }

    private fun stopServer() {
        releaseLocks()
        discoveryResponder?.stop()
        discoveryResponder = null
        httpServer?.stop()
        httpServer = null
        ftpServer?.stop()
        ftpServer = null
        _state.value = FtpServerState(running = false)
        IkariWidgetUpdater.updateFtpWidgets(this, runningOverride = false)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep FTP Host alive even if the user swipes the app away from Recents
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        stopServer()
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.ftp_notif_channel),
                NotificationManager.IMPORTANCE_LOW
            )
            mgr.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(url: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, FtpServerService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle("IkariFiles FTP")
            .setContentText(getString(R.string.ftp_notif_running, url))
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.ftp_notif_stop), stopIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "ikarifiles_ftp"
        private const val NOTIF_ID = 2121
        const val ACTION_START = "com.mazokazorb.ikarifiles.FTP_START"
        const val ACTION_STOP = "com.mazokazorb.ikarifiles.FTP_STOP"

        private val _state = MutableStateFlow(FtpServerState())
        val state: StateFlow<FtpServerState> = _state.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, FtpServerService::class.java).apply { action = ACTION_START }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(Intent(context, FtpServerService::class.java).apply { action = ACTION_STOP })
        }
    }
}
