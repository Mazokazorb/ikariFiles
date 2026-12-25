package com.mazokazorb.ikarifiles.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.mazokazorb.ikarifiles.MainActivity
import com.mazokazorb.ikarifiles.model.FileCategory
import com.mazokazorb.ikarifiles.model.classifyExtension
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File

data class TrackMeta(
    val file: File,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val coverPath: String? = null
)

data class MusicState(
    val playlist: List<TrackMeta> = emptyList(),
    val currentIndex: Int = 0,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val speed: Float = 1f,
    val sleepEndEpochMs: Long = 0L,
    val artworkBytes: ByteArray? = null
) {
    val currentTrack: TrackMeta? get() = playlist.getOrNull(currentIndex)
}

object MusicEngine {
    private val _state = MutableStateFlow(MusicState())
    val state: StateFlow<MusicState> = _state.asStateFlow()

    var player: ExoPlayer? = null
        private set

    private var metaFile: File? = null
    private var appContext: Context? = null
    private var lastQueueSaveMs: Long = 0L
    private val ioExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()

    fun ensurePlayer(context: Context): ExoPlayer {
        appContext = context.applicationContext
        if (metaFile == null) metaFile = File(context.filesDir, "track_meta_overrides.json")
        player?.let { return it }
        val p = ExoPlayer.Builder(context.applicationContext).build().apply {
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _state.value = _state.value.copy(isPlaying = isPlaying)
                    MusicPlaybackService.refreshNotification(context)
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    _state.value = _state.value.copy(
                        currentIndex = currentMediaItemIndex.coerceAtLeast(0),
                        durationMs = duration.coerceAtLeast(0L),
                        artworkBytes = mediaMetadata.artworkData
                    )
                    MusicPlaybackService.refreshNotification(context)
                }

                override fun onMediaMetadataChanged(metadata: androidx.media3.common.MediaMetadata) {
                    val art = metadata.artworkData
                    val cur = _state.value
                    val metaTitle = metadata.title?.toString()?.takeIf { it.isNotBlank() }
                    val metaArtist = metadata.artist?.toString()?.takeIf { it.isNotBlank() }
                    val updatedList = if ((metaTitle != null || metaArtist != null) && cur.currentIndex in cur.playlist.indices) {
                        val oldItem = cur.playlist[cur.currentIndex]
                        val isStream = oldItem.file.path.startsWith("http://") || oldItem.file.path.startsWith("https://")
                        if (isStream) {
                            cur.playlist.toMutableList().apply {
                                this[cur.currentIndex] = oldItem.copy(
                                    title = metaTitle ?: oldItem.title,
                                    artist = metaArtist ?: oldItem.artist
                                )
                            }
                        } else cur.playlist
                    } else cur.playlist
                    _state.value = cur.copy(
                        playlist = updatedList,
                        artworkBytes = art ?: cur.artworkBytes
                    )
                }

            })
        }
        player = p
        return p
    }

    fun loadOverrides(): MutableMap<String, List<String>> {
        val f = metaFile ?: return mutableMapOf()
        if (!f.exists()) return mutableMapOf()
        return runCatching {
            val root = JSONObject(f.readText())
            val out = mutableMapOf<String, List<String>>()
            root.keys().forEach { k ->
                val o = root.getJSONObject(k)
                out[k] = listOf(o.optString("t"), o.optString("a"), o.optString("al"), o.optString("cov"))
            }
            out
        }.getOrDefault(mutableMapOf())
    }

    fun saveTrackOverride(context: Context, path: String, title: String, artist: String, album: String, coverPath: String? = null) {
        if (metaFile == null) metaFile = File(context.filesDir, "track_meta_overrides.json")
        val f = metaFile ?: File(context.filesDir, "track_meta_overrides.json").also { metaFile = it }
        val root = if (f.exists()) runCatching { JSONObject(f.readText()) }.getOrDefault(JSONObject()) else JSONObject()
        root.put(path, JSONObject().apply {
            put("t", title)
            put("a", artist)
            put("al", album)
            if (coverPath != null) put("cov", coverPath)
        })
        runCatching { f.writeText(root.toString()) }
        _state.value = _state.value.copy(
            playlist = _state.value.playlist.map { tm ->
                if (tm.file.absolutePath == path) tm.copy(title = title, artist = artist, album = album, coverPath = coverPath ?: tm.coverPath) else tm
            }
        )
        MusicPlaybackService.refreshNotification(context)
    }

    fun playFromPath(context: Context, path: String) {
        val target = File(path)
        val folder = if (target.isDirectory) target else (target.parentFile ?: target)
        val files = folder.listFiles()
            ?.filter { it.isFile && classifyExtension(it.extension) == FileCategory.AUDIO }
            ?.sortedBy { it.name.lowercase() }
            .orEmpty()
        if (files.isEmpty()) return

        val overrides = loadOverrides()
        val tracks = files.map { f ->
            val ov = overrides[f.absolutePath]
            val mmr = MediaMetadataRetriever()
            var t = f.nameWithoutExtension
            var a = "Artista desconhecido"
            var al = folder.name
            var d = 0L
            runCatching {
                mmr.setDataSource(f.absolutePath)
                t = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: t
                a = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: a
                al = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: al
                d = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            }
            runCatching { mmr.release() }
            var cov: String? = null
            if (ov != null) {
                if (ov.getOrNull(0)?.isNotBlank() == true) t = ov[0]
                if (ov.getOrNull(1)?.isNotBlank() == true) a = ov[1]
                if (ov.getOrNull(2)?.isNotBlank() == true) al = ov[2]
                if (ov.getOrNull(3)?.isNotBlank() == true) cov = ov[3]
            }
            TrackMeta(f, t, a, al, d, cov)
        }

        val startIdx = if (target.isFile) tracks.indexOfFirst { it.file.absolutePath == target.absolutePath }.coerceAtLeast(0) else 0
        val p = ensurePlayer(context)
        p.setMediaItems(tracks.map { MediaItem.fromUri(Uri.fromFile(it.file)) }, startIdx, 0L)
        p.prepare()
        p.playWhenReady = true
        _state.value = _state.value.copy(
            playlist = tracks,
            currentIndex = startIdx,
            isPlaying = true,
            durationMs = tracks[startIdx].durationMs
        )
        MusicPlaybackService.start(context)
    }

    fun playStreamUrl(context: Context, url: String) {
        val rawPath = runCatching { Uri.parse(url).getQueryParameter("path") }.getOrNull()
            ?: url.substringBefore('?')
        val fileName = rawPath.substringAfterLast('/').ifBlank { "Stream" }
        val displayTitle = fileName.substringBeforeLast('.').ifBlank { fileName }
        val track = TrackMeta(
            File(url),
            displayTitle,
            "FTP Stream",
            "Rede Local",
            0L,
            null
        )
        val p = ensurePlayer(context)
        p.setMediaItem(MediaItem.fromUri(Uri.parse(url)))
        p.prepare()
        p.playWhenReady = true
        _state.value = _state.value.copy(
            playlist = listOf(track),
            currentIndex = 0,
            isPlaying = true,
            positionMs = 0L,
            durationMs = 0L
        )
        MusicPlaybackService.start(context)
    }

    fun togglePlayPause(context: Context) {
        val p = ensurePlayer(context)
        if (p.isPlaying) p.pause() else p.play()
    }

    fun next(context: Context) {
        val p = ensurePlayer(context)
        if (p.hasNextMediaItem()) p.seekToNextMediaItem()
    }

    fun prev(context: Context) {
        val p = ensurePlayer(context)
        if (p.hasPreviousMediaItem()) p.seekToPreviousMediaItem() else p.seekTo(0L)
    }

    fun seekTo(context: Context, ms: Long) {
        ensurePlayer(context).seekTo(ms.coerceAtLeast(0L))
    }

    fun moveQueueItem(context: Context, fromIndex: Int, toIndex: Int) {
        val current = _state.value
        val list = current.playlist
        if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return

        val mutable = list.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)

        val newCurrentIndex = QueueMath.indexAfterMove(current.currentIndex, fromIndex, toIndex)
        player?.moveMediaItem(fromIndex, toIndex)
        _state.value = current.copy(
            playlist = mutable,
            currentIndex = newCurrentIndex
        )
        saveQueueState(context)
        MusicPlaybackService.refreshNotification(context)
    }

    fun removeQueueItem(context: Context, index: Int) {
        val current = _state.value
        val list = current.playlist
        if (index !in list.indices) return
        val mutable = list.toMutableList()
        mutable.removeAt(index)
        if (mutable.isEmpty()) {
            clearQueue(context)
            return
        }
        val newCurrentIndex = QueueMath.indexAfterRemove(current.currentIndex, index, mutable.size)
        player?.removeMediaItem(index)
        _state.value = current.copy(
            playlist = mutable,
            currentIndex = newCurrentIndex,
            durationMs = if (index == current.currentIndex) mutable[newCurrentIndex].durationMs else current.durationMs
        )
        saveQueueState(context)
        MusicPlaybackService.refreshNotification(context)
    }

    fun clearQueue(context: Context) {
        player?.stop()
        player?.clearMediaItems()
        _state.value = MusicState()
        runCatching { File(context.filesDir, "last_queue.json").delete() }
        context.stopService(Intent(context, MusicPlaybackService::class.java))
    }

    fun startSleepTimer(minutes: Int) {
        val endMs = if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else 0L
        _state.value = _state.value.copy(sleepEndEpochMs = endMs)
    }

    fun cancelSleepTimer() {
        _state.value = _state.value.copy(sleepEndEpochMs = 0L)
    }

    fun saveQueueState(context: Context) {
        val st = _state.value
        if (st.playlist.isEmpty()) return
        val snapshotPaths = st.playlist.map { it.file.absolutePath }
        val snapshotIdx = st.currentIndex
        val snapshotPos = st.positionMs
        val targetFile = File(context.filesDir, "last_queue.json")
        ioExecutor.execute {
            runCatching {
                val arr = org.json.JSONArray()
                snapshotPaths.forEach { arr.put(it) }
                val obj = JSONObject().apply {
                    put("paths", arr)
                    put("index", snapshotIdx)
                    put("posMs", snapshotPos)
                }
                targetFile.writeText(obj.toString())
            }
        }
    }

    private fun buildTrackMeta(file: File, overrides: Map<String, List<String>>): TrackMeta {
        val ov = overrides[file.absolutePath]
        val mmr = MediaMetadataRetriever()
        var t = file.nameWithoutExtension
        var a = "Artista desconhecido"
        var al = file.parentFile?.name ?: ""
        var d = 0L
        runCatching {
            mmr.setDataSource(file.absolutePath)
            t = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: t
            a = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: a
            al = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: al
            d = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        }
        runCatching { mmr.release() }
        var cov: String? = null
        if (ov != null) {
            if (ov.getOrNull(0)?.isNotBlank() == true) t = ov[0]
            if (ov.getOrNull(1)?.isNotBlank() == true) a = ov[1]
            if (ov.getOrNull(2)?.isNotBlank() == true) al = ov[2]
            if (ov.getOrNull(3)?.isNotBlank() == true) cov = ov[3]
        }
        return TrackMeta(file, t, a, al, d, cov)
    }

    fun restoreQueueState(context: Context): Boolean {
        if (_state.value.playlist.isNotEmpty()) return true
        val f = File(context.filesDir, "last_queue.json")
        if (!f.exists()) return false
        return runCatching {
            val obj = JSONObject(f.readText())
            val arr = obj.getJSONArray("paths")
            val files = (0 until arr.length()).map { File(arr.getString(it)) }.filter { it.exists() }
            if (files.isEmpty()) return false
            val overrides = loadOverrides()
            val tracks = files.map { buildTrackMeta(it, overrides) }
            val startIdx = obj.optInt("index", 0).coerceIn(0, tracks.lastIndex)
            val startPos = obj.optLong("posMs", 0L).coerceAtLeast(0L)
            val p = ensurePlayer(context)
            p.setMediaItems(tracks.map { MediaItem.fromUri(Uri.fromFile(it.file)) }, startIdx, startPos)
            p.prepare()
            p.playWhenReady = false
            _state.value = _state.value.copy(
                playlist = tracks,
                currentIndex = startIdx,
                positionMs = startPos,
                durationMs = tracks[startIdx].durationMs,
                isPlaying = false
            )
            true
        }.getOrDefault(false)
    }

    private fun playlistsDir(context: Context): File =
        File(context.filesDir, "playlists").apply { mkdirs() }

    fun listPlaylists(context: Context): List<String> =
        playlistsDir(context).listFiles()
            ?.filter { it.isFile && it.extension.equals("m3u", ignoreCase = true) }
            ?.map { it.nameWithoutExtension }
            ?.sortedBy { it.lowercase() }
            .orEmpty()

    fun savePlaylist(context: Context, name: String): Boolean {
        val safe = name.trim().replace(Regex("[^a-zA-Z0-9._ -]"), "_")
        if (safe.isBlank() || _state.value.playlist.isEmpty()) return false
        val sb = StringBuilder("#EXTM3U\n")
        _state.value.playlist.forEach { t ->
            sb.append("#EXTINF:").append((t.durationMs / 1000L).coerceAtLeast(0L)).append(",").append(t.title).append("\n")
            sb.append(t.file.absolutePath).append("\n")
        }
        return runCatching {
            File(playlistsDir(context), "$safe.m3u").writeText(sb.toString(), Charsets.UTF_8)
            true
        }.getOrDefault(false)
    }

    fun loadPlaylist(context: Context, name: String): Boolean {
        val f = File(playlistsDir(context), "$name.m3u")
        if (!f.exists()) return false
        val files = f.readLines(Charsets.UTF_8)
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { File(it) }
            .filter { it.exists() }
        if (files.isEmpty()) return false
        val overrides = loadOverrides()
        val tracks = files.map { buildTrackMeta(it, overrides) }
        val p = ensurePlayer(context)
        p.setMediaItems(tracks.map { MediaItem.fromUri(Uri.fromFile(it.file)) }, 0, 0L)
        p.prepare()
        p.playWhenReady = true
        _state.value = _state.value.copy(
            playlist = tracks,
            currentIndex = 0,
            positionMs = 0L,
            durationMs = tracks[0].durationMs,
            isPlaying = true
        )
        saveQueueState(context)
        MusicPlaybackService.start(context)
        return true
    }

    fun deletePlaylist(context: Context, name: String): Boolean =
        runCatching { File(playlistsDir(context), "$name.m3u").delete() }.getOrDefault(false)

    fun setShuffle(context: Context, enabled: Boolean) {
        ensurePlayer(context).shuffleModeEnabled = enabled
        _state.value = _state.value.copy(shuffle = enabled)
    }

    fun cycleRepeat(context: Context) {
        val next = when (_state.value.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        ensurePlayer(context).repeatMode = next
        _state.value = _state.value.copy(repeatMode = next)
    }

    fun setSpeed(context: Context, speed: Float) {
        ensurePlayer(context).setPlaybackSpeed(speed)
        _state.value = _state.value.copy(speed = speed)
    }

    fun syncPosition() {
        val p = player ?: return
        val st = _state.value
        var endMs = st.sleepEndEpochMs
        if (endMs > 0L && System.currentTimeMillis() >= endMs) {
            p.pause()
            endMs = 0L
        }
        _state.value = st.copy(
            positionMs = p.currentPosition.coerceAtLeast(0L),
            durationMs = p.duration.coerceAtLeast(0L),
            isPlaying = p.isPlaying,
            sleepEndEpochMs = endMs
        )
        appContext?.let { ctx ->
            val now = System.currentTimeMillis()
            if (st.playlist.isNotEmpty() && now - lastQueueSaveMs >= 10_000L) {
                lastQueueSaveMs = now
                saveQueueState(ctx)
            }
        }
    }

    fun stopAll(context: Context) {
        player?.pause()
        player?.stop()
        _state.value = MusicState()
        context.stopService(Intent(context, MusicPlaybackService::class.java))
    }
}

class MusicPlaybackService : Service() {
    companion object {
        const val CHANNEL_ID = "ikarifiles_music"
        const val NOTIF_ID = 2042
        const val ACTION_TOGGLE = "com.mazokazorb.ikarifiles.MUSIC_TOGGLE"
        const val ACTION_NEXT = "com.mazokazorb.ikarifiles.MUSIC_NEXT"
        const val ACTION_PREV = "com.mazokazorb.ikarifiles.MUSIC_PREV"
        const val ACTION_STOP = "com.mazokazorb.ikarifiles.MUSIC_STOP"

        fun start(context: Context) {
            val intent = Intent(context, MusicPlaybackService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching { context.startForegroundService(intent) }
            } else {
                runCatching { context.startService(intent) }
            }
        }

        fun refreshNotification(context: Context) {
            com.mazokazorb.ikarifiles.widget.IkariWidgetUpdater.updateMusicWidgets(context)
            if (MusicEngine.state.value.currentTrack == null) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID, buildNotification(context))
        }

        private fun buildNotification(context: Context): Notification {
            ensureChannel(context)
            val st = MusicEngine.state.value
            val track = st.currentTrack
            val openApp = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            fun svcIntent(action: String, code: Int): PendingIntent = PendingIntent.getService(
                context, code, Intent(context, MusicPlaybackService::class.java).apply { this.action = action },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(track?.title ?: "IkariFiles Músicas")
                .setContentText(track?.artist ?: "")
                .setContentIntent(openApp)
                .setOngoing(st.isPlaying)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOnlyAlertOnce(true)
                .addAction(android.R.drawable.ic_media_previous, "Anterior", svcIntent(ACTION_PREV, 1))
                .addAction(
                    if (st.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                    if (st.isPlaying) "Pausar" else "Tocar",
                    svcIntent(ACTION_TOGGLE, 2)
                )
                .addAction(android.R.drawable.ic_media_next, "Próxima", svcIntent(ACTION_NEXT, 3))
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Fechar", svcIntent(ACTION_STOP, 4))
                .build()
        }

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    nm.createNotificationChannel(
                        NotificationChannel(CHANNEL_ID, "Músicas em segundo plano", NotificationManager.IMPORTANCE_LOW)
                    )
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> MusicEngine.togglePlayPause(this)
            ACTION_NEXT -> MusicEngine.next(this)
            ACTION_PREV -> MusicEngine.prev(this)
            ACTION_STOP -> {
                MusicEngine.stopAll(this)
                stopSelf()
                return START_NOT_STICKY
            }
        }
        startForeground(NOTIF_ID, buildNotification(this))
        return START_STICKY
    }
}
