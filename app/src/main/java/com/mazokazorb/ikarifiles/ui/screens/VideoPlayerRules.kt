package com.mazokazorb.ikarifiles.ui.screens

import android.net.Uri
import com.mazokazorb.ikarifiles.model.FileCategory
import com.mazokazorb.ikarifiles.model.classifyExtension
import java.io.File

/**
 * Pure media-path and sibling-playlist rules extracted from VideoPlayerScreen.
 */
internal object VideoPlayerRules {

    fun isRemoteStream(path: String): Boolean =
        path.startsWith("http://", ignoreCase = true) || path.startsWith("https://", ignoreCase = true)

    fun extractRemoteDisplayName(path: String): String =
        runCatching {
            val u = Uri.parse(path)
            val pParam = u.getQueryParameter("path")
            if (!pParam.isNullOrBlank()) pParam.substringAfterLast('/')
            else u.lastPathSegment ?: "Stream"
        }.getOrDefault("Stream")

    fun buildSiblingPlaylist(initialFile: File, isRemote: Boolean): List<File> =
        if (isRemote) listOf(initialFile)
        else initialFile.parentFile?.listFiles()
            ?.filter { it.isFile && classifyExtension(it.extension) == FileCategory.VIDEO }
            ?.sortedBy { it.name.lowercase() }
            ?.ifEmpty { listOf(initialFile) } ?: listOf(initialFile)
}
