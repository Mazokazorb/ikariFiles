package com.mazokazorb.ikarifiles.ftp

import com.mazokazorb.ikarifiles.data.PrefsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.mazokazorb.ikarifiles.model.FtpRemoteEntry

data class FtpTransferEntry(
    val timestamp: String,
    val direction: String, // "UP" or "DOWN"
    val fileName: String,
    val destPath: String,
    val bytes: Long,
    val ok: Boolean
)

data class FtpQueueSnapshot(
    val active: Boolean = false,
    val fileName: String = "",
    val doneBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val avgSpeedBps: Long = 0L,
    val etaSeconds: Long = -1L,
    val paused: Boolean = false
)

/**
 * Tracks active FTP transfer queue metrics, recent persistent history,
 * and optional bandwidth throttling helper.
 */
object FtpTransferLog {
    private val _queue = MutableStateFlow(FtpQueueSnapshot())
    val queue: StateFlow<FtpQueueSnapshot> = _queue.asStateFlow()

    @Volatile
    var pauseRequested: Boolean = false

    fun updateQueue(snapshot: FtpQueueSnapshot) {
        _queue.value = snapshot
    }

    fun clearQueue() {
        pauseRequested = false
        _queue.value = FtpQueueSnapshot()
    }

    fun record(
        prefs: PrefsStore,
        direction: String,
        fileName: String,
        destPath: String,
        bytes: Long,
        ok: Boolean
    ) {
        val sdf = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
        val entry = FtpTransferEntry(
            timestamp = sdf.format(Date()),
            direction = direction,
            fileName = fileName,
            destPath = destPath,
            bytes = bytes,
            ok = ok
        )
        val current = load(prefs).toMutableList()
        current.add(0, entry)
        save(prefs, current.take(40))
    }

    fun load(prefs: PrefsStore): List<FtpTransferEntry> {
        val raw = prefs.ftpTransferLogJson
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                FtpTransferEntry(
                    timestamp = o.optString("ts", ""),
                    direction = o.optString("dir", "DOWN"),
                    fileName = o.optString("name", ""),
                    destPath = o.optString("dest", ""),
                    bytes = o.optLong("bytes", 0L),
                    ok = o.optBoolean("ok", true)
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun save(prefs: PrefsStore, entries: List<FtpTransferEntry>) {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(JSONObject().apply {
                put("ts", e.timestamp)
                put("dir", e.direction)
                put("name", e.fileName)
                put("dest", e.destPath)
                put("bytes", e.bytes)
                put("ok", e.ok)
            })
        }
        prefs.ftpTransferLogJson = arr.toString()
    }

    /** Computes local files that are missing or newer/different size compared to remote list. */
    fun diffLocalToRemote(localDir: File, remoteFiles: List<FtpRemoteEntry>): List<File> {
        val remoteByName = remoteFiles.filterNot { it.isDirectory }.associateBy { it.name }
        val locals = localDir.listFiles()?.filter { it.isFile } ?: return emptyList()
        return locals.filter { lf ->
            val rf = remoteByName[lf.name]
            rf == null || rf.sizeBytes != lf.length()
        }
    }

    /** Simple bandwidth limiter sleep calculation for optional FTP speed cap. */
    fun throttleIfNeeded(bytesSentThisChunk: Int, startMs: Long, totalSent: Long, limitKbps: Int) {
        if (limitKbps <= 0 || bytesSentThisChunk <= 0) return
        val maxBytesPerSec = limitKbps * 1024L
        val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        val expectedMs = (totalSent * 1000L) / maxBytesPerSec.coerceAtLeast(1L)
        val sleepMs = expectedMs - elapsedMs
        if (sleepMs > 0L) {
            runCatching { Thread.sleep(sleepMs.coerceAtMost(500L)) }
        }
    }
}
