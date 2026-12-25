package com.mazokazorb.ikarifiles.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.storage.TrashEntry
import com.mazokazorb.ikarifiles.storage.TrashManager
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(
    isPt: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var entries by remember { mutableStateOf<List<TrashEntry>>(emptyList()) }
    var confirmEmpty by remember { mutableStateOf(false) }

    fun reload() {
        entries = TrashManager.listTrash(context)
    }

    LaunchedEffect(Unit) { reload() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) }
                },
                title = {
                    Text(
                        if (isPt) "Lixeira (${entries.size})" else "Trash (${entries.size})",
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    if (entries.isNotEmpty()) {
                        TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { confirmEmpty = true }) {
                            Text(if (isPt) "Esvaziar" else "Empty", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            )
        }
    ) { padding ->
        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
                    Text(if (isPt) "A lixeira está vazia." else "Trash is empty.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(entries, key = { it.id }) { entry ->
                    Card(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (entry.isDirectory) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.InsertDriveFile,
                                null,
                                tint = if (entry.isDirectory) IkariTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(entry.originalName, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(entry.originalPath, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(FormatUtils.formatBytes(entry.sizeBytes), fontSize = 11.sp, color = IkariTeal)
                            }
                            IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = {
                                val ok = TrashManager.restore(context, entry)
                                Toast.makeText(
                                    context,
                                    if (ok) (if (isPt) "Restaurado!" else "Restored!") else (if (isPt) "Falha ao restaurar" else "Restore failed"),
                                    Toast.LENGTH_SHORT
                                ).show()
                                reload()
                            }) {
                                Icon(Icons.Rounded.RestoreFromTrash, contentDescription = if (isPt) "Restaurar" else "Restore", tint = IkariTeal)
                            }
                            IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = {
                                TrashManager.deletePermanently(context, entry)
                                reload()
                            }) {
                                Icon(Icons.Rounded.DeleteForever, contentDescription = if (isPt) "Apagar" else "Delete", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmEmpty) {
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { confirmEmpty = false },
            title = { Text(if (isPt) "Esvaziar lixeira?" else "Empty trash?") },
            text = {
                Text(
                    if (isPt) "Os ${entries.size} itens serão excluídos permanentemente."
                    else "${entries.size} items will be permanently deleted."
                )
            },
            confirmButton = {
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                    val count = TrashManager.emptyTrash(context)
                    confirmEmpty = false
                    Toast.makeText(context, "$count ${if (isPt) "removidos" else "deleted"}", Toast.LENGTH_SHORT).show()
                    reload()
                }) {
                    Text(if (isPt) "Esvaziar" else "Empty", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { confirmEmpty = false }) { Text(if (isPt) "Cancelar" else "Cancel") }
            }
        )
    }
}
