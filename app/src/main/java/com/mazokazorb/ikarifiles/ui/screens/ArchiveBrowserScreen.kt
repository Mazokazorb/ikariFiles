package com.mazokazorb.ikarifiles.ui.screens

import androidx.activity.compose.BackHandler
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mazokazorb.ikarifiles.archive.ArchiveManager
import android.provider.OpenableColumns
import com.mazokazorb.ikarifiles.archive.ArchiveSplitHelper
import com.mazokazorb.ikarifiles.archive.ArchiveTestResult
import com.mazokazorb.ikarifiles.model.ArchiveEntryItem
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

// === ARCHIVE BROWSER WITH INLINE PREVIEW, ADD TO ZIP, SELECTIVE EXTRACT & IN-PLACE DELETE ===
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveBrowserScreen(
    path: String,
    isPt: Boolean,
    onBack: () -> Unit,
    onExtracted: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val archive = remember(path) { File(path) }
    val isZip = remember(path) { archive.extension.lowercase() in setOf("zip", "apk", "mtz") }
    var entries by remember { mutableStateOf<List<ArchiveEntryItem>>(emptyList()) }
    var selectedNames by remember { mutableStateOf<Set<String>>(emptySet()) }
    var password by remember { mutableStateOf<String?>(null) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var filterQuery by remember { mutableStateOf("") }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var previewFile by remember { mutableStateOf<File?>(null) }
    var testResult by remember { mutableStateOf<ArchiveTestResult?>(null) }
    var progressLabel by remember { mutableStateOf<String?>(null) }
    var showFolderPicker by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            val previewDir = File(context.cacheDir, "arc_preview")
            kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { runCatching { previewDir.deleteRecursively() } }
        }
    }

    fun loadArchive(pwd: String?) {
        scope.launch {
            loading = true
            errorMsg = null
            val res = withContext(Dispatchers.IO) { runCatching { ArchiveManager.listEntries(archive, pwd) } }
            loading = false
            res.onSuccess { list ->
                entries = list
                selectedNames = emptySet()
            }.onFailure { err ->
                val msg = err.localizedMessage ?: err.javaClass.simpleName
                if (msg.contains("password", true) || msg.contains("encrypted", true) || msg.contains("Wrong Password", true)) {
                    showPasswordDialog = true
                }
                errorMsg = msg
            }
        }
    }

    var showAddFilePicker by remember { mutableStateOf(false) }

    LaunchedEffect(path) { loadArchive(password) }

    val filtered = remember(entries, filterQuery) {
        if (filterQuery.isBlank()) entries
        else entries.filter { it.name.contains(filterQuery, ignoreCase = true) }
    }

    BackHandler(enabled = selectedNames.isNotEmpty()) { selectedNames = emptySet() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
                title = {
                    Column {
                        Text(archive.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(
                            if (selectedNames.isNotEmpty()) "${selectedNames.size} ${if (isPt) "selecionado(s)" else "selected"}"
                            else "${entries.size} ${if (isPt) "itens" else "items"} • ${FormatUtils.formatBytes(archive.length())}",
                            fontSize = 11.sp,
                            color = if (selectedNames.isNotEmpty()) IkariTeal else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (isZip) {
                        IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { showAddFilePicker = true }) {
                            Icon(Icons.Rounded.AddCircleOutline, contentDescription = "Add to ZIP", tint = IkariTeal)
                        }
                    }
                    IconButton(
                        enabled = !busy && !loading && errorMsg == null,
                        onClick = {
                            scope.launch {
                                busy = true
                                val res = withContext(Dispatchers.IO) {
                                    runCatching { ArchiveManager.testArchive(archive, password) { entryName -> progressLabel = entryName } }
                                }
                                busy = false
                                progressLabel = null
                                res.onSuccess { testResult = it }.onFailure { err ->
                                    Toast.makeText(context, err.localizedMessage ?: "Erro", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    ) {
                        Icon(
                            Icons.Rounded.VerifiedUser,
                            contentDescription = if (isPt) "Testar integridade" else "Test integrity",
                            tint = IkariTeal
                        )
                    }
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { showPasswordDialog = true }) { Icon(Icons.Rounded.Key, null) }
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = {
                        selectedNames = if (selectedNames.size == filtered.size && filtered.isNotEmpty()) emptySet()
                        else filtered.map { it.name }.toSet()
                    }) { Icon(Icons.Rounded.SelectAll, null) }
                }
            )
        },
        bottomBar = {
            if (errorMsg == null && entries.isNotEmpty()) {
                Surface(tonalElevation = 4.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (selectedNames.isNotEmpty()) {
                            OutlinedButton(onClick = { showDeleteConfirm = true },
                                enabled = !busy,
                                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)).weight(1f),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                            ) {
                                Icon(Icons.Rounded.Delete, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isPt) "Excluir (${selectedNames.size})" else "Delete", maxLines = 1, fontSize = 12.sp)
                            }
                            Button(onClick = {
                                    busy = true
                                    val dest = File(archive.parentFile, ArchiveSplitHelper.suggestedExtractFolderName(archive.name))
                                    val sel = selectedNames
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) { runCatching { ArchiveManager.extract(archive, dest, sel, password) { entryName -> progressLabel = entryName } } }
                                        busy = false
                                        progressLabel = null
                                        Toast.makeText(context, if (res.isSuccess) "${sel.size} extraído(s)!" else (res.exceptionOrNull()?.localizedMessage ?: "Erro"), Toast.LENGTH_LONG).show()
                                        if (res.isSuccess) onExtracted(dest.absolutePath)
                                    }
                                },
                                enabled = !busy,
                                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)).weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = IkariTeal, contentColor = MaterialTheme.colorScheme.onPrimary)
                            ) {
                                Icon(Icons.Rounded.Unarchive, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isPt) "Extrair (${selectedNames.size})" else "Extract", maxLines = 1, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        } else {
                            OutlinedButton(onClick = { showFolderPicker = true },
                                enabled = !busy,
                                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)).weight(1f)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.DriveFileMove, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isPt) "Extrair em..." else "Extract to...", maxLines = 1, fontSize = 12.sp)
                            }
                            Button(onClick = {
                                    busy = true
                                    val dest = File(archive.parentFile, ArchiveSplitHelper.suggestedExtractFolderName(archive.name))
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) { runCatching { ArchiveManager.extract(archive, dest, null, password) { entryName -> progressLabel = entryName } } }
                                        busy = false
                                        progressLabel = null
                                        Toast.makeText(context, if (res.isSuccess) "Tudo extraído em ${dest.name}" else (res.exceptionOrNull()?.localizedMessage ?: "Erro"), Toast.LENGTH_LONG).show()
                                        if (res.isSuccess) onExtracted(dest.absolutePath)
                                    }
                                },
                                enabled = !busy,
                                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)).weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = IkariTeal, contentColor = MaterialTheme.colorScheme.onPrimary)
                            ) {
                                Icon(Icons.Rounded.Unarchive, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isPt) "Extrair tudo" else "Extract all", maxLines = 1, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (loading || busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                progressLabel?.let { lbl ->
                    Text(
                        lbl,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = IkariTeal,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
                    )
                }
            }
            if (entries.isNotEmpty()) {
                OutlinedTextField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    placeholder = { Text(if (isPt) "Filtrar arquivos dentro do pacote..." else "Filter inside archive...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            errorMsg?.let { err ->
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(err, color = MaterialTheme.colorScheme.error)
                        OutlinedButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showPasswordDialog = true }) {
                            Icon(Icons.Rounded.Key, null); Spacer(Modifier.width(6.dp)); Text(if (isPt) "Tentar com senha" else "Try password")
                        }
                    }
                }
            } ?: LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(filtered, key = { it.name }) { e ->
                    val isSel = e.name in selectedNames
                    val ext = e.name.substringAfterLast('.', "").lowercase()
                    val canPreview = !e.isDirectory && ext in setOf("jpg", "jpeg", "png", "webp", "txt", "md", "json", "xml", "html", "kt", "java", "py", "js", "csv", "log")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusHighlight(RoundedCornerShape(12.dp))
                            .background(if (isSel) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f) else Color.Transparent)
                            .clickable {
                                if (canPreview && selectedNames.isEmpty()) {
                                    // Preview directly without extracting everything!
                                    scope.launch {
                                        busy = true
                                        val tmpDir = File(context.cacheDir, "arc_preview").apply { deleteRecursively(); mkdirs() }
                                        val res = withContext(Dispatchers.IO) {
                                            runCatching {
                                                ArchiveManager.extract(archive, tmpDir, setOf(e.name), password)
                                                File(tmpDir, e.name)
                                            }
                                        }
                                        busy = false
                                        res.getOrNull()?.takeIf { it.exists() }?.let { previewFile = it }
                                    }
                                } else {
                                    selectedNames = if (isSel) selectedNames - e.name else selectedNames + e.name
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(modifier = Modifier.tvFocusHighlight(CircleShape), checked = isSel, onCheckedChange = { selectedNames = if (it) selectedNames + e.name else selectedNames - e.name })
                        Icon(if (e.isDirectory) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.InsertDriveFile, null, tint = if (e.isDirectory) IkariTeal else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(e.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            if (!e.isDirectory && e.sizeBytes >= 0) {
                                Text(FormatUtils.formatBytes(e.sizeBytes), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (canPreview) {
                            Icon(Icons.Rounded.Visibility, contentDescription = "Preview", tint = IkariTeal, modifier = Modifier.size(18.dp))
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f))
                }
            }
        }
    }

    // Inline Archive Entry Preview Dialog
    previewFile?.let { pf ->
        val ext = pf.extension.lowercase()
        val isImg = ext in setOf("jpg", "jpeg", "png", "webp")
        Dialog(onDismissRequest = { previewFile = null }) {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(pf.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (isImg) {
                        val bmp by produceState<android.graphics.Bitmap?>(initialValue = null, pf) {
                            value = withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(pf.absolutePath) }.getOrNull() }
                        }
                        bmp?.let {
                            Image(bitmap = it.asImageBitmap(), contentDescription = pf.name, modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp), contentScale = ContentScale.Fit)
                        }
                    } else {
                        val txt by produceState(initialValue = "", pf) {
                            value = withContext(Dispatchers.IO) { runCatching { pf.readText().take(8000) }.getOrDefault("") }
                        }
                        Text(txt, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()))
                    }
                    TextButton(onClick = { previewFile = null }, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)).align(Alignment.End)) { Text("Fechar") }
                }
            }
        }
    }

    if (showPasswordDialog) {
        var pwdText by remember { mutableStateOf(password ?: "") }
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { showPasswordDialog = false },
            title = { Text(if (isPt) "Senha do arquivo" else "Archive password") },
            text = { OutlinedTextField(value = pwdText, onValueChange = { pwdText = it }, singleLine = true) },
            confirmButton = {
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { password = pwdText.ifBlank { null }; showPasswordDialog = false; loadArchive(password) }) { Text("OK") }
            },
            dismissButton = { TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showPasswordDialog = false }) { Text(if (isPt) "Cancelar" else "Cancel") } }
        )
    }

    testResult?.let { tr ->
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { testResult = null },
            title = {
                Text(
                    if (tr.allOk) (if (isPt) "Integridade OK" else "Integrity OK")
                    else (if (isPt) "Falha de integridade" else "Integrity errors")
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (isPt) "${tr.okFiles} de ${tr.totalFiles} arquivo(s) verificado(s) sem erro."
                        else "${tr.okFiles} of ${tr.totalFiles} file(s) verified without errors."
                    )
                    if (tr.failedEntries.isNotEmpty()) {
                        Text(
                            (if (isPt) "Com erro: " else "Failed: ") + tr.failedEntries.take(8).joinToString(", "),
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 12.sp
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { testResult = null }) { Text("OK") }
            }
        )
    }

    if (showFolderPicker) {
        FolderPickerDialog(
            initialDir = archive.parentFile ?: File("/"),
            isPt = isPt,
            onDismiss = { showFolderPicker = false },
            onSelect = { chosenDir ->
                showFolderPicker = false
                busy = true
                val sel = selectedNames.takeIf { it.isNotEmpty() }
                scope.launch {
                    val res = withContext(Dispatchers.IO) {
                        runCatching {
                            ArchiveManager.extract(archive, chosenDir, sel, password) { entryName ->
                                progressLabel = entryName
                            }
                        }
                    }
                    busy = false
                    progressLabel = null
                    Toast.makeText(
                        context,
                        if (res.isSuccess) (if (isPt) "Extraído em ${chosenDir.name}" else "Extracted to ${chosenDir.name}")
                        else (res.exceptionOrNull()?.localizedMessage ?: "Erro"),
                        Toast.LENGTH_LONG
                    ).show()
                    if (res.isSuccess) onExtracted(chosenDir.absolutePath)
                }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(if (isPt) "Excluir ${selectedNames.size} item(ns)?" else "Delete ${selectedNames.size}?") },
            confirmButton = {
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                    showDeleteConfirm = false
                    busy = true
                    val toDel = selectedNames
                    scope.launch {
                        val res = withContext(Dispatchers.IO) { runCatching { ArchiveManager.deleteEntries(archive, toDel, password) } }
                        busy = false
                        if (res.isSuccess) {
                            Toast.makeText(context, if (isPt) "Removido(s)!" else "Removed!", Toast.LENGTH_SHORT).show()
                            loadArchive(password)
                        } else {
                            Toast.makeText(context, res.exceptionOrNull()?.localizedMessage ?: "Erro", Toast.LENGTH_LONG).show()
                        }
                    }
                }) { Text(if (isPt) "Excluir" else "Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showDeleteConfirm = false }) { Text(if (isPt) "Cancelar" else "Cancel") } }
        )
    }

    if (showAddFilePicker && isZip) {
        LocalFilePickerDialog(
            isPt = isPt,
            title = if (isPt) "Adicionar arquivo ao ZIP" else "Add file to ZIP",
            multiSelect = true,
            onSelectFiles = { files ->
                showAddFilePicker = false
                scope.launch {
                    busy = true
                    val res = withContext(Dispatchers.IO) {
                        runCatching { ArchiveManager.addFilesToZip(archive, files, password) }
                    }
                    busy = false
                    if (res.isSuccess) {
                        Toast.makeText(context, if (isPt) "Adicionado(s) ao ZIP!" else "Added to ZIP!", Toast.LENGTH_SHORT).show()
                        loadArchive(password)
                    } else {
                        Toast.makeText(context, res.exceptionOrNull()?.localizedMessage ?: "Erro", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDismiss = { showAddFilePicker = false }
        )
    }
}
