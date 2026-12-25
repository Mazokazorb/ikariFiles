package com.mazokazorb.ikarifiles.ftp

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mazokazorb.ikarifiles.model.FtpRemoteEntry
import com.mazokazorb.ikarifiles.ui.screens.SortOption

/**
 * Holds the active FTP client session across navigation transitions so opening
 * a remote video, music track, PDF, EPUB, text file, or image never disconnects
 * or resets the user's current folder when they press Back.
 */
object FtpClientSession {
    val client = FtpClient()
    val streamProxy = FtpStreamProxy { client.lastParams }

    var connected by mutableStateOf(false)
    var connectedLabel by mutableStateOf("")
    var connectedHost by mutableStateOf("")
    var connectedHttpPort by mutableIntStateOf(2131)
    var currentPath by mutableStateOf("/")
    var remoteEntries by mutableStateOf<List<FtpRemoteEntry>>(emptyList())

    var sortOption by mutableStateOf(SortOption.NAME_ASC)
    var showHidden by mutableStateOf(false)
    var clipboardItems by mutableStateOf<List<FtpRemoteEntry>>(emptyList())
    var clipboardIsCut by mutableStateOf(false)
    var favoriteRemotePaths by mutableStateOf(listOf("/", "/Download", "/Movies", "/DCIM"))

    fun disconnectAndClear() {
        streamProxy.stop()
        runCatching { client.disconnect() }
        connected = false
        connectedLabel = ""
        connectedHost = ""
        connectedHttpPort = 2131
        currentPath = "/"
        remoteEntries = emptyList()
        clipboardItems = emptyList()
        clipboardIsCut = false
    }
}
