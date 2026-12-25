package com.mazokazorb.ikarifiles.ui.screens

import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.data.PrefsStore
import com.mazokazorb.ikarifiles.model.*
import com.mazokazorb.ikarifiles.storage.StorageTools
import com.mazokazorb.ikarifiles.storage.TrashManager
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import com.mazokazorb.ikarifiles.util.TransferQueueManager
import com.mazokazorb.ikarifiles.ui.components.UnifiedSearchFilterBar
import com.mazokazorb.ikarifiles.ui.components.UnifiedFilterState
import com.mazokazorb.ikarifiles.ui.components.FileConflictHelper
import com.mazokazorb.ikarifiles.ui.components.FileConflictDialog
import com.mazokazorb.ikarifiles.ui.components.ConflictResolution
import com.mazokazorb.ikarifiles.util.FormatUtils
import com.mazokazorb.ikarifiles.util.SplitApkInstaller
import com.mazokazorb.ikarifiles.util.ThumbnailLoader
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ExplorerScreen(
    initialPath: String,
    prefs: PrefsStore,
    isPt: Boolean,
    onBackHome: () -> Unit,
    onNavigate: (AppRoute) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var currentDir by remember {
        val rootDir = Environment.getExternalStorageDirectory()
        val start = if (initialPath == rootDir.absolutePath && prefs.lastExplorerPath.isNotBlank()) {
            File(prefs.lastExplorerPath).takeIf { it.exists() && it.isDirectory } ?: rootDir
        } else {
            File(initialPath).takeIf { it.exists() && it.isDirectory } ?: rootDir
        }
        mutableStateOf(start)
    }
    val tabPaths = remember { mutableStateListOf(currentDir.absolutePath) }
    var activeTabIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(currentDir) {
        if (activeTabIndex in tabPaths.indices) {
            tabPaths[activeTabIndex] = currentDir.absolutePath
        }
        prefs.lastExplorerPath = currentDir.absolutePath
    }
    var entries by remember { mutableStateOf<List<FileEntry>>(emptyList()) }
    var folderSizes by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var calculatingSizes by remember { mutableStateOf(false) }
    var showHidden by remember { mutableStateOf(prefs.showHiddenFiles) }
    var sortBy by remember { mutableStateOf(SortBy.NAME) }
    var sortAscending by remember { mutableStateOf(true) }
    var showSortDialog by remember { mutableStateOf(false) }
    var viewMode by remember { mutableStateOf(ViewMode.LIST) }
    var searchQuery by remember { mutableStateOf("") }
    var showSearch by remember { mutableStateOf(false) }
    var filterState by remember { mutableStateOf(UnifiedFilterState()) }
    var recentQueries by remember { mutableStateOf(prefs.recentSearchQueries) }
    var pendingConflict by remember { mutableStateOf<Triple<File, (ConflictResolution, Boolean) -> Unit, () -> Unit>?>(null) }
    var globalSearch by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    var favorites by remember { mutableStateOf(prefs.favorites) }
    var fileTags by remember { mutableStateOf(prefs.fileTags) }

    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    val clipboardPaths = ExplorerClipboard.paths
    val clipboardCut = ExplorerClipboard.isCut

    var showCreateDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<FileEntry?>(null) }
    var showBatchRenameDialog by remember { mutableStateOf(false) }
    var showSelectionMoreMenu by remember { mutableStateOf(false) }
    var tagTarget by remember { mutableStateOf<FileEntry?>(null) }
    var infoTarget by remember { mutableStateOf<FileEntry?>(null) }
    var showCompressDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    fun reload() {
        val raw = if (globalSearch && searchQuery.length >= 2) {
            runCatching {
                currentDir.walkTopDown().maxDepth(5)
                    .filter { it != currentDir && it.name.contains(searchQuery, ignoreCase = true) }
                    .take(150).toList()
            }.getOrDefault(emptyList())
        } else {
            runCatching { currentDir.listFiles()?.toList().orEmpty() }.getOrDefault(emptyList())
        }
        val mapped = raw
            .filter { showHidden || (!it.isHidden && !it.name.startsWith(".")) }
            .filter {
                filterState.matches(
                    name = it.name,
                    isDirectory = it.isDirectory,
                    sizeBytes = if (it.isFile) it.length() else 0L,
                    lastModifiedMs = it.lastModified()
                )
            }
            .map { f ->
                FileEntry(
                    file = f,
                    sizeBytes = if (f.isDirectory) folderSizes[f.absolutePath] ?: -1L else f.length(),
                    childCount = if (f.isDirectory) runCatching { f.list()?.size ?: 0 }.getOrDefault(0) else -1
                )
            }
        entries = when {
            viewMode == ViewMode.SIZE_MAP -> mapped.sortedByDescending { it.sizeBytes }
            else -> {
                val cmp: Comparator<FileEntry> = when (sortBy) {
                    SortBy.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                    SortBy.SIZE -> compareBy { it.sizeBytes }
                    SortBy.DATE -> compareBy { it.lastModified }
                    SortBy.TYPE -> compareBy<FileEntry, String>(String.CASE_INSENSITIVE_ORDER) { it.file.extension }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                }
                val finalCmp = if (sortAscending) cmp else cmp.reversed()
                mapped.sortedWith(compareBy<FileEntry> { !it.isDirectory }.then(finalCmp))
            }
        }
    }

    LaunchedEffect(currentDir, showHidden, sortBy, sortAscending, viewMode, searchQuery, filterState, globalSearch, folderSizes) {
        reload()
    }

    LaunchedEffect(currentDir, showHidden) {
        val dirs = withContext(Dispatchers.IO) {
            runCatching {
                currentDir.listFiles()
                    ?.filter { it.isDirectory && (showHidden || (!it.isHidden && !it.name.startsWith("."))) }
                    ?.filter { it.absolutePath !in folderSizes }
                    .orEmpty()
            }.getOrDefault(emptyList())
        }
        if (dirs.isNotEmpty()) {
            calculatingSizes = true
            for (d in dirs) {
                val size = withContext(Dispatchers.IO) {
                    runCatching { StorageTools.calculateFolderSize(d, 6) }.getOrDefault(-1L)
                }
                if (size >= 0L) {
                    folderSizes = folderSizes + (d.absolutePath to size)
                }
            }
            calculatingSizes = false
        }
    }

    val totalDirBytes = remember(entries) {
        entries.sumOf { it.sizeBytes.coerceAtLeast(0L) }.coerceAtLeast(1L)
    }

    val rootStorageDir = remember { Environment.getExternalStorageDirectory() }
    val rootStorageCanonical = remember { runCatching { rootStorageDir.canonicalPath }.getOrElse { rootStorageDir.absolutePath } }
    fun isAtStorageRoot(dir: File): Boolean =
        ExplorerPathRules.isAtStorageRoot(dir, rootStorageCanonical)

    fun navigateUpOrRoot() {
        if (isAtStorageRoot(currentDir)) {
            onBackHome()
            return
        }
        currentDir = ExplorerPathRules.resolveParentOrRoot(currentDir, rootStorageDir, rootStorageCanonical)
    }

    BackHandler {
        when {
            selectedPaths.isNotEmpty() -> selectedPaths = emptySet()
            showSearch -> {
                showSearch = false
                searchQuery = ""
            }
            else -> navigateUpOrRoot()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        topBar = {
            if (selectedPaths.isNotEmpty()) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { selectedPaths = emptySet() }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear")
                        }
                    },
                    title = { Text("${selectedPaths.size}", fontWeight = FontWeight.Bold) },
                    actions = {
                        IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = {
                            selectedPaths = if (selectedPaths.size == entries.size) emptySet()
                            else entries.map { it.path }.toSet()
                        }) { Icon(Icons.Rounded.SelectAll, contentDescription = "Select All") }
                        IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = {
                            ExplorerClipboard.paths = selectedPaths.map { File(it) }
                            ExplorerClipboard.isCut = false
                            selectedPaths = emptySet()
                            Toast.makeText(context, if (isPt) "Copiado!" else "Copied!", Toast.LENGTH_SHORT).show()
                        }) { Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy") }
                        IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = {
                            ExplorerClipboard.paths = selectedPaths.map { File(it) }
                            ExplorerClipboard.isCut = true
                            selectedPaths = emptySet()
                            Toast.makeText(context, if (isPt) "Recortado!" else "Cut!", Toast.LENGTH_SHORT).show()
                        }) { Icon(Icons.Rounded.ContentCut, contentDescription = "Cut") }
                        IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { showDeleteConfirm = true }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                        }
                        Box {
                            IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { showSelectionMoreMenu = true }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = if (isPt) "Mais ações" else "More actions")
                            }
                            DropdownMenu(expanded = showSelectionMoreMenu, onDismissRequest = { showSelectionMoreMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text(if (isPt) "Renomear em lote" else "Batch rename") },
                                    leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) },
                                    onClick = { showSelectionMoreMenu = false; showBatchRenameDialog = true }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (isPt) "Copiar caminho(s)" else "Copy path(s)") },
                                    leadingIcon = { Icon(Icons.Rounded.Link, null) },
                                    onClick = {
                                        showSelectionMoreMenu = false
                                        val joined = selectedPaths.joinToString("\n")
                                        FormatUtils.copyToClipboard(
                                            context,
                                            "Paths",
                                            joined,
                                            if (isPt) (if (selectedPaths.size == 1) "Caminho copiado!" else "${selectedPaths.size} caminhos copiados!")
                                            else (if (selectedPaths.size == 1) "Path copied!" else "${selectedPaths.size} paths copied!")
                                        )
                                        selectedPaths = emptySet()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (isPt) "Compactar" else "Compress") },
                                    leadingIcon = { Icon(Icons.Rounded.FolderZip, null) },
                                    onClick = { showSelectionMoreMenu = false; showCompressDialog = true }
                                )
                            }
                        }
                    }
                )
            } else {
                TopAppBar(
                    navigationIcon = {
                        IconButton(
                            modifier = Modifier.tvFocusHighlight(CircleShape),
                            onClick = { navigateUpOrRoot() }
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    },
                    title = {
                        Column {
                            Text(
                                currentDir.name.ifBlank { "/" },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Text(
                                currentDir.absolutePath,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(6.dp), focusScale = 1.03f).clickable {
                                    FormatUtils.copyToClipboard(
                                        context,
                                        "Folder Path",
                                        currentDir.absolutePath,
                                        if (isPt) "Caminho da pasta copiado!" else "Folder path copied!"
                                    )
                                }
                            )
                        }
                    },
                    actions = {
                        val isFav = currentDir.absolutePath in favorites
                        IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = {
                            favorites = prefs.toggleFavorite(currentDir.absolutePath)
                            Toast.makeText(
                                context,
                                if (!isFav) (if (isPt) "Adicionado aos favoritos!" else "Starred!")
                                else (if (isPt) "Removido dos favoritos" else "Unstarred"),
                                Toast.LENGTH_SHORT
                            ).show()
                        }) {
                            Icon(
                                if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                contentDescription = "Star folder",
                                tint = if (isFav) Color(0xFFFFB74D) else LocalContentColor.current
                            )
                        }
                        IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = {
                            viewMode = when (viewMode) { ViewMode.LIST -> ViewMode.GRID; ViewMode.GRID -> ViewMode.SIZE_MAP; ViewMode.SIZE_MAP -> ViewMode.LIST }
                        }) {
                            Icon(
                                when (viewMode) { ViewMode.LIST -> Icons.Rounded.GridView; ViewMode.GRID -> Icons.Rounded.DataUsage; ViewMode.SIZE_MAP -> Icons.AutoMirrored.Rounded.FormatListBulleted },
                                contentDescription = "Size mode",
                                tint = if (viewMode == ViewMode.SIZE_MAP) IkariTeal else LocalContentColor.current
                            )
                        }
                        IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { showSearch = !showSearch }) {
                            Icon(Icons.Rounded.Search, contentDescription = "Search")
                        }
                        Box {
                            IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { showMoreMenu = true }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "More")
                            }
                            DropdownMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false },
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                DropdownMenuItem(
                                    text = { Text(if (isPt) "Nova pasta" else "New folder", color = MaterialTheme.colorScheme.onSurface) },
                                    onClick = { showCreateDialog = true; showMoreMenu = false }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (isPt) "Ordenar por..." else "Sort by...", color = MaterialTheme.colorScheme.onSurface) },
                                    onClick = { showSortDialog = true; showMoreMenu = false }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (isPt) "Selecionar tudo" else "Select all", color = MaterialTheme.colorScheme.onSurface) },
                                    onClick = { selectedPaths = entries.map { it.path }.toSet(); showMoreMenu = false }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (isPt) "Atualizar" else "Refresh", color = MaterialTheme.colorScheme.onSurface) },
                                    onClick = { folderSizes = emptyMap(); reload(); showMoreMenu = false }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (showHidden) (if (isPt) "Não mostrar arquivos ocultos" else "Hide hidden files")
                                            else (if (isPt) "Mostrar arquivos ocultos" else "Show hidden files"),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    onClick = { showHidden = !showHidden; prefs.showHiddenFiles = showHidden; showMoreMenu = false }
                                )
                            }
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (clipboardPaths.isNotEmpty()) {
                    ExtendedFloatingActionButton(
                        onClick = {
                            val itemsToPaste = clipboardPaths.toList()
                            val isCut = clipboardCut
                            val destDir = currentDir
                            val opLabel = if (isCut) (if (isPt) "Movendo" else "Moving") else (if (isPt) "Copiando" else "Copying")
                            scope.launch {
                                if (!isCut) {
                                    val requiredBytes = withContext(Dispatchers.IO) {
                                        itemsToPaste.sumOf { f ->
                                            if (f.isFile) f.length()
                                            else runCatching {
                                                f.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                                            }.getOrDefault(0L)
                                        }
                                    }
                                    if (!FileConflictHelper.hasEnoughSpace(destDir, requiredBytes)) {
                                        Toast.makeText(
                                            context,
                                            if (isPt) "Espaço livre insuficiente nesta pasta!" else "Not enough free space in this folder!",
                                            Toast.LENGTH_LONG
                                        ).show()
                                        return@launch
                                    }
                                }
                                val movedPairs = mutableListOf<Pair<File, File>>()
                                TransferQueueManager.enqueue(
                                    label = "$opLabel ${itemsToPaste.size} item(ns)",
                                    totalBytes = itemsToPaste.size.toLong()
                                ) { onProgress, cancelFlag ->
                                    var applyAllResolution: ConflictResolution? = null
                                    itemsToPaste.forEachIndexed { idx, srcFile ->
                                        if (cancelFlag.get()) return@enqueue
                                        var target = File(destDir, srcFile.name)
                                        if (target.exists() && runCatching { target.canonicalPath != srcFile.canonicalPath }.getOrDefault(true)) {
                                            val chosen = applyAllResolution ?: run {
                                                val deferred = CompletableDeferred<Pair<ConflictResolution, Boolean>>()
                                                withContext(Dispatchers.Main) {
                                                    pendingConflict = Triple(
                                                        srcFile,
                                                        { res, all ->
                                                            pendingConflict = null
                                                            deferred.complete(res to all)
                                                        },
                                                        {
                                                            pendingConflict = null
                                                            deferred.cancel()
                                                        }
                                                    )
                                                }
                                                val (res, all) = runCatching { deferred.await() }.getOrNull()
                                                    ?: return@enqueue
                                                if (all) applyAllResolution = res
                                                res
                                            }
                                            when (chosen) {
                                                ConflictResolution.SKIP -> {
                                                    onProgress((idx + 1).toLong())
                                                    return@forEachIndexed
                                                }
                                                ConflictResolution.KEEP_BOTH -> target = FileConflictHelper.uniqueTarget(destDir, srcFile.name)
                                                ConflictResolution.REPLACE -> Unit
                                            }
                                        }
                                        if (isCut) {
                                            if (srcFile.renameTo(target)) {
                                                movedPairs += srcFile to target
                                            } else if (srcFile.copyRecursively(target, true)) {
                                                runCatching { srcFile.deleteRecursively() }
                                                movedPairs += srcFile to target
                                            }
                                        } else {
                                            srcFile.copyRecursively(target, true)
                                        }
                                        onProgress((idx + 1).toLong())
                                    }
                                    scope.launch {
                                        folderSizes = folderSizes - destDir.absolutePath
                                        ExplorerClipboard.paths = emptyList()
                                        reload()
                                        if (isCut && movedPairs.isNotEmpty()) {
                                            val res = snackbarHostState.showSnackbar(
                                                message = if (isPt) "${movedPairs.size} item(ns) movido(s)" else "${movedPairs.size} item(s) moved",
                                                actionLabel = if (isPt) "Desfazer" else "Undo",
                                                duration = SnackbarDuration.Long
                                            )
                                            if (res == SnackbarResult.ActionPerformed) {
                                                withContext(Dispatchers.IO) {
                                                    movedPairs.forEach { (orig, now) ->
                                                        if (now.exists() && !orig.exists()) now.renameTo(orig)
                                                    }
                                                }
                                                reload()
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        icon = { Icon(Icons.Rounded.ContentPaste, null) },
                        text = { Text(if (isPt) "Colar (${clipboardPaths.size})" else "Paste (${clipboardPaths.size})") }
                    )
                }
                FloatingActionButton(
                    onClick = { showCreateDialog = true },
                    containerColor = IkariTeal,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "New")
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // Folder Tabs Strip (switch/copy between folders easily)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                tabPaths.forEachIndexed { idx, tabPath ->
                    val isActive = idx == activeTabIndex
                    val label = File(tabPath).name.ifBlank { "/" }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp), focusScale = 1.04f).clickable {
                            activeTabIndex = idx
                            val f = File(tabPath)
                            if (f.exists() && f.isDirectory) currentDir = f
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = if (tabPaths.size > 1) 4.dp else 10.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Folder,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                label,
                                fontSize = 11.sp,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                color = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (tabPaths.size > 1) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Close tab",
                                    modifier = Modifier
                                        .size(15.dp)
                                        .clip(CircleShape)
                                        .tvFocusHighlight(CircleShape)
                                        .clickable {
                                            tabPaths.removeAt(idx)
                                            activeTabIndex = activeTabIndex.coerceIn(0, tabPaths.lastIndex)
                                            val f = File(tabPaths[activeTabIndex])
                                            if (f.exists() && f.isDirectory) currentDir = f
                                        }
                                        .padding(1.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                if (tabPaths.size < 5) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.tvFocusHighlight(CircleShape).clickable {
                            tabPaths.add(currentDir.absolutePath)
                            activeTabIndex = tabPaths.lastIndex
                        }
                    ) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = if (isPt) "Nova aba" else "New tab",
                            modifier = Modifier.size(26.dp).padding(4.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Clickable Breadcrumb Bar + 1-tap Copy Path button
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { currentDir = rootStorageDir },
                    modifier = Modifier.size(32.dp).tvFocusHighlight(CircleShape)
                ) {
                    Icon(
                        Icons.Rounded.Home,
                        contentDescription = if (isPt) "Voltar à raiz" else "Go to root",
                        modifier = Modifier.size(18.dp),
                        tint = IkariTeal
                    )
                }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val segments = currentDir.absolutePath.split("/").filter { it.isNotBlank() }
                var acc = ""
                segments.forEachIndexed { idx, seg ->
                    acc += "/$seg"
                    val targetPath = acc
                    Text(
                        seg,
                        fontSize = 12.sp,
                        fontWeight = if (idx == segments.lastIndex) FontWeight.Bold else FontWeight.Normal,
                        color = if (idx == segments.lastIndex) IkariTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .tvFocusHighlight(RoundedCornerShape(6.dp), focusScale = 1.04f)
                            .clickable {
                                val f = File(targetPath)
                                if (f.exists() && f.isDirectory && f.canRead()) currentDir = f
                            }
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                    if (idx < segments.lastIndex) {
                        Text("›", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
                IconButton(onClick = {
                        FormatUtils.copyToClipboard(
                            context,
                            "Folder Path",
                            currentDir.absolutePath,
                            if (isPt) "Caminho da pasta copiado!" else "Folder path copied!"
                        )
                    },
                    modifier = Modifier.size(32.dp).tvFocusHighlight(CircleShape)
                ) {
                    Icon(
                        Icons.Rounded.ContentCopy,
                        contentDescription = if (isPt) "Copiar caminho da pasta" else "Copy folder path",
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (showSearch) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)),
                        selected = globalSearch,
                        onClick = { globalSearch = !globalSearch },
                        label = { Text(if (isPt) "Busca Global (subpastas)" else "Global Search", fontSize = 11.sp) }
                    )
                }
                UnifiedSearchFilterBar(
                    state = filterState,
                    isPt = isPt,
                    recentQueries = recentQueries,
                    onSubmit = { q ->
                        recentQueries = prefs.addRecentSearchQuery(q)
                    },
                    onChange = { next ->
                        filterState = next
                        searchQuery = next.query
                    },
                    onClose = {
                        showSearch = false
                        filterState = UnifiedFilterState()
                        searchQuery = ""
                    }
                )
            }

            if (viewMode == ViewMode.SIZE_MAP) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.DataUsage, null, tint = IkariTeal, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (calculatingSizes) (if (isPt) "Calculando tamanho das pastas..." else "Calculating folder sizes...")
                            else (if (isPt) "Modo Tamanho • Ordenado do maior para o menor" else "Size Mode • Largest first"),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            if (entries.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Text(if (isPt) "Pasta vazia ou sem permissão" else "Empty folder or no permission", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else if (viewMode == ViewMode.GRID) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 108.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    gridItems(entries, key = { it.path }) { item ->
                        val isSel = item.path in selectedPaths
                        val (icon, tint) = iconForFile(item.category, item.name)
                        val supportsThumb = !item.isDirectory && (item.category == FileCategory.IMAGE || item.category == FileCategory.VIDEO || item.category == FileCategory.APK)
                        var thumb by remember(item.path) { mutableStateOf(ThumbnailLoader.getCached(item.path)) }
                        LaunchedEffect(item.path, supportsThumb) {
                            if (supportsThumb && thumb == null) {
                                thumb = withContext(Dispatchers.IO) { ThumbnailLoader.load(context, item.file, item.category, 160) }
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSel) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(if (isSel) 2.dp else 0.dp, if (isSel) IkariTeal else Color.Transparent, RoundedCornerShape(12.dp))
                                .tvFocusHighlight(RoundedCornerShape(12.dp), focusScale = 1.03f)
                                .clickable {
                                    if (selectedPaths.isNotEmpty()) {
                                        selectedPaths = if (isSel) selectedPaths - item.path else selectedPaths + item.path
                                    } else if (item.isDirectory) {
                                        currentDir = item.file
                                    } else {
                                        when (item.category) {
                                            FileCategory.VIDEO -> onNavigate(AppRoute.VideoPlayer(item.path))
                                            FileCategory.AUDIO -> onNavigate(AppRoute.MusicPlayer(item.path))
                                            FileCategory.IMAGE -> onNavigate(AppRoute.ImageEditor(item.path))
                                            FileCategory.PDF -> onNavigate(AppRoute.PdfViewer(item.path))
                                            FileCategory.DOCUMENT -> if (item.file.extension.equals("epub", true)) onNavigate(AppRoute.EpubReader(item.path)) else FormatUtils.openExternal(context, item.file)
                                            FileCategory.TEXT -> onNavigate(AppRoute.TextEditor(item.path))
                                            FileCategory.ARCHIVE -> onNavigate(AppRoute.ArchiveBrowser(item.path))
                                            FileCategory.APK -> if (SplitApkInstaller.isSplitBundle(item.file)) { scope.launch(Dispatchers.IO) { SplitApkInstaller.install(context, item.file, isPt) } } else FormatUtils.installApk(context, item.file)
                                            else -> FormatUtils.openExternal(context, item.file)
                                        }
                                    }
                                }
                        ) {
                            Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(tint.copy(alpha = 0.14f))
                                        .tvFocusHighlight(RoundedCornerShape(12.dp))
                                        .clickable { selectedPaths = if (isSel) selectedPaths - item.path else selectedPaths + item.path },
                                    contentAlignment = Alignment.Center
                                ) {
                                    val gridThumb = thumb
                                    if (isSel) Icon(Icons.Rounded.Check, null, tint = IkariTeal, modifier = Modifier.size(32.dp))
                                    else if (gridThumb != null) Image(bitmap = gridThumb.asImageBitmap(), contentDescription = item.name, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                    else Icon(icon, null, tint = tint, modifier = Modifier.size(34.dp))
                                }
                                Spacer(Modifier.height(5.dp))
                                Text(item.name, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(entries, key = { it.path }) { item ->
                        val isSel = item.path in selectedPaths
                        val ratio = if (item.sizeBytes > 0) (item.sizeBytes.toFloat() / totalDirBytes.toFloat()).coerceIn(0f, 1f) else 0f
                        val (icon, tint) = iconForFile(item.category, item.name)
                        val tagColor = fileTags[item.path]?.let { id -> FileTagColor.entries.find { it.id == id } }
                        val isStarred = item.path in favorites

                        // Async real thumbnail for images, videos, and APKs
                        val supportsThumb = !item.isDirectory && (
                            item.category == FileCategory.IMAGE ||
                                item.category == FileCategory.VIDEO ||
                                item.category == FileCategory.APK
                            )
                        var thumb by remember(item.path) { mutableStateOf(ThumbnailLoader.getCached(item.path)) }
                        LaunchedEffect(item.path, supportsThumb) {
                            if (supportsThumb && thumb == null) {
                                thumb = withContext(Dispatchers.IO) {
                                    ThumbnailLoader.load(context, item.file, item.category, 112)
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (isSel) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                    else Color.Transparent
                                )
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // === CLICK THUMBNAIL TO QUICK-SELECT ===
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (isSel) IkariTeal else tint.copy(alpha = 0.14f))
                                        .border(
                                            width = if (isSel) 2.dp else 0.dp,
                                            color = if (isSel) IkariTeal else Color.Transparent,
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        .tvFocusHighlight(RoundedCornerShape(12.dp))
                                        .clickable {
                                            selectedPaths = if (isSel) selectedPaths - item.path else selectedPaths + item.path
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSel) {
                                        Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(26.dp))
                                    } else if (thumb != null) {
                                        val rowThumb = thumb ?: return@Box
                                        Image(
                                            bitmap = rowThumb.asImageBitmap(),
                                            contentDescription = item.name,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop
                                        )
                                        if (item.category == FileCategory.VIDEO) {
                                            Box(
                                                modifier = Modifier
                                                    .size(20.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.Black.copy(alpha = 0.55f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(14.dp))
                                            }
                                        }
                                    } else {
                                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                                    }
                                }

                                Spacer(Modifier.width(10.dp))
                                // CENTER focus stop: Name/Meta -> click opens; Left=Thumb(select), Right=⋮(menu)
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .tvFocusHighlight(RoundedCornerShape(10.dp), focusScale = 1.0f)
                                        .combinedClickable(
                                            onClick = {
                                                if (selectedPaths.isNotEmpty()) {
                                                    selectedPaths = if (isSel) selectedPaths - item.path else selectedPaths + item.path
                                                } else if (item.isDirectory) {
                                                    currentDir = item.file
                                                } else {
                                                    when (item.category) {
                                                        FileCategory.VIDEO -> onNavigate(AppRoute.VideoPlayer(item.path))
                                                        FileCategory.AUDIO -> onNavigate(AppRoute.MusicPlayer(item.path))
                                                        FileCategory.IMAGE -> onNavigate(AppRoute.ImageEditor(item.path))
                                                        FileCategory.PDF -> onNavigate(AppRoute.PdfViewer(item.path))
                                                        FileCategory.DOCUMENT -> if (item.file.extension.equals("epub", true)) onNavigate(AppRoute.EpubReader(item.path)) else FormatUtils.openExternal(context, item.file)
                                                        FileCategory.TEXT -> onNavigate(AppRoute.TextEditor(item.path))
                                                        FileCategory.ARCHIVE -> onNavigate(AppRoute.ArchiveBrowser(item.path))
                                                        FileCategory.APK -> if (SplitApkInstaller.isSplitBundle(item.file)) { scope.launch(Dispatchers.IO) { SplitApkInstaller.install(context, item.file, isPt) } } else FormatUtils.installApk(context, item.file)
                                                        else -> FormatUtils.openExternal(context, item.file)
                                                    }
                                                }
                                            },
                                            onLongClick = {
                                                selectedPaths = if (isSel) selectedPaths - item.path else selectedPaths + item.path
                                            }
                                        )
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (tagColor != null) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(tagColor.hex))
                                            )
                                            Spacer(Modifier.width(6.dp))
                                        }
                                        Text(
                                            item.name,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isStarred) {
                                            Spacer(Modifier.width(4.dp))
                                            Icon(Icons.Rounded.Star, null, tint = Color(0xFFFFB74D), modifier = Modifier.size(13.dp))
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        val sizeText = when {
                                            item.isDirectory && item.sizeBytes >= 0 ->
                                                "${FormatUtils.formatBytes(item.sizeBytes)} • ${item.childCount.coerceAtLeast(0)} ${if (isPt) "itens" else "items"}"
                                            item.isDirectory -> "${item.childCount.coerceAtLeast(0)} ${if (isPt) "itens" else "items"}"
                                            else -> FormatUtils.formatBytes(item.sizeBytes)
                                        }
                                        Text(sizeText, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(FormatUtils.formatDate(item.lastModified), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                var itemMenu by remember { mutableStateOf(false) }
                                Box {
                                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { itemMenu = true }) {
                                        Icon(Icons.Rounded.MoreVert, null, modifier = Modifier.size(18.dp))
                                    }
                                    DropdownMenu(expanded = itemMenu, onDismissRequest = { itemMenu = false }) {
                                        DropdownMenuItem(
                                            text = { Text(if (isPt) "Copiar caminho" else "Copy path") },
                                            onClick = {
                                                FormatUtils.copyToClipboard(context, "Path", item.path, if (isPt) "Caminho copiado!" else "Path copied!")
                                                itemMenu = false
                                            }
                                        )
                                        DropdownMenuItem(text = { Text(if (isPt) "Renomear" else "Rename") }, onClick = { renameTarget = item; itemMenu = false })
                                        DropdownMenuItem(text = { Text(if (isPt) "Tag de cor" else "Color tag") }, onClick = { tagTarget = item; itemMenu = false })
                                        DropdownMenuItem(
                                            text = { Text(if (isStarred) (if (isPt) "Desfavoritar" else "Unstar") else (if (isPt) "Favoritar" else "Star")) },
                                            onClick = { favorites = prefs.toggleFavorite(item.path); itemMenu = false }
                                        )
                                        if (!item.isDirectory) {
                                            DropdownMenuItem(text = { Text(if (isPt) "Mover p/ Cofre" else "Move to Vault") }, onClick = {
                                                scope.launch {
                                                    val ok = withContext(Dispatchers.IO) {
                                                        runCatching {
                                                            val vaultDir = File(context.filesDir, "vault").apply { mkdirs() }
                                                            val dest = File(vaultDir, item.name)
                                                            item.file.copyTo(dest, overwrite = true)
                                                            item.file.delete()
                                                        }.isSuccess
                                                    }
                                                    if (ok) {
                                                        folderSizes = folderSizes - currentDir.absolutePath
                                                        reload()
                                                        Toast.makeText(context, if (isPt) "Movido para o Cofre Privado!" else "Moved to Vault!", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                                itemMenu = false
                                            })
                                            DropdownMenuItem(text = { Text(if (isPt) "Compartilhar" else "Share") }, onClick = { FormatUtils.shareFile(context, item.file); itemMenu = false })
                                            DropdownMenuItem(text = { Text(if (isPt) "Abrir com..." else "Open with...") }, onClick = { FormatUtils.openExternal(context, item.file); itemMenu = false })
                                        }
                                        DropdownMenuItem(text = { Text(if (isPt) "Compactar" else "Compress") }, onClick = { selectedPaths = setOf(item.path); showCompressDialog = true; itemMenu = false })
                                        DropdownMenuItem(text = { Text(if (isPt) "Detalhes / Hash" else "Info / Hash") }, onClick = { infoTarget = item; itemMenu = false })
                                        DropdownMenuItem(text = { Text(if (isPt) "Excluir" else "Delete", color = MaterialTheme.colorScheme.error) }, onClick = { selectedPaths = setOf(item.path); showDeleteConfirm = true; itemMenu = false })
                                    }
                                }
                            }

                            if (viewMode == ViewMode.SIZE_MAP && item.sizeBytes > 0) {
                                Spacer(Modifier.height(6.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    LinearProgressIndicator(
                                        progress = { ratio },
                                        modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)),
                                        color = when {
                                            ratio > 0.45f -> MaterialTheme.colorScheme.error
                                            ratio > 0.18f -> Color(0xFFFFB74D)
                                            else -> IkariTeal
                                        }
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("${(ratio * 100).toInt()}%", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        ExplorerCreateDialog(
            isPt = isPt,
            onCreate = { name, isFolder ->
                if (name.isNotBlank()) {
                    val f = File(currentDir, name)
                    if (isFolder) f.mkdirs() else runCatching { f.createNewFile() }
                    reload()
                }
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false }
        )
    }

    renameTarget?.let { target ->
        ExplorerRenameDialog(
            initialName = target.name,
            isPt = isPt,
            onRename = { newName ->
                if (newName.isNotBlank()) {
                    target.file.renameTo(File(target.file.parentFile, newName))
                    reload()
                }
                renameTarget = null
            },
            onDismiss = { renameTarget = null }
        )
    }

    if (showBatchRenameDialog) {
        BatchRenameDialog(
            files = selectedPaths.sorted().map { File(it) },
            isPt = isPt,
            onDismiss = { showBatchRenameDialog = false },
            onApply = { count ->
                selectedPaths = emptySet()
                showBatchRenameDialog = false
                reload()
                Toast.makeText(
                    context,
                    if (isPt) "$count item(ns) renomeado(s)!" else "$count item(s) renamed!",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    tagTarget?.let { target ->
        ExplorerColorTagDialog(
            currentTagId = fileTags[target.path],
            isPt = isPt,
            onSelectTag = { tagId ->
                prefs.setFileTag(target.path, tagId)
                fileTags = prefs.fileTags
                tagTarget = null
            },
            onDismiss = { tagTarget = null }
        )
    }

    if (showCompressDialog) {
        CompressDialog(
            selectedPaths = selectedPaths,
            currentDir = currentDir,
            isPt = isPt,
            onDismiss = { showCompressDialog = false },
            onSuccess = {
                showCompressDialog = false
                selectedPaths = emptySet()
                reload()
            }
        )
    }

    pendingConflict?.let { (conflictFile, onResolve, onCancel) ->
        FileConflictDialog(
            fileName = conflictFile.name,
            isPt = isPt,
            onResolve = { res, all -> onResolve(res, all) },
            onCancel = onCancel
        )
    }

    if (showDeleteConfirm) {
        ExplorerDeleteConfirmDialog(
            count = selectedPaths.size,
            isPt = isPt,
            onMoveToTrash = {
                val movedPaths = mutableSetOf<String>()
                selectedPaths.forEach { pathStr ->
                    val f = File(pathStr)
                    if (com.mazokazorb.ikarifiles.storage.TrashManager.moveToTrash(context, f)) {
                        movedPaths += f.absolutePath
                    }
                }
                val moved = movedPaths.size
                selectedPaths = emptySet()
                showDeleteConfirm = false
                reload()
                scope.launch {
                    val res = snackbarHostState.showSnackbar(
                        message = if (isPt) "$moved movido(s) para a Lixeira" else "$moved moved to Trash",
                        actionLabel = if (moved > 0) (if (isPt) "Desfazer" else "Undo") else null,
                        duration = SnackbarDuration.Long
                    )
                    if (res == SnackbarResult.ActionPerformed && movedPaths.isNotEmpty()) {
                        withContext(Dispatchers.IO) {
                            val entries = com.mazokazorb.ikarifiles.storage.TrashManager.listTrash(context)
                                .sortedByDescending { it.deletedAtMs }
                            entries.filter { it.originalPath in movedPaths }.take(moved).forEach {
                                runCatching { com.mazokazorb.ikarifiles.storage.TrashManager.restore(context, it) }
                            }
                        }
                        reload()
                    }
                }
            },
            onDeletePermanent = {
                val toDel = selectedPaths
                selectedPaths = emptySet()
                showDeleteConfirm = false
                scope.launch {
                    withContext(Dispatchers.IO) {
                        toDel.forEach { runCatching { File(it).deleteRecursively() } }
                    }
                    folderSizes = folderSizes - toDel - currentDir.absolutePath
                    reload()
                }
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    infoTarget?.let { t ->
        ExplorerInfoDialog(target = t, isPt = isPt, onDismiss = { infoTarget = null })
    }

    if (showSortDialog) {
        SortByModalDialog(
            current = SortOption.from(sortBy, sortAscending),
            isPt = isPt,
            onSelect = { opt ->
                sortBy = opt.sortBy
                sortAscending = opt.ascending
            },
            onDismiss = { showSortDialog = false }
        )
    }
}
