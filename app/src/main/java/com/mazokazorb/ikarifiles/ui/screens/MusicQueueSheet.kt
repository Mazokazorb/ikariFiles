package com.mazokazorb.ikarifiles.ui.screens

import androidx.compose.foundation.shape.CircleShape
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.mazokazorb.ikarifiles.audio.MusicEngine
import com.mazokazorb.ikarifiles.audio.TrackMeta
import com.mazokazorb.ikarifiles.ui.theme.IkariMint

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicQueueSheet(
    playlist: List<TrackMeta>,
    currentIndex: Int,
    isPt: Boolean,
    onSelectTrack: (Int) -> Unit,
    onMoveTrack: (fromIndex: Int, toIndex: Int) -> Unit,
    onRemoveTrack: (Int) -> Unit,
    onClearQueue: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    val currentPlaylist by rememberUpdatedState(playlist)
    val currentMove by rememberUpdatedState(onMoveTrack)

    var draggedKey by remember { mutableStateOf<String?>(null) }
    var dragDeltaY by remember { mutableFloatStateOf(0f) }
    var showPlaylistsDialog by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (isPt) "Fila (${playlist.size})" else "Queue (${playlist.size})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                    Text(
                        if (isPt) "Arraste pela alça ≡ para reordenar" else "Drag handle ≡ to reorder",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { showPlaylistsDialog = true }) {
                        Icon(
                            Icons.AutoMirrored.Rounded.PlaylistPlay,
                            contentDescription = if (isPt) "Playlists (.m3u)" else "Playlists (.m3u)",
                            tint = IkariMint
                        )
                    }
                    if (playlist.isNotEmpty()) {
                        IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = {
                            onClearQueue()
                            onDismiss()
                        }) {
                            Icon(
                                Icons.Rounded.DeleteSweep,
                                contentDescription = if (isPt) "Limpar fila" else "Clear queue",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        },
        text = {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                itemsIndexed(
                    items = playlist,
                    key = { _, item -> item.file.absolutePath }
                ) { idx, t ->
                    val itemKey = t.file.absolutePath
                    val isDragging = draggedKey == itemKey
                    val active = idx == currentIndex

                    val rowModifier = Modifier
                        .fillMaxWidth()
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (isDragging) dragDeltaY else 0f
                            scaleX = if (isDragging) 1.02f else 1f
                            scaleY = if (isDragging) 1.02f else 1f
                        }
                        .then(
                            if (isDragging) {
                                Modifier
                                    .shadow(8.dp, RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(12.dp))
                            } else {
                                Modifier
                            }
                        )
                        .clip(RoundedCornerShape(12.dp))
                        .tvFocusHighlight(RoundedCornerShape(12.dp), focusScale = 1.02f)
                        .clickable(enabled = draggedKey == null) { onSelectTrack(idx) }

                    ListItem(
                        modifier = rowModifier,
                        colors = ListItemDefaults.colors(
                            containerColor = if (isDragging) {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            } else {
                                MaterialTheme.colorScheme.surface.copy(alpha = 0f)
                            }
                        ),
                        leadingContent = {
                            Icon(
                                if (active) Icons.Rounded.Equalizer else Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = if (active) IkariMint else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        headlineContent = {
                            Text(
                                t.title,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                color = if (active) IkariMint else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        supportingContent = {
                            Text(
                                t.artist,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { onRemoveTrack(idx) },
                                    modifier = Modifier.size(36.dp).tvFocusHighlight(CircleShape)
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = if (isPt) "Remover da fila" else "Remove from queue",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .pointerInput(itemKey) {
                                            detectDragGestures(
                                                onDragStart = {
                                                    draggedKey = itemKey
                                                    dragDeltaY = 0f
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                },
                                                onDragEnd = {
                                                    draggedKey = null
                                                    dragDeltaY = 0f
                                                },
                                                onDragCancel = {
                                                    draggedKey = null
                                                    dragDeltaY = 0f
                                                },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    dragDeltaY += dragAmount.y

                                                    val list = currentPlaylist
                                                    val fromIdx = list.indexOfFirst { it.file.absolutePath == itemKey }
                                                    if (fromIdx < 0) return@detectDragGestures

                                                    val visibleItems = listState.layoutInfo.visibleItemsInfo
                                                    val draggedInfo = visibleItems.firstOrNull { it.key == itemKey }
                                                        ?: return@detectDragGestures
                                                    val draggedCenter = draggedInfo.offset + dragDeltaY + (draggedInfo.size / 2f)

                                                    val targetInfo = visibleItems.firstOrNull { candidate ->
                                                        candidate.index != fromIdx &&
                                                            draggedCenter >= candidate.offset &&
                                                            draggedCenter <= (candidate.offset + candidate.size)
                                                    }

                                                    if (targetInfo != null) {
                                                        val toIdx = targetInfo.index.coerceIn(0, list.lastIndex)
                                                        if (toIdx != fromIdx) {
                                                            val offsetAdjust = (draggedInfo.offset - targetInfo.offset).toFloat()
                                                            currentMove(fromIdx, toIdx)
                                                            dragDeltaY += offsetAdjust
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        }
                                                    }
                                                }
                                            )
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.DragHandle,
                                        contentDescription = if (isPt) "Arrastar para reordenar" else "Drag to reorder",
                                        tint = if (isDragging) IkariMint else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = onDismiss) { Text(if (isPt) "Fechar" else "Close") }
        }
    )

    if (showPlaylistsDialog) {
        var name by remember { mutableStateOf("") }
        var saved by remember { mutableStateOf(MusicEngine.listPlaylists(context)) }
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { showPlaylistsDialog = false },
            title = { Text(if (isPt) "Playlists (.m3u)" else "Playlists (.m3u)", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text(if (isPt) "Salvar fila atual como..." else "Save queue as...") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalIconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = {
                                if (MusicEngine.savePlaylist(context, name)) {
                                    saved = MusicEngine.listPlaylists(context)
                                    name = ""
                                    Toast.makeText(context, if (isPt) "Playlist salva!" else "Playlist saved!", Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.Save, contentDescription = if (isPt) "Salvar" else "Save", tint = IkariMint)
                        }
                    }
                    if (saved.isEmpty()) {
                        Text(
                            if (isPt) "Nenhuma playlist salva ainda." else "No saved playlists yet.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
                            items(saved, key = { it }) { pl ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .tvFocusHighlight(RoundedCornerShape(12.dp), focusScale = 1.02f)
                                        .clickable {
                                            if (MusicEngine.loadPlaylist(context, pl)) {
                                                showPlaylistsDialog = false
                                                onDismiss()
                                                Toast.makeText(context, pl, Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                        .padding(vertical = 8.dp, horizontal = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, null, tint = IkariMint)
                                    Spacer(Modifier.width(8.dp))
                                    Text(pl, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    IconButton(onClick = {
                                        MusicEngine.deletePlaylist(context, pl)
                                        saved = MusicEngine.listPlaylists(context)
                                    }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showPlaylistsDialog = false }) {
                    Text(if (isPt) "Fechar" else "Close")
                }
            }
        )
    }
}
