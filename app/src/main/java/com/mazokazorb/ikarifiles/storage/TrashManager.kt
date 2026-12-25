package com.mazokazorb.ikarifiles.storage

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class TrashEntry(
    val id: String,
    val originalPath: String,
    val originalName: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val deletedAtMs: Long,
    val storedPath: String
)

object TrashManager {
    private fun trashDir(context: Context): File =
        File(context.filesDir, "trash").apply { mkdirs() }

    private fun manifestFile(context: Context): File =
        File(trashDir(context), "manifest.json")

    fun listTrash(context: Context): List<TrashEntry> {
        val mf = manifestFile(context)
        if (!mf.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(mf.readText())
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                val stored = File(o.getString("storedPath"))
                if (!stored.exists()) return@mapNotNull null
                TrashEntry(
                    id = o.getString("id"),
                    originalPath = o.getString("originalPath"),
                    originalName = o.getString("originalName"),
                    isDirectory = o.optBoolean("isDirectory", false),
                    sizeBytes = o.optLong("sizeBytes", 0L),
                    deletedAtMs = o.optLong("deletedAtMs", 0L),
                    storedPath = stored.absolutePath
                )
            }.sortedByDescending { it.deletedAtMs }
        }.getOrDefault(emptyList())
    }

    private fun saveManifest(context: Context, entries: List<TrashEntry>) {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(JSONObject().apply {
                put("id", e.id)
                put("originalPath", e.originalPath)
                put("originalName", e.originalName)
                put("isDirectory", e.isDirectory)
                put("sizeBytes", e.sizeBytes)
                put("deletedAtMs", e.deletedAtMs)
                put("storedPath", e.storedPath)
            })
        }
        manifestFile(context).writeText(arr.toString())
    }

    fun moveToTrash(context: Context, file: File): Boolean {
        if (!file.exists()) return false
        val id = UUID.randomUUID().toString()
        val target = File(trashDir(context), "${id}_${file.name}")
        val size = if (file.isDirectory) StorageTools.calculateFolderSize(file, 6) else file.length()
        val moved = runCatching {
            if (file.renameTo(target)) true
            else {
                file.copyRecursively(target, overwrite = true)
                runCatching { file.deleteRecursively() }.getOrDefault(false)
            }
        }.getOrDefault(false)
        if (!moved) return false
        val list = listTrash(context).toMutableList()
        list.add(
            0,
            TrashEntry(
                id = id,
                originalPath = file.absolutePath,
                originalName = file.name,
                isDirectory = file.isDirectory,
                sizeBytes = size,
                deletedAtMs = System.currentTimeMillis(),
                storedPath = target.absolutePath
            )
        )
        saveManifest(context, list)
        return true
    }

    fun restore(context: Context, entry: TrashEntry): Boolean {
        val stored = File(entry.storedPath)
        if (!stored.exists()) return false
        val dest = File(entry.originalPath)
        dest.parentFile?.mkdirs()
        val finalDest = if (dest.exists()) {
            val base = dest.nameWithoutExtension
            val ext = if (dest.extension.isNotBlank()) ".${dest.extension}" else ""
            File(dest.parentFile, "${base}_restaurado_${System.currentTimeMillis() % 10000}$ext")
        } else dest
        val ok = runCatching {
            if (stored.renameTo(finalDest)) true
            else {
                stored.copyRecursively(finalDest, overwrite = true)
                runCatching { stored.deleteRecursively() }.getOrDefault(false)
            }
        }.getOrDefault(false)
        if (ok) saveManifest(context, listTrash(context).filterNot { it.id == entry.id })
        return ok
    }

    fun deletePermanently(context: Context, entry: TrashEntry): Boolean {
        val ok = runCatching { File(entry.storedPath).deleteRecursively() }.getOrDefault(false)
        saveManifest(context, listTrash(context).filterNot { it.id == entry.id })
        return ok
    }

    fun emptyTrash(context: Context): Int {
        val all = listTrash(context)
        var count = 0
        all.forEach {
            if (runCatching { File(it.storedPath).deleteRecursively() }.getOrDefault(false)) count++
        }
        saveManifest(context, emptyList())
        return count
    }
}
