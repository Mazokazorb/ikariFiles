package com.mazokazorb.ikarifiles.ui.screens

import androidx.activity.compose.BackHandler
import android.os.Environment
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.BorderStroke
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.model.AppRoute
import com.mazokazorb.ikarifiles.model.FileCategory
import com.mazokazorb.ikarifiles.model.classifyExtension
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.ui.theme.IkariMint
import com.mazokazorb.ikarifiles.util.FormatUtils
import com.mazokazorb.ikarifiles.util.ThumbnailLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private data class CategoryFolderGroup(
    val folder: File,
    val files: List<File>,
    val totalBytes: Long
)

private val DOC_EXTENSIONS = setOf(
    "pdf", "epub", "txt", "md", "doc", "docx", "xls", "xlsx",
    "ppt", "pptx", "odt", "rtf", "csv", "json", "xml", "html", "htm"
)

private fun matchesCategoryFilter(file: File, filter: String): Boolean {
    val ext = file.extension.lowercase()
    return when (filter) {
        "VIDEO" -> classifyExtension(ext) == FileCategory.VIDEO
        "AUDIO" -> classifyExtension(ext) == FileCategory.AUDIO
        "IMAGE" -> classifyExtension(ext) == FileCategory.IMAGE
        "DOCS" -> ext in DOC_EXTENSIONS
        else -> false
    }
}

private fun categoryMeta(filter: String, isPt: Boolean): Triple<String, ImageVector, Color> = when (filter) {
    "VIDEO" -> Triple(if (isPt) "Vídeos" else "Videos", Icons.Rounded.PlayCircle, IkariTeal)
    "AUDIO" -> Triple(if (isPt) "Músicas" else "Music", Icons.Rounded.MusicNote, IkariMint)
    "IMAGE" -> Triple(if (isPt) "Imagens" else "Pictures", Icons.Rounded.Image, Color(0xFFFFB74D))
    "DOCS" -> Triple(if (isPt) "Documentos" else "Documents", Icons.Rounded.Description, Color(0xFFBA68C8))
    else -> Triple(if (isPt) "Arquivos" else "Files", Icons.Rounded.Folder, IkariTeal)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryBrowserScreen(
    category: String,
    isPt: Boolean,
    onBack: () -> Unit,
    onNavigate: (AppRoute) -> Unit
) {
    val context = LocalContext.current
    val (title, headerIcon, accent) = remember(category, isPt) { categoryMeta(category, isPt) }

    var loading by remember { mutableStateOf(true) }
    var allFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    var selectedFolder by remember { mutableStateOf<CategoryFolderGroup?>(null) }
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Pastas, 1 = Todos
    var query by remember { mutableStateOf("") }
    var sortBy by remember { mutableIntStateOf(0) } // 0 = Nome, 1 = Recente, 2 = Maior

    LaunchedEffect(category) {
        loading = true
        allFiles = withContext(Dispatchers.IO) {
            val root = Environment.getExternalStorageDirectory()
            val results = mutableListOf<File>()
            fun walk(dir: File, depth: Int) {
                if (depth > 6) return
                val list = dir.listFiles() ?: return
                for (f in list) {
                    if (f.name.startsWith(".")) continue
                    if (f.isDirectory) {
                        val abs = f.absolutePath
                        if (abs.contains("/Android/data") || abs.contains("/Android/obb")) continue
                        walk(f, depth + 1)
                    } else if (matchesCategoryFilter(f, category)) {
                        results.add(f)
                    }
                }
            }
            walk(root, 0)
            results
        }
        loading = false
    }

    val folderGroups = remember(allFiles, query, sortBy) {
        val filtered = if (query.isBlank()) allFiles else allFiles.filter {
            it.name.contains(query, ignoreCase = true) ||
                (it.parentFile?.name?.contains(query, ignoreCase = true) == true)
        }
        filtered
            .groupBy { it.parentFile ?: Environment.getExternalStorageDirectory() }
            .map { (folder, files) ->
                val sortedFiles = when (sortBy) {
                    1 -> files.sortedByDescending { it.lastModified() }
                    2 -> files.sortedByDescending { it.length() }
                    else -> files.sortedBy { it.name.lowercase() }
                }
                CategoryFolderGroup(
                    folder = folder,
                    files = sortedFiles,
                    totalBytes = sortedFiles.sumOf { it.length() }
                )
            }
            .let { list ->
                when (sortBy) {
                    1 -> list.sortedByDescending { g -> g.files.maxOfOrNull { it.lastModified() } ?: 0L }
                    2 -> list.sortedByDescending { it.totalBytes }
                    else -> list.sortedBy { it.folder.name.lowercase() }
                }
            }
    }

    val flatFiles = remember(allFiles, selectedFolder, query, sortBy) {
        val base = selectedFolder?.files ?: allFiles
        val filtered = if (query.isBlank()) base else base.filter { it.name.contains(query, ignoreCase = true) }
        when (sortBy) {
            1 -> filtered.sortedByDescending { it.lastModified() }
            2 -> filtered.sortedByDescending { it.length() }
            else -> filtered.sortedBy { it.name.lowercase() }
        }
    }

    fun openFile(file: File) {
        val ext = file.extension.lowercase()
        when {
            ext == "epub" -> onNavigate(AppRoute.EpubReader(file.absolutePath))
            ext == "pdf" -> onNavigate(AppRoute.PdfViewer(file.absolutePath))
            classifyExtension(ext) == FileCategory.VIDEO -> onNavigate(AppRoute.VideoPlayer(file.absolutePath))
            classifyExtension(ext) == FileCategory.AUDIO -> onNavigate(AppRoute.MusicPlayer(file.absolutePath))
            classifyExtension(ext) == FileCategory.IMAGE -> onNavigate(AppRoute.ImageEditor(file.absolutePath))
            classifyExtension(ext) == FileCategory.TEXT -> onNavigate(AppRoute.TextEditor(file.absolutePath))
            else -> FormatUtils.openExternal(context, file)
        }
    }

    BackHandler(enabled = selectedFolder != null) { selectedFolder = null }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = {
                            if (selectedFolder != null) selectedFolder = null else onBack()
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(accent.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(headerIcon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                selectedFolder?.folder?.name ?: title,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 17.sp
                            )
                            val sel = selectedFolder
                            Text(
                                if (sel != null) {
                                    "${sel.files.size} ${if (isPt) "arquivo(s)" else "item(s)"} • ${FormatUtils.formatBytes(sel.totalBytes)}"
                                } else {
                                    "${folderGroups.size} ${if (isPt) "pasta(s)" else "folder(s)"} • ${allFiles.size} ${if (isPt) "arquivo(s)" else "file(s)"}"
                                },
                                fontSize = 11.sp,
                                color = accent
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Search & Sort Controls
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = accent) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { query = "" }) {
                                Icon(Icons.Rounded.Close, null)
                            }
                        }
                    },
                    placeholder = {
                        Text(
                            if (isPt) "Filtrar em $title..." else "Filter in $title...",
                            fontSize = 14.sp
                        )
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (selectedFolder == null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                        modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
                                selected = activeTab == 0,
                                onClick = { activeTab = 0 },
                                label = { Text(if (isPt) "Pastas (${folderGroups.size})" else "Folders (${folderGroups.size})") },
                                leadingIcon = if (activeTab == 0) {
                                    { Icon(Icons.Rounded.Folder, null, modifier = Modifier.size(16.dp)) }
                                } else null
                            )
                            FilterChip(
                        modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
                                selected = activeTab == 1,
                                onClick = { activeTab = 1 },
                                label = { Text(if (isPt) "Todos (${allFiles.size})" else "All (${allFiles.size})") }
                            )
                        }
                    } else {
                        AssistChip(
                            onClick = { selectedFolder = null },
                            label = { Text(if (isPt) "Todas as pastas" else "All folders") },
                            leadingIcon = { Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(16.dp)) }
                        )
                    }

                    TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { sortBy = (sortBy + 1) % 3 },
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Sort, null, modifier = Modifier.size(16.dp), tint = accent)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            when (sortBy) {
                                1 -> if (isPt) "Recente" else "Recent"
                                2 -> if (isPt) "Tamanho" else "Size"
                                else -> if (isPt) "Nome" else "Name"
                            },
                            fontSize = 12.sp,
                            color = accent
                        )
                    }
                }
            }

            if (loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(color = accent)
                        Text(
                            if (isPt) "Mapeando pastas de $title..." else "Scanning $title folders...",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                    }
                }
            } else {
                AnimatedContent(
                    targetState = Triple(selectedFolder != null, activeTab, folderGroups.size),
                    label = "categoryContent"
                ) { (insideFolder, tab, _) ->
                    if (!insideFolder && tab == 0) {
                        if (folderGroups.isEmpty()) {
                            EmptyCategoryState(title, accent, isPt)
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(folderGroups, key = { it.folder.absolutePath }) { group ->
                                    Card(
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .tvFocusHighlight(RoundedCornerShape(12.dp))
                                            .clickable { selectedFolder = group }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(50.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(accent.copy(alpha = 0.16f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Rounded.Folder, null, tint = accent, modifier = Modifier.size(28.dp))
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    group.folder.name,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    group.folder.parentFile?.name?.let { "$it/${group.folder.name}" }
                                                        ?: group.folder.absolutePath,
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    "${group.files.size} ${if (isPt) "arquivo(s)" else "file(s)"} • ${FormatUtils.formatBytes(group.totalBytes)}",
                                                    fontSize = 12.sp,
                                                    color = accent,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        if (flatFiles.isEmpty()) {
                            EmptyCategoryState(title, accent, isPt)
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(flatFiles, key = { it.absolutePath }) { file ->
                                    CategoryFileRow(
                                        file = file,
                                        accent = accent,
                                        showFolder = !insideFolder,
                                        onClick = { openFile(file) },
                                        onCast = if (category == "VIDEO") ({ onNavigate(AppRoute.TvCast(file.absolutePath)) }) else null
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryFileRow(
    file: File,
    accent: Color,
    showFolder: Boolean,
    onClick: () -> Unit,
    onCast: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val ext = file.extension.lowercase()
    val thumb by produceState<android.graphics.Bitmap?>(initialValue = null, key1 = file.absolutePath) {
        value = if (ext in setOf("jpg", "jpeg", "png", "webp", "mp4", "mkv", "mov", "webm")) {
            withContext(Dispatchers.IO) { ThumbnailLoader.load(context, file, classifyExtension(ext)) }
        } else null
    }
    val icon = when {
        ext == "epub" -> Icons.AutoMirrored.Rounded.MenuBook
        ext == "pdf" -> Icons.Rounded.PictureAsPdf
        classifyExtension(ext) == FileCategory.VIDEO -> Icons.Rounded.Movie
        classifyExtension(ext) == FileCategory.AUDIO -> Icons.Rounded.AudioFile
        classifyExtension(ext) == FileCategory.IMAGE -> Icons.Rounded.Image
        else -> Icons.Rounded.Description
    }

    Card(
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusHighlight(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                val localThumb = thumb
                if (localThumb != null) {
                    Image(
                        bitmap = localThumb.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(icon, null, tint = accent, modifier = Modifier.size(24.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(file.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = accent.copy(alpha = 0.14f)
                    ) {
                        Text(
                            ext.uppercase().ifBlank { "ARQ" },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                    Text(
                        FormatUtils.formatBytes(file.length()),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val pf = file.parentFile
                    if (showFolder && pf != null) {
                        Text(
                            "• ${pf.name}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (onCast != null) {
                IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = onCast) {
                    Icon(Icons.Rounded.Cast, contentDescription = "TV", tint = accent, modifier = Modifier.size(21.dp))
                }
            }
            Icon(Icons.Rounded.PlayArrow, null, tint = accent.copy(alpha = 0.85f), modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun EmptyCategoryState(title: String, accent: Color, isPt: Boolean) {
    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier.size(68.dp).clip(CircleShape).background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.FolderOff, null, tint = accent, modifier = Modifier.size(34.dp))
            }
            Text(
                if (isPt) "Nenhum arquivo em $title" else "No files found in $title",
                fontWeight = FontWeight.SemiBold
            )
            Text(
                if (isPt) "Tente limpar o filtro ou verifique a permissão de acesso aos arquivos."
                else "Try clearing the filter or check storage access permission.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
