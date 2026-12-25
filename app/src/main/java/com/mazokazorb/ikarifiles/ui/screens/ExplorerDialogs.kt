package com.mazokazorb.ikarifiles.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.model.FileEntry
import com.mazokazorb.ikarifiles.model.FileTagColor
import com.mazokazorb.ikarifiles.storage.StorageTools
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import com.mazokazorb.ikarifiles.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ExplorerCreateDialog(
    isPt: Boolean,
    onCreate: (name: String, isFolder: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var newName by remember { mutableStateOf("") }
    var isFolder by remember { mutableStateOf(true) }
    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onDismiss,
        title = { Text(if (isPt) "Novo item" else "New item") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = isFolder,
                        onClick = { isFolder = true },
                        label = { Text(if (isPt) "Pasta" else "Folder") },
                        modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))
                    )
                    FilterChip(
                        selected = !isFolder,
                        onClick = { isFolder = false },
                        label = { Text(if (isPt) "Arquivo" else "File") },
                        modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))
                    )
                }
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(if (isPt) "Nome" else "Name") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onCreate(newName.trim(), isFolder) },
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))
            ) { Text(if (isPt) "Criar" else "Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))) {
                Text(if (isPt) "Cancelar" else "Cancel")
            }
        }
    )
}

@Composable
internal fun ExplorerRenameDialog(
    initialName: String,
    isPt: Boolean,
    onRename: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var newName by remember { mutableStateOf(initialName) }
    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onDismiss,
        title = { Text(if (isPt) "Renomear" else "Rename") },
        text = { OutlinedTextField(value = newName, onValueChange = { newName = it }, singleLine = true) },
        confirmButton = {
            TextButton(onClick = { onRename(newName.trim()) },
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))
            ) { Text("OK") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))) {
                Text(if (isPt) "Cancelar" else "Cancel")
            }
        }
    )
}

@Composable
internal fun ExplorerColorTagDialog(
    currentTagId: String?,
    isPt: Boolean,
    onSelectTag: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onDismiss,
        title = { Text(if (isPt) "Tag de cor" else "Color tag") },
        text = {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                FileTagColor.entries.forEach { tc ->
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(tc.hex))
                            .border(
                                width = if (currentTagId == tc.id) 3.dp else 0.dp,
                                color = MaterialTheme.colorScheme.onSurface,
                                shape = CircleShape
                            )
                            .tvFocusHighlight(CircleShape)
                            .clickable { onSelectTag(tc.id) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSelectTag(null) }, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))) {
                Text(if (isPt) "Limpar" else "Clear")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))) {
                Text(if (isPt) "Fechar" else "Close")
            }
        }
    )
}

@Composable
internal fun ExplorerDeleteConfirmDialog(
    count: Int,
    isPt: Boolean,
    onMoveToTrash: () -> Unit,
    onDeletePermanent: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onDismiss,
        title = { Text(if (isPt) "Excluir $count item(ns)?" else "Delete $count item(s)?") },
        text = {
            Text(
                if (isPt) "Você pode mover para a Lixeira (restaurável) ou apagar permanentemente."
                else "You can move items to Trash (restorable) or delete permanently."
            )
        },
        confirmButton = {
            TextButton(onClick = onMoveToTrash, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))) {
                Text(if (isPt) "Mover p/ Lixeira" else "Move to Trash", color = IkariTeal, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDeletePermanent, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))) {
                    Text(if (isPt) "Permanente" else "Permanent", color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onDismiss, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))) {
                    Text(if (isPt) "Cancelar" else "Cancel")
                }
            }
        }
    )
}

@Composable
internal fun ExplorerInfoDialog(
    target: FileEntry,
    isPt: Boolean,
    onDismiss: () -> Unit
) {
    var sha256 by remember(target.path) { mutableStateOf("") }
    var md5 by remember(target.path) { mutableStateOf("") }
    LaunchedEffect(target) {
        if (!target.isDirectory) {
            sha256 = withContext(Dispatchers.IO) { runCatching { FormatUtils.computeHash(target.file, "SHA-256") }.getOrDefault("--") }
            md5 = withContext(Dispatchers.IO) { runCatching { FormatUtils.computeHash(target.file, "MD5") }.getOrDefault("--") }
        }
    }
    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onDismiss,
        title = { Text(target.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${if (isPt) "Caminho" else "Path"}: ${target.path}", fontSize = 12.sp)
                Text("${if (isPt) "Tamanho" else "Size"}: ${FormatUtils.formatBytes(if (target.isDirectory) StorageTools.calculateFolderSize(target.file, 5) else target.sizeBytes)}", fontSize = 12.sp)
                Text("${if (isPt) "Modificado" else "Modified"}: ${FormatUtils.formatDate(target.lastModified)}", fontSize = 12.sp)
                if (!target.isDirectory && sha256.isNotBlank()) {
                    Text("SHA-256: $sha256", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (md5.isNotBlank()) Text("MD5: $md5", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))) { Text("OK") }
        }
    )
}
