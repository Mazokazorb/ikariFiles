package com.mazokazorb.ikarifiles.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Environment
import android.os.StatFs
import android.widget.RemoteViews
import com.mazokazorb.ikarifiles.MainActivity
import com.mazokazorb.ikarifiles.R
import com.mazokazorb.ikarifiles.audio.MusicEngine
import com.mazokazorb.ikarifiles.audio.MusicPlaybackService
import com.mazokazorb.ikarifiles.ftp.FtpServerService
import com.mazokazorb.ikarifiles.util.FormatUtils

object IkariWidgetUpdater {
    const val ACTION_TOGGLE_FTP = "com.mazokazorb.ikarifiles.widget.TOGGLE_FTP"
    const val EXTRA_OPEN_ROUTE = "open_route"

    fun updateAll(context: Context) {
        updateFtpWidgets(context)
        updateStorageWidgets(context)
        updateMusicWidgets(context)
    }

    fun updateFtpWidgets(context: Context, runningOverride: Boolean? = null) {
        val mgr = AppWidgetManager.getInstance(context)
        val running = runningOverride ?: FtpServerService.state.value.running
        val ip = FtpServerService.state.value.ipAddress.ifBlank { FormatUtils.getLocalIpAddress(context) }
        val port = FtpServerService.state.value.port

        val toggleIds = mgr.getAppWidgetIds(ComponentName(context, FtpToggleWidgetProvider::class.java))
        toggleIds.forEach { id ->
            val views = RemoteViews(context.packageName, R.layout.widget_ftp_toggle)
            views.setImageViewResource(
                R.id.widget_ftp_led,
                if (running) R.drawable.widget_led_on else R.drawable.widget_led_off
            )
            views.setInt(
                R.id.widget_ftp_icon,
                "setColorFilter",
                if (running) Color.parseColor("#FF22E58B") else Color.parseColor("#FFB0BEC5")
            )
            views.setTextViewText(R.id.widget_ftp_label, if (running) "FTP ON" else "FTP OFF")
            views.setTextColor(
                R.id.widget_ftp_label,
                if (running) Color.parseColor("#FF22E58B") else Color.parseColor("#FFCFD8DC")
            )
            views.setOnClickPendingIntent(R.id.widget_ftp_toggle_root, toggleFtpPendingIntent(context, 1001))
            mgr.updateAppWidget(id, views)
        }

        val statusIds = mgr.getAppWidgetIds(ComponentName(context, FtpStatusWidgetProvider::class.java))
        statusIds.forEach { id ->
            val views = RemoteViews(context.packageName, R.layout.widget_ftp_status)
            views.setImageViewResource(
                R.id.widget_status_led,
                if (running) R.drawable.widget_led_on else R.drawable.widget_led_off
            )
            views.setInt(
                R.id.widget_status_icon,
                "setColorFilter",
                if (running) Color.parseColor("#FF22E58B") else Color.parseColor("#FFB0BEC5")
            )
            views.setInt(
                R.id.widget_status_toggle_btn,
                "setBackgroundResource",
                if (running) R.drawable.widget_pill_on else R.drawable.widget_pill_btn
            )
            views.setTextViewText(
                R.id.widget_status_title,
                if (running) "FTP Host • Ativo" else "FTP Host • Desligado"
            )
            views.setTextColor(
                R.id.widget_status_title,
                if (running) Color.parseColor("#FF22E58B") else Color.WHITE
            )
            views.setTextViewText(
                R.id.widget_status_url,
                if (running) "ftp://$ip:$port" else "Toque no ícone para ligar"
            )
            views.setTextColor(
                R.id.widget_status_url,
                if (running) Color.parseColor("#FFE0F2F1") else Color.parseColor("#FF90A4AE")
            )
            views.setOnClickPendingIntent(R.id.widget_status_toggle_btn, toggleFtpPendingIntent(context, 1002))
            views.setOnClickPendingIntent(R.id.widget_status_info_area, openRoutePendingIntent(context, "ftp_host", 1003))
            views.setOnClickPendingIntent(R.id.widget_status_qr_btn, openRoutePendingIntent(context, "ftp_host", 1004))
            mgr.updateAppWidget(id, views)
        }
    }

    fun updateStorageWidgets(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        val ids = mgr.getAppWidgetIds(ComponentName(context, StorageShortcutsWidgetProvider::class.java))
        if (ids.isEmpty()) return

        val (usedPct, freeText) = runCatching {
            val stat = StatFs(Environment.getExternalStorageDirectory().absolutePath)
            val total = stat.totalBytes.coerceAtLeast(1L)
            val avail = stat.availableBytes.coerceAtLeast(0L)
            val used = (total - avail).coerceAtLeast(0L)
            val pct = ((used * 100L) / total).toInt().coerceIn(0, 100)
            pct to "${FormatUtils.formatBytes(avail)} livre"
        }.getOrDefault(0 to "— livre")

        ids.forEach { id ->
            val views = RemoteViews(context.packageName, R.layout.widget_storage_shortcuts)
            views.setTextViewText(R.id.widget_storage_free, freeText)
            views.setProgressBar(R.id.widget_storage_progress, 100, usedPct, false)
            views.setOnClickPendingIntent(R.id.widget_btn_files, openRoutePendingIntent(context, "explorer", 2001))
            views.setOnClickPendingIntent(R.id.widget_btn_cache, openRoutePendingIntent(context, "cache_cleaner", 2002))
            views.setOnClickPendingIntent(R.id.widget_btn_ftp_host, openRoutePendingIntent(context, "ftp_host", 2003))
            mgr.updateAppWidget(id, views)
        }
    }

    fun updateMusicWidgets(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        val ids = mgr.getAppWidgetIds(ComponentName(context, MusicMiniWidgetProvider::class.java))
        if (ids.isEmpty()) return

        val st = MusicEngine.state.value
        val track = st.currentTrack
        val title = track?.title ?: "IkariFiles Música"
        val artist = track?.artist ?: "Toque para abrir o player"
        val playIcon = if (st.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play

        ids.forEach { id ->
            val views = RemoteViews(context.packageName, R.layout.widget_music_mini)
            views.setTextViewText(R.id.widget_music_title, title)
            views.setTextViewText(R.id.widget_music_artist, artist)
            views.setImageViewResource(R.id.widget_music_play, playIcon)
            views.setOnClickPendingIntent(R.id.widget_music_info, openRoutePendingIntent(context, "music", 3001))
            views.setOnClickPendingIntent(R.id.widget_music_prev, musicActionIntent(context, MusicPlaybackService.ACTION_PREV, 3002))
            views.setOnClickPendingIntent(R.id.widget_music_play, musicActionIntent(context, MusicPlaybackService.ACTION_TOGGLE, 3003))
            views.setOnClickPendingIntent(R.id.widget_music_next, musicActionIntent(context, MusicPlaybackService.ACTION_NEXT, 3004))
            mgr.updateAppWidget(id, views)
        }
    }

    private fun toggleFtpPendingIntent(context: Context, reqCode: Int): PendingIntent {
        val intent = Intent(context, FtpToggleWidgetProvider::class.java).apply {
            action = ACTION_TOGGLE_FTP
        }
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun openRoutePendingIntent(context: Context, routeKey: String, reqCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_ROUTE, routeKey)
        }
        return PendingIntent.getActivity(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun musicActionIntent(context: Context, action: String, reqCode: Int): PendingIntent {
        val intent = Intent(context, MusicPlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

class FtpToggleWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        IkariWidgetUpdater.updateFtpWidgets(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == IkariWidgetUpdater.ACTION_TOGGLE_FTP) {
            val wasRunning = FtpServerService.state.value.running
            val targetRunning = !wasRunning
            IkariWidgetUpdater.updateFtpWidgets(context, runningOverride = targetRunning)
            if (wasRunning) {
                FtpServerService.stop(context)
            } else {
                FtpServerService.start(context)
            }
        }
    }
}

class FtpStatusWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        IkariWidgetUpdater.updateFtpWidgets(context)
    }
}

class StorageShortcutsWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        IkariWidgetUpdater.updateStorageWidgets(context)
    }
}

class MusicMiniWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        IkariWidgetUpdater.updateMusicWidgets(context)
    }
}
