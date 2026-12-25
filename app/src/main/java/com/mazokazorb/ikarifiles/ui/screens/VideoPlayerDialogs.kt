package com.mazokazorb.ikarifiles.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.exoplayer.ExoPlayer
import com.mazokazorb.ikarifiles.model.VideoChapter
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import com.mazokazorb.ikarifiles.util.FormatUtils
import java.io.File

@Composable
internal fun VideoChaptersDialog(
    chapters: List<VideoChapter>,
    currentChapterIndex: Int?,
    positionMs: Long,
    isPt: Boolean,
    onAddBookmark: () -> Unit,
    onSeekChapter: (VideoChapter) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (isPt) "Capítulos e Marcadores (${chapters.size})" else "Chapters & Bookmarks (${chapters.size})",
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = onAddBookmark,
                    modifier = Modifier.fillMaxWidth().tvFocusHighlight(RoundedCornerShape(12.dp))
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isPt) "Marcar ponto (${FormatUtils.formatDuration(positionMs)})" else "Bookmark (${FormatUtils.formatDuration(positionMs)})")
                }
                if (chapters.isEmpty()) {
                    Text(
                        if (isPt) "Nenhum capítulo encontrado." else "No chapters found.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(chapters, key = { it.startMs }) { ch ->
                            val isCurrent = currentChapterIndex == ch.index
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .tvFocusHighlight(RoundedCornerShape(12.dp))
                                    .background(if (isCurrent) IkariTeal.copy(alpha = 0.2f) else Color.Transparent)
                                    .clickable { onSeekChapter(ch) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    ch.title,
                                    color = if (ch.isCustom) Color(0xFFFFB74D) else if (isCurrent) IkariTeal else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(FormatUtils.formatDuration(ch.startMs), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss,
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))
            ) { Text(if (isPt) "Fechar" else "Close") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VideoTracksSheet(
    exoPlayer: ExoPlayer,
    isPt: Boolean,
    onDismiss: () -> Unit
) {
    val trackGroups = exoPlayer.currentTracks.groups
    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (isPt) "Faixas de Áudio e Legendas" else "Audio & Subtitle Tracks",
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        },
        text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (trackGroups.isEmpty()) {
                Text(if (isPt) "Nenhuma faixa extra encontrada." else "No extra tracks found.")
            } else {
                trackGroups.forEach { group ->
                    if (group.type == C.TRACK_TYPE_AUDIO || group.type == C.TRACK_TYPE_TEXT) {
                        val typeLbl = if (group.type == C.TRACK_TYPE_AUDIO) (if (isPt) "Áudio" else "Audio") else (if (isPt) "Legenda" else "Subtitle")
                        for (i in 0 until group.length) {
                            val fmt = group.getTrackFormat(i)
                            val selected = group.isTrackSelected(i)
                            TextButton(onClick = {
                                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                        .buildUpon()
                                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, i))
                                        .build()
                                    onDismiss()
                                },
                                modifier = Modifier.fillMaxWidth().tvFocusHighlight(RoundedCornerShape(12.dp))
                            ) {
                                Text(
                                    "$typeLbl: ${fmt.language ?: fmt.label ?: "Track ${i + 1}"} ${if (selected) "✓" else ""}",
                                    color = if (selected) IkariTeal else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))) {
                Text(if (isPt) "Fechar" else "Close")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VideoPlaylistSheet(
    playlist: List<File>,
    currentIndex: Int,
    isPt: Boolean,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onDismiss,
        title = {
            Text(if (isPt) "Vídeos na pasta (${playlist.size})" else "Folder Playlist (${playlist.size})", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        },
        text = {
        Column {
            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                items(playlist.size, key = { idx -> playlist[idx].absolutePath }) { idx ->
                    val v = playlist[idx]
                    val active = idx == currentIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .tvFocusHighlight(RoundedCornerShape(12.dp))
                            .clickable { onSelect(idx) }
                            .padding(vertical = 10.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(if (active) Icons.Rounded.PlayArrow else Icons.Rounded.Movie, null, tint = if (active) IkariTeal else MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(10.dp))
                        Text(v.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal, color = if (active) IkariTeal else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))) {
                Text(if (isPt) "Fechar" else "Close")
            }
        }
    )
}

@Composable
internal fun VideoSpeedDialog(
    currentSpeed: Float,
    isPt: Boolean,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val speeds = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f, 4f)
    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onDismiss,
        title = { Text(if (isPt) "Velocidade" else "Speed") },
        text = {
            Column {
                speeds.forEach { sp ->
                    TextButton(onClick = { onSelectSpeed(sp) },
                        modifier = Modifier.fillMaxWidth().tvFocusHighlight(RoundedCornerShape(12.dp))
                    ) {
                        Text("${sp}x", fontWeight = if (sp == currentSpeed) FontWeight.Bold else FontWeight.Normal, color = if (sp == currentSpeed) IkariTeal else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))) { Text("OK") }
        }
    )
}

@Composable
internal fun VideoSleepDialog(
    isPt: Boolean,
    onSelectMinutes: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onDismiss,
        title = { Text("Sleep Timer") },
        text = {
            Column {
                listOf(0, 15, 30, 45, 60).forEach { min ->
                    TextButton(onClick = { onSelectMinutes(min) },
                        modifier = Modifier.fillMaxWidth().tvFocusHighlight(RoundedCornerShape(12.dp))
                    ) {
                        Text(if (min == 0) (if (isPt) "Desativar" else "Off") else "$min min")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))) { Text("OK") }
        }
    )
}

@Composable
internal fun VideoInfoDialog(
    currentFile: File,
    durationMs: Long,
    width: Int,
    height: Int,
    isPt: Boolean,
    onDismiss: () -> Unit
) {
    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onDismiss,
        title = { Text(if (isPt) "Detalhes do vídeo" else "Video info") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${if (isPt) "Nome" else "Name"}: ${currentFile.name}", fontSize = 12.sp)
                Text("${if (isPt) "Tamanho" else "Size"}: ${FormatUtils.formatBytes(currentFile.length())}", fontSize = 12.sp)
                Text("${if (isPt) "Duração" else "Duration"}: ${FormatUtils.formatDuration(durationMs)}", fontSize = 12.sp)
                Text("${if (isPt) "Resolução" else "Resolution"}: ${width}×${height}", fontSize = 12.sp)
                Text("${if (isPt) "Caminho" else "Path"}: ${currentFile.absolutePath}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))) { Text("OK") }
        }
    )
}
