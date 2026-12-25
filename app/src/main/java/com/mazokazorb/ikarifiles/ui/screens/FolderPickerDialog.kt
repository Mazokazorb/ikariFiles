package com.mazokazorb.ikarifiles.ui.screens

import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import android.os.Environment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import java.io.File

/**
 * Reusable folder-selection dialog (used by "Extrair em..." in [ArchiveBrowserScreen]).
 */
@Composable
fun FolderPickerDialog(
    initialDir: File,
    isPt: Boolean,
    onDismiss: () -> Unit,
    onSelect: (File) -> Unit
) {
    val root = remember { Environment.getExternalStorageDirectory() }
    var current by remember { mutableStateOf(if (initialDir.exists() && initialDir.isDirectory) initialDir else root) }
    var newFolderName by remember { mutableStateOf("") }
    var showNewFolder by remember { mutableStateOf(false) }

    val subDirs = remember(current, showNewFolder) {
        runCatching {
            current.listFiles()
                ?.filter { it.isDirectory && !it.name.startsWith(".") }
                ?.sortedBy { it.name.lowercase() }
                .orEmpty()
        }.getOrDefault(emptyList())
    }

    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(if (isPt) "Escolher pasta de destino" else "Choose destination folder", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(current.absolutePath, fontSize = 11.sp, color = IkariTeal, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        enabled = current.parentFile != null && current.absolutePath != root.absolutePath,
                        onClick = { current.parentFile?.let { current = it } }
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isPt) "Subir" else "Up", fontSize = 12.sp)
                    }
                    TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showNewFolder = !showNewFolder }) {
                        Icon(Icons.Rounded.CreateNewFolder, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isPt) "Nova pasta" else "New folder", fontSize = 12.sp)
                    }
                }
                if (showNewFolder) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newFolderName,
                            onValueChange = { newFolderName = it },
                            placeholder = { Text(if (isPt) "Nome" else "Name", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                            val clean = newFolderName.trim()
                            if (clean.isNotEmpty()) {
                                val f = File(current, clean)
                                if (f.mkdirs() || f.exists()) current = f
                                newFolderName = ""
                                showNewFolder = false
                            }
                        }) { Text("OK") }
                    }
                }
                LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f, fill = false)) {
                    items(subDirs, key = { it.absolutePath }) { d ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusHighlight(RoundedCornerShape(12.dp), focusScale = 1.02f)
                                .clickable { current = d }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Folder, null, tint = IkariTeal, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(d.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { onSelect(current) }) {
                Text(if (isPt) "Extrair aqui" else "Extract here", color = IkariTeal, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = onDismiss) { Text(if (isPt) "Cancelar" else "Cancel") }
        }
    )
}
