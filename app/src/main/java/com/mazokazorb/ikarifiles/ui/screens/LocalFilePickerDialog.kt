package com.mazokazorb.ikarifiles.ui.screens

import android.os.Environment
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Folder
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
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import com.mazokazorb.ikarifiles.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Unified built-in in-app local file picker used across the entire app
 * (FTP upload, Music cover, Archive add-to-ZIP, QR gallery decode).
 * Supports single or multi-select, optional extension filtering, and
 * full Android TV D-pad 3-stop focus navigation.
 */
@Composable
fun LocalFilePickerDialog(
    isPt: Boolean,
    title: String = if (isPt) "Escolher arquivo" else "Choose file",
    allowedExtensions: Set<String>? = null,
    multiSelect: Boolean = false,
    onSelectFile: (File) -> Unit = {},
    onSelectFiles: (List<File>) -> Unit = {},
    onDismiss: () -> Unit
) {
    val rootDir = remember { Environment.getExternalStorageDirectory() }
    var currentDir by remember { mutableStateOf(rootDir) }
    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }

    val quickFolders = remember {
        listOf(
            (if (isPt) "Raiz" else "Root") to rootDir,
            "Download" to File(rootDir, "Download"),
            "Movies" to File(rootDir, "Movies"),
            "Pictures" to File(rootDir, "Pictures"),
            "DCIM" to File(rootDir, "DCIM"),
            "Music" to File(rootDir, "Music"),
            "Documents" to File(rootDir, "Documents")
        ).filter { it.second.exists() && it.second.isDirectory && it.second.canRead() }
    }

    val entries by produceState(initialValue = emptyList<File>(), currentDir, allowedExtensions) {
        value = withContext(Dispatchers.IO) {
            val all = currentDir.listFiles()?.filter { it.canRead() && !it.name.startsWith(".") }.orEmpty()
            val dirs = all.filter { it.isDirectory }.sortedBy { it.name.lowercase() }
            val files = all.filter {
                it.isFile && (allowedExtensions == null || it.extension.lowercase() in allowedExtensions)
            }.sortedBy { it.name.lowercase() }
            dirs + files
        }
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
                    modifier = Modifier.size(36.dp).tvFocusHighlight(CircleShape),
                    enabled = currentDir.parentFile?.canRead() == true && currentDir.absolutePath != rootDir.absolutePath,
                    onClick = { currentDir.parentFile?.let { currentDir = it } }
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = if (isPt) "Subir pasta" else "Parent folder"
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickFolders.forEach { (label, dir) ->
                        FilterChip(
                            modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)),
                            selected = currentDir.absolutePath == dir.absolutePath,
                            onClick = { currentDir = dir },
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
                            if (isPt) "Nenhum item compatível aqui." else "No matching items here.",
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
                            val isSel = f.absolutePath in selectedPaths
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSel) IkariTeal.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .tvFocusHighlight(RoundedCornerShape(10.dp))
                                    .clickable {
                                        when {
                                            isDir -> currentDir = f
                                            multiSelect -> selectedPaths = if (isSel) selectedPaths - f.absolutePath else selectedPaths + f.absolutePath
                                            else -> onSelectFile(f)
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isSel) IkariTeal else Color.Transparent),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSel) {
                                            Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                        } else {
                                            Icon(
                                                if (isDir) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.InsertDriveFile,
                                                contentDescription = null,
                                                tint = if (isDir) IkariTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            f.name,
                                            fontSize = 13.sp,
                                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (!isDir) {
                                            Text(
                                                FormatUtils.formatBytes(f.length()),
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
        dismissButton = {
            TextButton(
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
                onClick = onDismiss
            ) {
                Text(if (isPt) "Fechar" else "Close")
            }
        },
        confirmButton = {
            if (multiSelect) {
                Button(
                    enabled = selectedPaths.isNotEmpty(),
                    modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
                    onClick = {
                        val chosen = selectedPaths.map { File(it) }.filter { it.exists() && it.isFile }
                        if (chosen.isNotEmpty()) onSelectFiles(chosen)
                    }
                ) {
                    Text(
                        if (isPt) "Enviar (${selectedPaths.size})"
                        else "Send (${selectedPaths.size})"
                    )
                }
            }
        }
    )
}
