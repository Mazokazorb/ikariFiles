package com.mazokazorb.ikarifiles.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/**
 * Keeps Copy/Cut clipboard alive across Explorer instances (e.g., when cutting
 * files inside the app's extracted folder and jumping back to /storage/emulated/0).
 */
object ExplorerClipboard {
    var paths by mutableStateOf<List<File>>(emptyList())
    var isCut by mutableStateOf(false)
}

/**
 * Pure path & root-navigation rules for ExplorerScreen.
 */
object ExplorerPathRules {
    fun canonicalOrAbsolute(dir: File): String =
        runCatching { dir.canonicalPath }.getOrElse { dir.absolutePath }.trimEnd('/')

    fun isAtStorageRoot(dir: File, rootCanonical: String): Boolean {
        val cur = canonicalOrAbsolute(dir)
        val root = rootCanonical.trimEnd('/')
        return cur == root || cur == "/sdcard"
    }

    /**
     * Walks up parent directories skipping unreadable Android folders,
     * falling back cleanly to rootStorageDir if trapped outside storage root.
     */
    fun resolveParentOrRoot(currentDir: File, rootStorageDir: File, rootCanonical: String): File {
        var p = currentDir.parentFile
        val rootTrimmed = rootCanonical.trimEnd('/')
        while (p != null) {
            if (canonicalOrAbsolute(p) == rootTrimmed) return rootStorageDir
            if (p.exists() && p.isDirectory && p.canRead()) return p
            p = p.parentFile
        }
        return rootStorageDir
    }
}
