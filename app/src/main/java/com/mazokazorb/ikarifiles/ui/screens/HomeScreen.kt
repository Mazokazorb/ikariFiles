package com.mazokazorb.ikarifiles.ui.screens

import android.Manifest
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mazokazorb.ikarifiles.data.PrefsStore
import com.mazokazorb.ikarifiles.ftp.FtpServerService
import com.mazokazorb.ikarifiles.ftp.QrHelper
import com.mazokazorb.ikarifiles.model.AppRoute
import com.mazokazorb.ikarifiles.model.FtpServerState
import com.mazokazorb.ikarifiles.ui.theme.IkariAmber
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.ui.theme.IkariMint
import com.mazokazorb.ikarifiles.ui.theme.LocalIsTv
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import com.mazokazorb.ikarifiles.model.FileCategory
import com.mazokazorb.ikarifiles.storage.StorageTools
import com.mazokazorb.ikarifiles.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    prefs: PrefsStore,
    ftpState: FtpServerState,
    isPt: Boolean,
    onNavigate: (AppRoute) -> Unit
) {
    val context = LocalContext.current
    val isTv = LocalIsTv.current
    var showQrDialog by remember { mutableStateOf(false) }
    var ftpConfig by remember { mutableStateOf(prefs.ftpConfig) }
    val scope = rememberCoroutineScope()
    var storageTick by remember { mutableIntStateOf(0) }
    var isRefreshing by remember { mutableStateOf(false) }
    val (usedBytes, freeBytes, totalBytes) = remember(storageTick) { FormatUtils.getStorageStats() }
    val usedRatio = (usedBytes.toFloat() / totalBytes.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
    var catBreakdown by remember { mutableStateOf<Map<FileCategory, Long>>(emptyMap()) }
    LaunchedEffect(Unit) {
        catBreakdown = withContext(Dispatchers.IO) {
            runCatching { StorageTools.analyzeStorage().byCategory }.getOrDefault(emptyMap())
        }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        FtpServerService.start(context)
    }

    val toggleFtp: (Boolean) -> Unit = { turnOn ->
        if (turnOn) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                FtpServerService.start(context)
            }
        } else {
            FtpServerService.stop(context)
        }
    }

    val rootDir = Environment.getExternalStorageDirectory().absolutePath
    val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
    val moviesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES).absolutePath
    val musicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC).absolutePath
    val picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES).absolutePath
    val docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS).absolutePath

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.FolderCopy,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text("IkariFiles", fontWeight = FontWeight.Bold)
                    }
                },
                actions = {
                    if (isTv) {
                        IconButton(onClick = {
                                scope.launch {
                                    isRefreshing = true
                                    catBreakdown = withContext(Dispatchers.IO) {
                                        runCatching { StorageTools.analyzeStorage(forceRefresh = true).byCategory }.getOrDefault(emptyMap())
                                    }
                                    storageTick++
                                    isRefreshing = false
                                }
                            },
                            modifier = Modifier.tvFocusHighlight(CircleShape)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = if (isPt) "Atualizar" else "Refresh")
                        }
                    }
                    val starTint = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFFFFB74D) else Color(0xFFD97706)
                    IconButton(onClick = { onNavigate(AppRoute.FavoritesTags) }, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))) {
                        Icon(Icons.Rounded.Star, contentDescription = if (isPt) "Favoritos" else "Favorites", tint = starTint)
                    }
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { onNavigate(AppRoute.Settings) }) {
                        Icon(Icons.Rounded.Settings, contentDescription = if (isPt) "Configurações" else "Settings")
                    }
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { onNavigate(AppRoute.About) }) {
                        Icon(Icons.Rounded.Info, contentDescription = if (isPt) "Sobre" else "About")
                    }
                }
            )
        }
    ) { padding ->
        val homeContent: @Composable () -> Unit = {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = if (isTv) PaddingValues(horizontal = 32.dp, vertical = 18.dp) else PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // === HERO FTP CARD ===
            item {
                val borderColor by animateColorAsState(
                    if (ftpState.running) IkariTeal else MaterialTheme.colorScheme.outline,
                    label = "ftpBorder"
                )
                val bgBrush = if (ftpState.running) {
                    Brush.linearGradient(
                        listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.surface)
                    )
                } else {
                    Brush.linearGradient(
                        listOf(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.surfaceVariant)
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(bgBrush)
                        .border(1.5.dp, borderColor, RoundedCornerShape(16.dp))
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (ftpState.running) IkariTeal.copy(alpha = 0.2f)
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.WifiTethering,
                                    contentDescription = null,
                                    tint = if (ftpState.running) IkariTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    if (isPt) "Portal FTP Express" else "Express FTP Portal",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    if (ftpState.running) {
                                        if (isPt) "ATIVO • ${ftpState.connectedClients} conectado(s)" else "ON • ${ftpState.connectedClients} client(s)"
                                    } else {
                                        if (isPt) "Servidor desligado • Ligue para compartilhar na rede Wi-Fi" else "Off • Toggle to share files on Wi-Fi"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (ftpState.running) IkariTeal else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = ftpState.running,
                                onCheckedChange = toggleFtp,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                    checkedTrackColor = IkariTeal
                                )
                            )
                        }

                        if (ftpState.running && ftpState.connectionUrl.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tvFocusHighlight(RoundedCornerShape(12.dp), focusScale = 1.02f)
                                    .clickable {
                                        FormatUtils.copyToClipboard(
                                            context, "FTP URL", ftpState.connectionUrl,
                                            if (isPt) "Endereço FTP copiado!" else "FTP URL copied!"
                                        )
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        ftpState.connectionUrl,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 13.sp,
                                        color = IkariTeal,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = IkariTeal, modifier = Modifier.size(18.dp))
                                }
                            }
                            if (!ftpState.anonymous) {
                                Text(
                                    if (isPt) "Usuário: ${ftpState.username}   •   Senha: ${ftpState.password}"
                                    else "User: ${ftpState.username}   •   Pass: ${ftpState.password}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Text(
                                    if (isPt) "Modo anônimo ativo (sem senha na rede local)"
                                    else "Anonymous mode enabled (no password on LAN)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        ftpState.error?.let { err ->
                            Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(onClick = {
                                    ftpConfig = prefs.ftpConfig
                                    if (!ftpState.running) toggleFtp(true)
                                    showQrDialog = true
                                },
                                modifier = Modifier
                                    .height(36.dp)
                                    .tvFocusHighlight(RoundedCornerShape(12.dp)),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp), tint = IkariTeal)
                                Spacer(Modifier.width(5.dp))
                                Text(if (isPt) "Gerar QR" else "Show QR", fontSize = 12.sp, maxLines = 1)
                            }

                            OutlinedButton(onClick = { onNavigate(AppRoute.QrScanner) },
                                modifier = Modifier
                                    .height(36.dp)
                                    .tvFocusHighlight(RoundedCornerShape(12.dp)),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(5.dp))
                                Text(if (isPt) "Ler QR" else "Scan QR", fontSize = 12.sp, maxLines = 1)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = { onNavigate(AppRoute.FtpHost) },
                                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Rounded.WifiTethering, contentDescription = null, modifier = Modifier.size(16.dp), tint = IkariMint)
                                Spacer(Modifier.width(6.dp))
                                Text(if (isPt) "Abrir Servidor FTP (Host)" else "Open FTP Server (Host)", fontSize = 12.sp, color = IkariMint)
                            }
                            TextButton(onClick = { onNavigate(AppRoute.FtpClient(null)) },
                                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Rounded.CloudQueue, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isPt) "Cliente FTP" else "FTP Client", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // === PINNED FOLDERS (#10) ===
            val pinnedList = prefs.pinnedFolders.map { File(it) }.filter { it.exists() && it.isDirectory }
            if (pinnedList.isNotEmpty()) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(pinnedList, key = { it.absolutePath }) { pf ->
                            AssistChip(
                                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
                                onClick = { onNavigate(AppRoute.Explorer(pf.absolutePath)) },
                                label = { Text(pf.name.ifBlank { pf.absolutePath }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = { Icon(Icons.Rounded.PushPin, null, tint = IkariTeal, modifier = Modifier.size(16.dp)) }
                            )
                        }
                    }
                }
            }

            // === EXTRA PARTITIONS SD/OTG (#8) ===
            val extraMounts = runCatching {
                val internalRoot = Environment.getExternalStorageDirectory().canonicalPath
                context.getExternalFilesDirs(null).orEmpty().mapNotNull { dir ->
                    val mount = dir?.absolutePath?.substringBefore("/Android/") ?: return@mapNotNull null
                    val f = File(mount)
                    if (f.exists() && f.canonicalPath != internalRoot && f.canRead()) f else null
                }.distinctBy { it.absolutePath }
            }.getOrDefault(emptyList())
            if (extraMounts.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        extraMounts.forEach { mount ->
                            val st = runCatching { android.os.StatFs(mount.absolutePath) }.getOrNull()
                            val tot = st?.totalBytes ?: 0L
                            val free = st?.availableBytes ?: 0L
                            Card(
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().tvFocusHighlight(RoundedCornerShape(14.dp), focusScale = 1.02f).clickable { onNavigate(AppRoute.Explorer(mount.absolutePath)) }
                            ) {
                                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Usb, null, tint = IkariTeal)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(mount.name.ifBlank { "SD / USB" }, fontWeight = FontWeight.SemiBold)
                                        if (tot > 0L) {
                                            Text(
                                                "${FormatUtils.formatBytes(free)} ${if (isPt) "livres de" else "free of"} ${FormatUtils.formatBytes(tot)}",
                                                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
                                }
                            }
                        }
                    }
                }
            }

            // === STORAGE BAR ===
            item {
                Card(
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusHighlight(RoundedCornerShape(16.dp), focusScale = 1.02f)
                        .clickable { onNavigate(AppRoute.StorageAnalyzer) }
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.SdStorage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (isPt) "Armazenamento Interno" else "Internal Storage",
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                "${FormatUtils.formatBytes(freeBytes)} ${if (isPt) "livres" else "free"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (catBreakdown.isNotEmpty()) {
                            StorageBreakdownBar(
                                byCategory = catBreakdown,
                                totalCapacityBytes = totalBytes,
                                isPt = isPt
                            )
                        } else {
                            LinearProgressIndicator(
                                progress = { usedRatio },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = if (usedRatio > 0.85f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "${FormatUtils.formatBytes(usedBytes)} / ${FormatUtils.formatBytes(totalBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                if (isPt) "Abrir Raio-X ›" else "Open Analyzer ›",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // === QUICK FOLDERS & MEDIA ===
            item {
                Text(
                    if (isPt) "Explorar & Mídia" else "Browse & Media",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        QuickTile(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.Folder,
                            tint = IkariTeal,
                            title = if (isPt) "Arquivos" else "Files",
                            subtitle = if (isPt) "Miniaturas & seleção rápida" else "Thumbs & quick select",
                            onClick = { onNavigate(AppRoute.Explorer(rootDir)) }
                        )
                        QuickTile(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.Download,
                            tint = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF4FC3F7) else Color(0xFF0284C7),
                            title = "Downloads",
                            subtitle = if (isPt) "Arquivos recebidos e baixados" else "Downloaded items",
                            onClick = { onNavigate(AppRoute.Explorer(downloadsDir)) }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        QuickTile(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.PlayCircle,
                            tint = IkariTeal,
                            title = if (isPt) "Vídeos" else "Videos",
                            subtitle = if (isPt) "Pastas filtradas • TV Cast e capítulos" else "Filtered folders • TV Cast & chapters",
                            onClick = { onNavigate(AppRoute.CategoryBrowser("VIDEO")) }
                        )
                        QuickTile(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.MusicNote,
                            tint = IkariMint,
                            title = if (isPt) "Músicas" else "Music",
                            subtitle = if (isPt) "Pastas filtradas • Player e letras .lrc" else "Filtered folders • Player & .lrc",
                            onClick = { onNavigate(AppRoute.CategoryBrowser("AUDIO")) }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        QuickTile(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.Image,
                            tint = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFFFFB74D) else Color(0xFFD97706),
                            title = if (isPt) "Imagens" else "Pictures",
                            subtitle = if (isPt) "Visualizador com zoom e detalhes" else "Viewer with zoom & details",
                            onClick = { onNavigate(AppRoute.CategoryBrowser("IMAGE")) }
                        )
                        QuickTile(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.Description,
                            tint = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFFBA68C8) else Color(0xFF7E22CE),
                            title = if (isPt) "Documentos" else "Documents",
                            subtitle = if (isPt) "Pastas filtradas • PDF, EPUB e notas" else "Filtered folders • PDF, EPUB & notes",
                            onClick = { onNavigate(AppRoute.CategoryBrowser("DOCS")) }
                        )
                    }
                }
            }

            // === COMPACT SHORTCUT TO TOOLS & MEDIA TABS ===
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickTile(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.Star,
                        tint = IkariAmber,
                        title = if (isPt) "Favoritos" else "Favorites",
                        subtitle = if (isPt) "Tags & atalhos" else "Tags & pins",
                        onClick = { onNavigate(AppRoute.FavoritesTags) }
                    )
                    QuickTile(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.Build,
                        tint = IkariTeal,
                        title = if (isPt) "Ferramentas" else "Tools",
                        subtitle = if (isPt) "Limpeza, clones e APKs" else "Cleanup, clones & APKs",
                        onClick = { onNavigate(AppRoute.ToolsHub) }
                    )
                }
            }
        }
        }
        if (isTv) {
            Box(modifier = Modifier.fillMaxSize().padding(padding)) { homeContent() }
        } else {
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    scope.launch {
                        isRefreshing = true
                        catBreakdown = withContext(Dispatchers.IO) {
                            runCatching { StorageTools.analyzeStorage(forceRefresh = true).byCategory }.getOrDefault(emptyMap())
                        }
                        storageTick++
                        isRefreshing = false
                    }
                },
                modifier = Modifier.fillMaxSize().padding(padding)
            ) { homeContent() }
        }
    }

    if (showQrDialog) {
        val currentIp = ftpState.ipAddress.ifBlank { FormatUtils.getLocalIpAddress(context) }
        val url = if (ftpConfig.anonymous) {
            "ftp://$currentIp:${ftpConfig.port}"
        } else {
            "ftp://${ftpConfig.username}:${ftpConfig.password}@$currentIp:${ftpConfig.port}"
        }
        val qrBitmap: Bitmap? = remember(url) { QrHelper.generateQrBitmap(url, 640) }

        Dialog(onDismissRequest = { showQrDialog = false }) {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        if (isPt) "Conectar via QR Code" else "Connect via QR Code",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (qrBitmap != null) {
                        Box(
                            modifier = Modifier
                                .size(220.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .padding(10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "FTP QR Code",
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    Text(url, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = IkariTeal)
                    if (!ftpConfig.anonymous) {
                        Text(
                            if (isPt) "Usuário: ${ftpConfig.username}  |  Senha: ${ftpConfig.password}"
                            else "User: ${ftpConfig.username}  |  Pass: ${ftpConfig.password}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                            FormatUtils.copyToClipboard(context, "FTP URL", url, if (isPt) "Copiado!" else "Copied!")
                        }) {
                            Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isPt) "Copiar" else "Copy")
                        }
                        if (!ftpConfig.anonymous) {
                            OutlinedButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                                ftpConfig = prefs.regenerateFtpPassword()
                                if (ftpState.running) FtpServerService.start(context)
                            }) {
                                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isPt) "Nova senha" else "New pass")
                            }
                        }
                    }
                    TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showQrDialog = false }) {
                        Text(if (isPt) "Fechar" else "Close")
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickTile(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .heightIn(min = 108.dp)
            .tvFocusHighlight(RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(26.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    subtitle,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
