package com.mazokazorb.ikarifiles.ui.screens

import androidx.activity.compose.BackHandler
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ShortText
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
import com.mazokazorb.ikarifiles.storage.StorageTools
import com.mazokazorb.ikarifiles.storage.TrashManager
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// === DUPLICATE FINDER (SHA-256) ===
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicatesScreen(
    isPt: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var groups by remember { mutableStateOf<List<DuplicateGroup>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var scannedCount by remember { mutableIntStateOf(0) }
    var hasRun by remember { mutableStateOf(false) }
    var selectedToDelete by remember { mutableStateOf<Set<String>>(emptySet()) }
    var onlyThreePlus by remember { mutableStateOf(false) }
    var expandedHashes by remember { mutableStateOf<Set<String>>(emptySet()) }
    var collapseThreePlusSection by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    fun runScan() {
        scope.launch {
            loading = true
            hasRun = true
            scannedCount = 0
            selectedToDelete = emptySet()
            expandedHashes = emptySet()
            groups = withContext(Dispatchers.IO) {
                StorageTools.findDuplicates { scannedCount = it }
            }
            loading = false
        }
    }

    fun applyGlobalRule(selector: (DuplicateGroup) -> String?) {
        val next = mutableSetOf<String>()
        groups.forEach { g ->
            val keep = selector(g)
            g.files.forEach { f ->
                if (f.absolutePath != keep) next.add(f.absolutePath)
            }
        }
        selectedToDelete = next
    }

    val wasted = groups.sumOf { it.wastedBytes }
    val threePlusGroups = remember(groups) { groups.filter { it.files.size >= 3 } }
    val twoCopyGroups = remember(groups) { groups.filter { it.files.size == 2 } }

    BackHandler(enabled = selectedToDelete.isNotEmpty()) { selectedToDelete = emptySet() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
                title = { Text(if (isPt) "Arquivos Iguais (SHA-256)" else "Duplicates (SHA-256)", fontWeight = FontWeight.Bold) },
                actions = {
                    TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { runScan() }, enabled = !loading) {
                        Text(if (isPt) "Buscar" else "Scan")
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            if (loading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                Text("${if (isPt) "Verificando..." else "Scanning..."} ($scannedCount)")
            } else if (!hasRun) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Button(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { runScan() },
                        colors = ButtonDefaults.buttonColors(containerColor = IkariTeal, contentColor = MaterialTheme.colorScheme.onPrimary)
                    ) {
                        Icon(Icons.Rounded.FileCopy, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (isPt) "Calcular arquivos duplicados" else "Scan for duplicates", fontWeight = FontWeight.Bold)
                    }
                }
            } else if (groups.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (isPt) "Nenhum arquivo duplicado encontrado!" else "No duplicate files found!")
                }
            } else {
                if (selectedToDelete.isNotEmpty()) {
                    Button(onClick = { showDeleteDialog = true },
                        modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)).fillMaxWidth().padding(bottom = 8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text(if (isPt) "Excluir selecionados (${selectedToDelete.size})" else "Delete selected (${selectedToDelete.size})")
                    }
                }

                // === GLOBAL ONE-TAP SELECTION BAR ===
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { applyGlobalRule { g -> g.files.minByOrNull { it.absolutePath.length }?.absolutePath } },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ShortText, null, modifier = Modifier.size(16.dp), tint = IkariTeal)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (isPt) "Manter menor caminho (todos)" else "Keep shortest path (all)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { applyGlobalRule { g -> g.files.minByOrNull { it.lastModified() }?.absolutePath } },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(if (isPt) "+Antigo (todos)" else "Oldest (all)", fontSize = 11.sp, maxLines = 1)
                    }
                    OutlinedButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { applyGlobalRule { g -> g.files.maxByOrNull { it.lastModified() }?.absolutePath } },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(if (isPt) "+Novo (todos)" else "Newest (all)", fontSize = 11.sp, maxLines = 1)
                    }
                    if (selectedToDelete.isNotEmpty()) {
                        TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { selectedToDelete = emptySet() }) {
                            Text(if (isPt) "Limpar" else "Clear", fontSize = 11.sp)
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${groups.size} ${if (isPt) "grupos • Desperdiçado:" else "groups • Wasted:"} ${FormatUtils.formatBytes(wasted)}",
                        fontWeight = FontWeight.Bold,
                        color = IkariTeal,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (threePlusGroups.isNotEmpty()) {
                        FilterChip(
                        modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
                            selected = onlyThreePlus,
                            onClick = { onlyThreePlus = !onlyThreePlus },
                            label = {
                                Text(
                                    if (isPt) "3+ cópias (${threePlusGroups.size})" else "3+ copies (${threePlusGroups.size})",
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Grouped section for 3+ copies (collapsible!)
                    if (threePlusGroups.isNotEmpty()) {
                        item(key = "header_3plus") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tvFocusHighlight(RoundedCornerShape(12.dp))
                                    .clickable { collapseThreePlusSection = !collapseThreePlusSection }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        if (isPt) "3 ou mais cópias (${threePlusGroups.size} grupos • ${FormatUtils.formatBytes(threePlusGroups.sumOf { it.wastedBytes })})"
                                        else "3+ copies (${threePlusGroups.size} groups • ${FormatUtils.formatBytes(threePlusGroups.sumOf { it.wastedBytes })})",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(
                                        if (collapseThreePlusSection) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                                        contentDescription = null
                                    )
                                }
                            }
                        }

                        if (!collapseThreePlusSection) {
                            items(threePlusGroups, key = { "3p_${it.hash}" }) { g ->
                                val isExpanded = g.hash in expandedHashes
                                DuplicateGroupCard(
                                    group = g,
                                    isPt = isPt,
                                    selectedToDelete = selectedToDelete,
                                    isExpanded = isExpanded,
                                    onToggleExpand = {
                                        expandedHashes = if (isExpanded) expandedHashes - g.hash else expandedHashes + g.hash
                                    },
                                    onSelectionChange = { selectedToDelete = it }
                                )
                            }
                        }
                    }

                    if (!onlyThreePlus && twoCopyGroups.isNotEmpty()) {
                        if (threePlusGroups.isNotEmpty()) {
                            item(key = "header_2x") {
                                Text(
                                    if (isPt) "2 cópias (${twoCopyGroups.size} grupos)" else "2 copies (${twoCopyGroups.size} groups)",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                                )
                            }
                        }
                        items(twoCopyGroups, key = { "2p_${it.hash}" }) { g ->
                            DuplicateGroupCard(
                                group = g,
                                isPt = isPt,
                                selectedToDelete = selectedToDelete,
                                isExpanded = true,
                                onToggleExpand = {},
                                onSelectionChange = { selectedToDelete = it }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(if (isPt) "Excluir ${selectedToDelete.size} duplicado(s)?" else "Delete ${selectedToDelete.size} duplicate(s)?") },
            text = {
                Text(
                    if (isPt) "Prefere mover para a Lixeira interna ou excluir definitivamente?"
                    else "Move to internal Trash or delete permanently?"
                )
            },
            confirmButton = {
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                    val del = selectedToDelete
                    showDeleteDialog = false
                    selectedToDelete = emptySet()
                    scope.launch {
                        val moved = withContext(Dispatchers.IO) {
                            del.count { TrashManager.moveToTrash(context, java.io.File(it)) }
                        }
                        groups = groups.mapNotNull { gr ->
                            val rem = gr.files.filter { it.absolutePath !in del }
                            if (rem.size >= 2) gr.copy(files = rem) else null
                        }
                        Toast.makeText(
                            context,
                            if (isPt) "$moved movido(s) para a Lixeira!" else "$moved moved to Trash!",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }) { Text(if (isPt) "Mover p/ Lixeira" else "Move to Trash", color = IkariTeal, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                Row {
                    TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                        val del = selectedToDelete
                        showDeleteDialog = false
                        selectedToDelete = emptySet()
                        scope.launch {
                            val count = withContext(Dispatchers.IO) {
                                del.count { runCatching { java.io.File(it).delete() }.getOrDefault(false) }
                            }
                            groups = groups.mapNotNull { gr ->
                                val rem = gr.files.filter { it.absolutePath !in del }
                                if (rem.size >= 2) gr.copy(files = rem) else null
                            }
                            Toast.makeText(
                                context,
                                "$count ${if (isPt) "apagado(s)!" else "deleted!"}",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }) { Text(if (isPt) "Permanente" else "Permanent", color = MaterialTheme.colorScheme.error) }
                    TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showDeleteDialog = false }) { Text(if (isPt) "Cancelar" else "Cancel") }
                }
            }
        )
    }
}

@Composable
private fun DuplicateGroupCard(
    group: DuplicateGroup,
    isPt: Boolean,
    selectedToDelete: Set<String>,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onSelectionChange: (Set<String>) -> Unit
) {
    val isThreePlus = group.files.size >= 3
    val visibleFiles = if (!isThreePlus || isExpanded) group.files else group.files.take(2)
    val hiddenCount = (group.files.size - visibleFiles.size).coerceAtLeast(0)

    Card(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${group.files.size}x ${FormatUtils.formatBytes(group.sizeBytes)}", fontWeight = FontWeight.Bold)
                Row {
                    TextButton(
                        contentPadding = PaddingValues(horizontal = 6.dp),
                        onClick = {
                            val keep = group.files.minByOrNull { it.lastModified() }?.absolutePath
                            val del = group.files.map { it.absolutePath }.filter { it != keep }.toSet()
                            onSelectionChange((selectedToDelete - group.files.map { it.absolutePath }.toSet()) + del)
                        }
                    ) { Text(if (isPt) "+Antigo" else "Oldest", fontSize = 10.sp) }
                    TextButton(
                        contentPadding = PaddingValues(horizontal = 6.dp),
                        onClick = {
                            val keep = group.files.maxByOrNull { it.lastModified() }?.absolutePath
                            val del = group.files.map { it.absolutePath }.filter { it != keep }.toSet()
                            onSelectionChange((selectedToDelete - group.files.map { it.absolutePath }.toSet()) + del)
                        }
                    ) { Text(if (isPt) "+Novo" else "Newest", fontSize = 10.sp) }
                    TextButton(
                        contentPadding = PaddingValues(horizontal = 6.dp),
                        onClick = {
                            val keep = group.files.minByOrNull { it.absolutePath.length }?.absolutePath
                            val del = group.files.map { it.absolutePath }.filter { it != keep }.toSet()
                            onSelectionChange((selectedToDelete - group.files.map { it.absolutePath }.toSet()) + del)
                        }
                    ) { Text(if (isPt) "Menor" else "Short", fontSize = 10.sp) }
                }
            }
            visibleFiles.forEach { f ->
                val isChecked = f.absolutePath in selectedToDelete
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().tvFocusHighlight(RoundedCornerShape(12.dp)).clickable {
                        onSelectionChange(if (isChecked) selectedToDelete - f.absolutePath else selectedToDelete + f.absolutePath)
                    }
                ) {
                    Checkbox(checked = isChecked, onCheckedChange = {
                        onSelectionChange(if (it) selectedToDelete + f.absolutePath else selectedToDelete - f.absolutePath)
                    })
                    Text(
                        f.absolutePath,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            if (isThreePlus) {
                TextButton(onClick = onToggleExpand,
                    modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)).align(Alignment.End),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Icon(
                        if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (isExpanded) (if (isPt) "Recolher cópias" else "Collapse copies")
                        else (if (isPt) "Mostrar mais $hiddenCount cópia(s)" else "Show $hiddenCount more"),
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}
