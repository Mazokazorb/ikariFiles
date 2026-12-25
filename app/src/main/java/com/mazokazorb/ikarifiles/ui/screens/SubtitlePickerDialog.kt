package com.mazokazorb.ikarifiles.ui.screens

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MimeTypes
import com.mazokazorb.ikarifiles.ftp.FtpClientSession
import com.mazokazorb.ikarifiles.model.FtpRemoteEntry
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import com.mazokazorb.ikarifiles.util.CharsetDetector
import com.mazokazorb.ikarifiles.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.Charset

private val SUBTITLE_EXTS = setOf("srt", "vtt", "ass", "ssa", "sub", "ttml")

data class PreparedSubtitle(
    val uri: Uri,
    val mimeType: String,
    val detectedCharset: String,
    val displayName: String
)

/**
 * Decodes an external subtitle file using [CharsetDetector] (or an explicit charset override),
 * strips any BOM, normalizes line endings, and writes a clean UTF-8 copy into cache so ExoPlayer
 * renders accented characters reliably across UTF-8, UTF-16, Windows-1252, and ISO-8859-1.
 */
object SubtitleCharsetHelper {
    fun mimeTypeForExtension(ext: String): String = when (ext.lowercase()) {
        "vtt" -> MimeTypes.TEXT_VTT
        "ass", "ssa" -> MimeTypes.TEXT_SSA
        "ttml", "xml" -> MimeTypes.APPLICATION_TTML
        else -> MimeTypes.APPLICATION_SUBRIP
    }

    private val TS_REGEX = Regex("""(\d{2}):(\d{2}):(\d{2})([,.])(\d{3})""")

    fun shiftTimestamps(text: String, offsetMs: Long): String {
        if (offsetMs == 0L) return text
        return TS_REGEX.replace(text) { m ->
            val h = m.groupValues[1].toLong()
            val min = m.groupValues[2].toLong()
            val sec = m.groupValues[3].toLong()
            val sep = m.groupValues[4]
            val ms = m.groupValues[5].toLong()
            val total = (h * 3_600_000L + min * 60_000L + sec * 1_000L + ms + offsetMs).coerceAtLeast(0L)
            val nh = total / 3_600_000L
            val nmin = (total % 3_600_000L) / 60_000L
            val nsec = (total % 60_000L) / 1_000L
            val nms = total % 1_000L
            String.format(java.util.Locale.US, "%02d:%02d:%02d%s%03d", nh, nmin, nsec, sep, nms)
        }
    }

    fun prepareUtf8Subtitle(
        context: Context,
        subFile: File,
        forcedCharset: String? = null,
        offsetMs: Long = 0L
    ): PreparedSubtitle {
        val detected = forcedCharset ?: CharsetDetector.detectCharsetName(subFile)
        val charset = runCatching { Charset.forName(detected) }.getOrDefault(Charsets.UTF_8)
        val rawText = subFile.readText(charset)
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace("\r", "\n")

        val outDir = File(context.cacheDir, "subs_utf8").apply { mkdirs() }
        // Keep cache tiny by removing old converted copies > 24h
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        outDir.listFiles()?.forEach { old -> if (old.lastModified() < cutoff) runCatching { old.delete() } }

        val ext = subFile.extension.lowercase().ifBlank { "srt" }
        val safeName = subFile.nameWithoutExtension.replace(Regex("[^A-Za-z0-9._-]"), "_").take(64)
        val shiftedText = shiftTimestamps(rawText, offsetMs)
        val outFile = File(outDir, "${safeName}_${subFile.lastModified()}_${charset.name()}_${offsetMs}.$ext")
        outFile.writeText(shiftedText, Charsets.UTF_8)

        return PreparedSubtitle(
            uri = Uri.fromFile(outFile),
            mimeType = mimeTypeForExtension(ext),
            detectedCharset = charset.name(),
            displayName = subFile.name
        )
    }
}

/**
 * In-app subtitle file browser dialog so users never leave IkariFiles to pick subtitles.
 * Works cleanly with both touch and Android TV D-pad (`tvFocusHighlight`).
 */
@Composable
fun SubtitlePickerDialog(
    initialDir: File,
    videoBaseName: String,
    isPt: Boolean,
    onSelect: (file: File, forcedCharset: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val rootDir = remember { Environment.getExternalStorageDirectory() }
    var currentDir by remember(initialDir) {
        mutableStateOf(if (initialDir.exists() && initialDir.isDirectory && initialDir.canRead()) initialDir else rootDir)
    }
    var selectedCharset by remember { mutableStateOf<String?>(null) } // null = Auto

    val entries by produceState(initialValue = emptyList<File>(), currentDir, videoBaseName) {
        value = withContext(Dispatchers.IO) {
            val all = currentDir.listFiles()?.filter { it.canRead() && !it.name.startsWith(".") }.orEmpty()
            val dirs = all.filter { it.isDirectory }.sortedBy { it.name.lowercase() }
            val subs = all.filter { it.isFile && it.extension.lowercase() in SUBTITLE_EXTS }
                .sortedWith(
                    compareByDescending<File> { it.nameWithoutExtension.startsWith(videoBaseName, ignoreCase = true) }
                        .thenBy { it.name.lowercase() }
                )
            dirs + subs
        }
    }

    val encodingOptions = listOf(
        null to "Auto",
        "UTF-8" to "UTF-8",
        "windows-1252" to "Win-1252",
        "ISO-8859-1" to "Latin-1",
        "UTF-16LE" to "UTF-16"
    )

    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    modifier = Modifier.tvFocusHighlight(CircleShape).size(36.dp),
                    enabled = currentDir.parentFile?.canRead() == true,
                    onClick = { currentDir.parentFile?.let { currentDir = it } }
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = if (isPt) "Subir pasta" else "Parent folder")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (isPt) "Escolher legenda" else "Choose subtitle",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                    Text(
                        currentDir.absolutePath,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Encoding selector row
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    encodingOptions.forEach { (cs, label) ->
                        FilterChip(
                            modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)),
                            selected = selectedCharset == cs,
                            onClick = { selectedCharset = cs },
                            label = { Text(label, fontSize = 11.sp) }
                        )
                    }
                }

                if (entries.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(160.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (isPt) "Nenhuma pasta ou legenda (.srt/.vtt/.ass) aqui."
                            else "No folders or subtitles (.srt/.vtt/.ass) here.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(entries, key = { it.absolutePath }) { f ->
                            val isDir = f.isDirectory
                            val isSuggested = !isDir && videoBaseName.isNotBlank() &&
                                f.nameWithoutExtension.startsWith(videoBaseName, ignoreCase = true)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSuggested) IkariTeal.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                border = if (isSuggested) BorderStroke(1.dp, IkariTeal.copy(alpha = 0.6f)) else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .tvFocusHighlight(RoundedCornerShape(10.dp), focusScale = 1.02f)
                                    .clickable {
                                        if (isDir) currentDir = f else onSelect(f, selectedCharset)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        if (isDir) Icons.Rounded.Folder else Icons.Rounded.Subtitles,
                                        contentDescription = null,
                                        tint = if (isDir || isSuggested) IkariTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            f.name,
                                            fontSize = 13.sp,
                                            fontWeight = if (isSuggested) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (!isDir) {
                                            Text(
                                                "${f.extension.uppercase()} • ${FormatUtils.formatBytes(f.length())}",
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
                onClick = onDismiss
            ) {
                Text(if (isPt) "Fechar" else "Close")
            }
        }
    )
}

/**
 * Remote FTP subtitle picker dialog using the active [FtpClientSession].
 * Starts in the exact folder where the playing video lives, downloads the chosen subtitle
 * to cache on IO, and converts it to clean UTF-8 via [SubtitleCharsetHelper].
 */
@Composable
fun FtpSubtitlePickerDialog(
    initialRemotePath: String,
    videoBaseName: String,
    isPt: Boolean,
    onSelectRemote: (entry: FtpRemoteEntry, forcedCharset: String?) -> Unit,
    onSwitchToLocal: () -> Unit,
    onDismiss: () -> Unit
) {
    var currentPath by remember(initialRemotePath) { mutableStateOf(initialRemotePath.ifBlank { "/" }) }
    var selectedCharset by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var entries by remember { mutableStateOf<List<FtpRemoteEntry>>(emptyList()) }

    LaunchedEffect(currentPath, videoBaseName) {
        loading = true
        errorMsg = null
        val res = withContext(Dispatchers.IO) {
            runCatching { FtpClientSession.client.list(currentPath) }
        }
        loading = false
        res.onSuccess { all ->
            val dirs = all.filter { it.isDirectory && !it.name.startsWith(".") }
                .sortedBy { it.name.lowercase() }
            val subs = all.filter { !it.isDirectory && it.name.substringAfterLast('.', "").lowercase() in SUBTITLE_EXTS }
                .sortedWith(
                    compareByDescending<FtpRemoteEntry> {
                        it.name.substringBeforeLast('.').startsWith(videoBaseName, ignoreCase = true)
                    }.thenBy { it.name.lowercase() }
                )
            entries = dirs + subs
        }.onFailure { err ->
            errorMsg = err.localizedMessage ?: (if (isPt) "Erro ao listar pasta FTP" else "Failed to list FTP folder")
            entries = emptyList()
        }
    }

    val encodingOptions = listOf(
        null to "Auto",
        "UTF-8" to "UTF-8",
        "windows-1252" to "Win-1252",
        "ISO-8859-1" to "Latin-1",
        "UTF-16LE" to "UTF-16"
    )

    val parentPath = remember(currentPath) {
        val trimmed = currentPath.trimEnd('/')
        if (trimmed.isEmpty() || !trimmed.contains('/')) "/"
        else trimmed.substringBeforeLast('/').ifBlank { "/" }
    }

    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    modifier = Modifier.tvFocusHighlight(CircleShape).size(36.dp),
                    enabled = currentPath != "/",
                    onClick = { currentPath = parentPath }
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = if (isPt) "Subir pasta" else "Parent folder")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (isPt) "Legenda no FTP" else "FTP Subtitle",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                    Text(
                        "${FtpClientSession.connectedLabel.ifBlank { FtpClientSession.connectedHost }}:$currentPath",
                        fontSize = 11.sp,
                        color = IkariTeal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Encoding selector row
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    encodingOptions.forEach { (cs, label) ->
                        FilterChip(
                            modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)),
                            selected = selectedCharset == cs,
                            onClick = { selectedCharset = cs },
                            label = { Text(label, fontSize = 11.sp) }
                        )
                    }
                }

                when {
                    loading -> {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(160.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = IkariTeal, modifier = Modifier.size(28.dp))
                        }
                    }
                    errorMsg != null -> {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(160.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                errorMsg.orEmpty(),
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 13.sp
                            )
                        }
                    }
                    entries.isEmpty() -> {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(160.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (isPt) "Nenhuma pasta ou legenda (.srt/.vtt/.ass) aqui."
                                else "No folders or subtitles (.srt/.vtt/.ass) here.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.sp
                            )
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(entries, key = { it.path }) { e ->
                                val isDir = e.isDirectory
                                val isSuggested = !isDir && videoBaseName.isNotBlank() &&
                                    e.name.substringBeforeLast('.').startsWith(videoBaseName, ignoreCase = true)
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSuggested) IkariTeal.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    border = if (isSuggested) BorderStroke(1.dp, IkariTeal.copy(alpha = 0.6f)) else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .tvFocusHighlight(RoundedCornerShape(10.dp), focusScale = 1.0f)
                                        .clickable {
                                            if (isDir) currentPath = e.path else onSelectRemote(e, selectedCharset)
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            if (isDir) Icons.Rounded.Folder else Icons.Rounded.Subtitles,
                                            contentDescription = null,
                                            tint = if (isDir || isSuggested) IkariTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                e.name,
                                                fontSize = 13.sp,
                                                fontWeight = if (isSuggested) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (!isDir) {
                                                Text(
                                                    "${e.name.substringAfterLast('.', "").uppercase()} • ${FormatUtils.formatBytes(e.sizeBytes)}",
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
                onClick = onSwitchToLocal
            ) {
                Text(if (isPt) "Procurar local" else "Browse local")
            }
        },
        confirmButton = {
            TextButton(
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
                onClick = onDismiss
            ) {
                Text(if (isPt) "Fechar" else "Close")
            }
        }
    )
}
