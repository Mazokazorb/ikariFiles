package com.mazokazorb.ikarifiles.ui.screens

import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.model.*
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.ui.graphics.luminance

// === FOLDER DIFF & SYNC ===
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderCompareScreen(
    isPt: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val root = Environment.getExternalStorageDirectory().absolutePath
    var pathA by remember { mutableStateOf("$root/Download") }
    var pathB by remember { mutableStateOf("$root/Documents") }
    var diffs by remember { mutableStateOf<List<FolderDiffItem>>(emptyList()) }
    var pickingTarget by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var recursive by remember { mutableStateOf(true) }
    var useSha256 by remember { mutableStateOf(false) }

    fun compare() {
        scope.launch {
            loading = true
            diffs = withContext(Dispatchers.IO) {
                val dirA = File(pathA)
                val dirB = File(pathB)
                val mapA = if (dirA.exists()) {
                    if (recursive) dirA.walkTopDown().maxDepth(4).filter { it.isFile }.associateBy { it.relativeTo(dirA).path }
                    else dirA.listFiles()?.filter { it.isFile }?.associateBy { it.name }.orEmpty()
                } else emptyMap()
                val mapB = if (dirB.exists()) {
                    if (recursive) dirB.walkTopDown().maxDepth(4).filter { it.isFile }.associateBy { it.relativeTo(dirB).path }
                    else dirB.listFiles()?.filter { it.isFile }?.associateBy { it.name }.orEmpty()
                } else emptyMap()
                val allKeys = (mapA.keys + mapB.keys).sorted()
                allKeys.map { k ->
                    val a = mapA[k]
                    val b = mapB[k]
                    val status = when {
                        a != null && b == null -> DiffStatus.ONLY_A
                        a == null && b != null -> DiffStatus.ONLY_B
                        a != null && b != null && a.length() == b.length() && (!useSha256 || runCatching { FormatUtils.computeHash(a) == FormatUtils.computeHash(b) }.getOrDefault(false)) -> DiffStatus.IDENTICAL
                        else -> DiffStatus.DIFFERENT
                    }
                    FolderDiffItem(k, a, b, status)
                }
            }
            loading = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
                title = { Text(if (isPt) "Comparador de Pastas" else "Folder Diff & Sync", fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(value = pathA, onValueChange = { pathA = it }, label = { Text(if (isPt) "Pasta A" else "Folder A") }, singleLine = true, modifier = Modifier.fillMaxWidth(), trailingIcon = { IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { pickingTarget = "A" }) { Icon(Icons.Rounded.FolderOpen, null) } })
            OutlinedTextField(value = pathB, onValueChange = { pathB = it }, label = { Text(if (isPt) "Pasta B" else "Folder B") }, singleLine = true, modifier = Modifier.fillMaxWidth(), trailingIcon = { IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { pickingTarget = "B" }) { Icon(Icons.Rounded.FolderOpen, null) } })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = recursive, onClick = { recursive = !recursive }, label = { Text(if (isPt) "Recursivo" else "Recursive", fontSize = 11.sp) })
                FilterChip(selected = useSha256, onClick = { useSha256 = !useSha256 }, label = { Text("SHA-256", fontSize = 11.sp) })
            }
            Button(onClick = { compare() },
                enabled = !loading,
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)).fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = IkariTeal, contentColor = MaterialTheme.colorScheme.onPrimary)
            ) {
                Icon(Icons.AutoMirrored.Rounded.CompareArrows, null)
                Spacer(Modifier.width(6.dp))
                Text(if (isPt) "Comparar pastas" else "Compare folders", fontWeight = FontWeight.Bold)
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(diffs, key = { it.relativePath }) { d ->
                    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                    val (label, col) = when (d.status) {
                        DiffStatus.ONLY_A -> (if (isPt) "Só em A" else "Only A") to IkariTeal
                        DiffStatus.ONLY_B -> (if (isPt) "Só em B" else "Only B") to if (isDarkSurface) Color(0xFF4FC3F7) else Color(0xFF0284C7)
                        DiffStatus.DIFFERENT -> (if (isPt) "Diferente" else "Changed") to if (isDarkSurface) Color(0xFFFFB74D) else Color(0xFFB45309)
                        DiffStatus.IDENTICAL -> (if (isPt) "Igual" else "Same") to MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                        Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(d.relativePath, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                                Text(label, fontSize = 11.sp, color = col)
                            }
                            if (d.status == DiffStatus.ONLY_A || d.status == DiffStatus.DIFFERENT) {
                                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                                    d.fileA?.let { src ->
                                        val dst = File(pathB, src.name)
                                        dst.parentFile?.mkdirs()
                                        src.copyTo(dst, overwrite = true)
                                        Toast.makeText(context, "A → B", Toast.LENGTH_SHORT).show()
                                        compare()
                                    }
                                }) { Text("A→B", fontSize = 11.sp) }
                            }
                            if (d.status == DiffStatus.ONLY_B) {
                                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                                    d.fileB?.let { src ->
                                        val dst = File(pathA, src.name)
                                        dst.parentFile?.mkdirs()
                                        src.copyTo(dst, overwrite = true)
                                        Toast.makeText(context, "B → A", Toast.LENGTH_SHORT).show()
                                        compare()
                                    }
                                }) { Text("B→A", fontSize = 11.sp) }
                            }
                        }
                    }
                }
            }
        }
    }

    pickingTarget?.let { target ->
        var browseDir by remember(target) {
            val init = File(if (target == "A") pathA else pathB)
            mutableStateOf(if (init.exists() && init.isDirectory) init else Environment.getExternalStorageDirectory())
        }
        val subDirs = remember(browseDir) {
            browseDir.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }?.sortedBy { it.name.lowercase() }.orEmpty()
        }
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { pickingTarget = null },
            title = { Text(if (isPt) "Escolher Pasta $target" else "Pick Folder $target") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), enabled = browseDir.parentFile?.canRead() == true, onClick = { browseDir.parentFile?.let { browseDir = it } }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, null)
                        }
                        Text(browseDir.absolutePath, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    }
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)) {
                        items(subDirs, key = { it.absolutePath }) { d ->
                            ListItem(
                                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp), focusScale = 1.02f).clickable { browseDir = d },
                                headlineContent = { Text(d.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingContent = { Icon(Icons.Rounded.Folder, null, tint = IkariTeal) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                    if (target == "A") pathA = browseDir.absolutePath else pathB = browseDir.absolutePath
                    pickingTarget = null
                }) { Text(if (isPt) "Usar esta pasta" else "Select folder") }
            },
            dismissButton = { TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { pickingTarget = null }) { Text(if (isPt) "Cancelar" else "Cancel") } }
        )
    }
}

