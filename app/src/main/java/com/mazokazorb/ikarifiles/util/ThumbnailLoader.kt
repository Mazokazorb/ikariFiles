package com.mazokazorb.ikarifiles.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.LruCache
import androidx.core.graphics.drawable.toBitmap
import androidx.exifinterface.media.ExifInterface
import com.mazokazorb.ikarifiles.model.FileCategory
import java.io.File

object ThumbnailLoader {
    private const val CACHE_KB = 16 * 1024 // 16 MB in-memory LRU cache
    private val cache = object : LruCache<String, Bitmap>(CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    fun getCached(path: String): Bitmap? = cache.get(path)

    fun load(context: Context, file: File, category: FileCategory, targetPx: Int = 112): Bitmap? {
        val key = file.absolutePath
        cache.get(key)?.let { return it }
        if (!file.exists() || !file.isFile) return null

        val bmp = runCatching {
            when (category) {
                FileCategory.IMAGE -> decodeImageThumb(file, targetPx)
                FileCategory.VIDEO -> decodeVideoThumb(file, targetPx)
                FileCategory.APK -> decodeApkIcon(context, file, targetPx)
                else -> null
            }
        }.getOrNull()

        if (bmp != null) {
            cache.put(key, bmp)
        }
        return bmp
    }

    private fun decodeImageThumb(file: File, targetPx: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        var sample = 1
        while (opts.outWidth / (sample * 2) >= targetPx && opts.outHeight / (sample * 2) >= targetPx) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null
        val exifRot = runCatching {
            val exif = ExifInterface(file.absolutePath)
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        return if (exifRot != 0f) {
            val m = Matrix().apply { postRotate(exifRot) }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
        } else {
            raw
        }
    }

    private fun decodeVideoThumb(file: File, targetPx: Int): Bitmap? {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(file.absolutePath)
            val frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                mmr.getScaledFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, targetPx, targetPx)
            } else {
                mmr.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
            frame ?: mmr.frameAtTime
        } finally {
            runCatching { mmr.release() }
        }
    }

    private fun decodeApkIcon(context: Context, file: File, targetPx: Int): Bitmap? {
        val pm = context.packageManager
        val info = pm.getPackageArchiveInfo(file.absolutePath, 0) ?: return null
        val appInfo = info.applicationInfo ?: return null
        appInfo.sourceDir = file.absolutePath
        appInfo.publicSourceDir = file.absolutePath
        val drawable = pm.getApplicationIcon(appInfo)
        return drawable.toBitmap(targetPx, targetPx)
    }

    fun clear() {
        cache.evictAll()
    }
}
