package com.mazokazorb.ikarifiles

import android.Manifest
import android.content.Intent
import android.content.pm.PackageInstaller
import android.widget.Toast
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import android.os.Environment
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PermMedia
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.WifiTethering
import com.mazokazorb.ikarifiles.ui.theme.LocalIsTv
import com.mazokazorb.ikarifiles.ui.theme.isTelevisionDevice
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import com.mazokazorb.ikarifiles.util.TransferStatus
import com.mazokazorb.ikarifiles.util.TransferQueueManager
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.mazokazorb.ikarifiles.audio.MusicEngine
import com.mazokazorb.ikarifiles.data.PrefsStore
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.ui.text.style.TextOverflow
import com.mazokazorb.ikarifiles.ftp.FtpServerService
import com.mazokazorb.ikarifiles.model.*
import com.mazokazorb.ikarifiles.ui.screens.*
import com.mazokazorb.ikarifiles.ui.theme.IkariFilesTheme
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.util.FormatUtils
import com.mazokazorb.ikarifiles.util.SplitApkInstaller
import java.io.File
import java.io.FileOutputStream
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    private val pendingIntentRoute = mutableStateOf<AppRoute?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val prefs = PrefsStore(this)
        handleSplitInstallStatus(intent)
        val startRoute = resolveIncomingIntent(intent) ?: AppRoute.Home
        Thread {
            runCatching {
                val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
                File(cacheDir, "ftp_preview").listFiles()?.forEach { f ->
                    if (f.lastModified() < cutoff) f.deleteRecursively()
                }
            }
        }.start()

        setContent {
            var themeMode by remember { mutableStateOf(prefs.themeMode) }
            var lang by remember { mutableStateOf(prefs.language) }
            var showOnboarding by remember {
                mutableStateOf(!prefs.onboardingDone && !FormatUtils.hasAllFilesPermission(this))
            }
            val ftpState by FtpServerService.state.collectAsState()
            val musicState by MusicEngine.state.collectAsState()
            val backStack = remember {
                mutableStateListOf<AppRoute>().apply {
                    add(AppRoute.Home)
                    if (startRoute != AppRoute.Home) add(startRoute)
                }
            }
            val currentRoute = backStack.lastOrNull() ?: AppRoute.Home
            val isPt = lang == AppLang.PT

            val navigate: (AppRoute) -> Unit = { route -> if (backStack.lastOrNull() != route) backStack.add(route) }
            val incomingRoute by pendingIntentRoute
            LaunchedEffect(incomingRoute) {
                val r = incomingRoute ?: return@LaunchedEffect
                if (backStack.lastOrNull() != r) backStack.add(r)
                pendingIntentRoute.value = null
            }
            val popBack: () -> Unit = {
                if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
            }

            BackHandler(enabled = backStack.size > 1) { popBack() }

            val isTv = remember { isTelevisionDevice(this@MainActivity) }
            CompositionLocalProvider(LocalIsTv provides isTv, androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(androidx.compose.ui.platform.LocalDensity.current.density, androidx.compose.ui.platform.LocalDensity.current.fontScale * if (isTv && prefs.tvDensityLarge) 1.18f else 1f)) {
            IkariFilesTheme(mode = themeMode) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (showOnboarding) {
                        OnboardingScreen(
                            themeMode = themeMode,
                            isPt = isPt,
                            onThemeChange = {
                                themeMode = it
                                prefs.themeMode = it
                            },
                            onContinue = {
                                prefs.onboardingDone = true
                                showOnboarding = false
                            }
                        )
                    } else {
                        val rootStoragePath = remember { Environment.getExternalStorageDirectory().absolutePath }
                        var explorerRootTick by remember { mutableIntStateOf(0) }
                        val showNavChrome = currentRoute is AppRoute.Home ||
                            currentRoute is AppRoute.MediaHub ||
                            currentRoute is AppRoute.ToolsHub ||
                            currentRoute is AppRoute.FtpHost ||
                            (currentRoute is AppRoute.Explorer && backStack.size <= 2)
                        val showBottomBar = !isTv && showNavChrome && currentRoute !is AppRoute.FtpHost
                        val showTvRail = isTv && showNavChrome

                        val switchTab: (AppRoute) -> Unit = { target ->
                            backStack.clear()
                            backStack.add(AppRoute.Home)
                            if (target != AppRoute.Home) backStack.add(target)
                        }

                        Scaffold(
                            bottomBar = {
                                Column {
                                    if (prefs.showTvKeyHints && isTv) {
                                        Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f), modifier = Modifier.fillMaxWidth()) {
                                            Text(
                                                if (isPt) "D-Pad: Navegar  •  OK: Abrir  •  Voltar: Retornar  •  PageUp/Down: Rolar"
                                                else "D-Pad: Navigate  •  OK: Open  •  Back: Return  •  PageUp/Down: Scroll",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    val qTasks by TransferQueueManager.tasks.collectAsState()
                                    val activeTasks = qTasks.filter {
                                        it.status == TransferStatus.RUNNING ||
                                        it.status == TransferStatus.QUEUED ||
                                        it.status == TransferStatus.FAILED
                                    }
                                    if (activeTasks.isNotEmpty()) {
                                        val head = activeTasks.first()
                                        val pct = if (head.totalBytes > 0L) (head.doneBytes.toFloat() / head.totalBytes.toFloat()).coerceIn(0f, 1f) else -1f
                                        Surface(
                                            tonalElevation = 4.dp,
                                            color = if (head.status == TransferStatus.FAILED) MaterialTheme.colorScheme.errorContainer
                                                    else MaterialTheme.colorScheme.secondaryContainer,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        text = "${head.label} (${activeTasks.size})",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    if (head.status == TransferStatus.FAILED) {
                                                        TextButton(
                                                            modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)),
                                                            onClick = { TransferQueueManager.retry(head.id) }
                                                        ) { Text(if (isPt) "Tentar" else "Retry", fontSize = 11.sp) }
                                                        TextButton(
                                                            modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)),
                                                            onClick = { TransferQueueManager.clearFinished() }
                                                        ) { Text(if (isPt) "Limpar" else "Clear", fontSize = 11.sp) }
                                                    } else {
                                                        IconButton(
                                                            modifier = Modifier.size(30.dp).tvFocusHighlight(CircleShape),
                                                            onClick = { TransferQueueManager.cancel(head.id) }
                                                        ) {
                                                            Icon(androidx.compose.material.icons.Icons.Rounded.Close, null, modifier = Modifier.size(16.dp))
                                                        }
                                                    }
                                                }
                                                if (head.status == TransferStatus.RUNNING || head.status == TransferStatus.QUEUED) {
                                                    if (pct >= 0f) {
                                                        LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth().height(3.dp))
                                                    } else {
                                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    if (showBottomBar) {
                                        val nowTrack = musicState.currentTrack
                                        if (nowTrack != null) {
                                            Surface(
                                                tonalElevation = 3.dp,
                                                color = MaterialTheme.colorScheme.surfaceVariant,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .tvFocusHighlight(RoundedCornerShape(12.dp))
                                        .clickable { navigate(AppRoute.MusicPlayer(nowTrack.file.absolutePath)) }
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(androidx.compose.material.icons.Icons.Rounded.MusicNote, null, tint = IkariTeal, modifier = Modifier.size(20.dp))
                                                    Spacer(Modifier.width(10.dp))
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(nowTrack.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                                                        Text(nowTrack.artist, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                                                    }
                                                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { MusicEngine.togglePlayPause(this@MainActivity) }) {
                                                        Icon(
                                                            if (musicState.isPlaying) androidx.compose.material.icons.Icons.Rounded.Pause
                                                            else androidx.compose.material.icons.Icons.Rounded.PlayArrow,
                                                            null
                                                        )
                                                    }
                                                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { MusicEngine.next(this@MainActivity) }) {
                                                        Icon(androidx.compose.material.icons.Icons.Rounded.SkipNext, null)
                                                    }
                                                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { MusicEngine.stopAll(this@MainActivity) }) {
                                                        Icon(androidx.compose.material.icons.Icons.Rounded.Close, null, modifier = Modifier.size(18.dp))
                                                    }
                                                }
                                            }
                                        }
                                    NavigationBar(
                                        containerColor = MaterialTheme.colorScheme.surface,
                                        tonalElevation = 2.dp
                                    ) {
                                        NavigationBarItem(
                                            selected = currentRoute is AppRoute.Home,
                                            onClick = { switchTab(AppRoute.Home) },
                                            icon = { Icon(androidx.compose.material.icons.Icons.Rounded.Home, contentDescription = null) },
                                            label = { Text(if (isPt) "Início" else "Home") }
                                        )
                                        NavigationBarItem(
                                            selected = currentRoute is AppRoute.Explorer,
                                            onClick = { if (currentRoute is AppRoute.Explorer) explorerRootTick++; switchTab(AppRoute.Explorer(rootStoragePath)) },
                                            icon = { Icon(androidx.compose.material.icons.Icons.Rounded.Folder, contentDescription = null) },
                                            label = { Text(if (isPt) "Arquivos" else "Files") }
                                        )
                                        NavigationBarItem(
                                            selected = currentRoute is AppRoute.MediaHub,
                                            onClick = { switchTab(AppRoute.MediaHub) },
                                            icon = { Icon(androidx.compose.material.icons.Icons.Rounded.PermMedia, contentDescription = null) },
                                            label = { Text(if (isPt) "Mídia" else "Media") }
                                        )
                                        NavigationBarItem(
                                            selected = currentRoute is AppRoute.ToolsHub,
                                            onClick = { switchTab(AppRoute.ToolsHub) },
                                            icon = { Icon(androidx.compose.material.icons.Icons.Rounded.Build, contentDescription = null) },
                                            label = { Text(if (isPt) "Ferramentas" else "Tools") }
                                        )
                                    }
                                    }
                                }
                            }
                        ) { innerPadding ->
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(bottom = if (showBottomBar) innerPadding.calculateBottomPadding() else 0.dp)
                            ) {
                                if (showTvRail) {
                                    NavigationRail(
                                        containerColor = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier.fillMaxHeight().padding(vertical = 8.dp)
                                    ) {
                                        NavigationRailItem(
                                            selected = currentRoute is AppRoute.Home,
                                            onClick = { switchTab(AppRoute.Home) },
                                            icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                                            label = { Text(if (isPt) "Início" else "Home") },
                                            colors = NavigationRailItemDefaults.colors(
                                                selectedIconColor = IkariTeal,
                                                selectedTextColor = IkariTeal,
                                                indicatorColor = IkariTeal.copy(alpha = 0.22f)
                                            ),
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp).tvFocusHighlight(RoundedCornerShape(12.dp), borderWidth = 2.dp, focusScale = 1.0f)
                                        )
                                        NavigationRailItem(
                                            selected = currentRoute is AppRoute.Explorer,
                                            onClick = { if (currentRoute is AppRoute.Explorer) explorerRootTick++; switchTab(AppRoute.Explorer(rootStoragePath)) },
                                            icon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                                            label = { Text(if (isPt) "Arquivos" else "Files") },
                                            colors = NavigationRailItemDefaults.colors(
                                                selectedIconColor = IkariTeal,
                                                selectedTextColor = IkariTeal,
                                                indicatorColor = IkariTeal.copy(alpha = 0.22f)
                                            ),
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp).tvFocusHighlight(RoundedCornerShape(12.dp), borderWidth = 2.dp, focusScale = 1.0f)
                                        )
                                        NavigationRailItem(
                                            selected = currentRoute is AppRoute.MediaHub,
                                            onClick = { switchTab(AppRoute.MediaHub) },
                                            icon = { Icon(Icons.Rounded.PermMedia, contentDescription = null) },
                                            label = { Text(if (isPt) "Mídia" else "Media") },
                                            colors = NavigationRailItemDefaults.colors(
                                                selectedIconColor = IkariTeal,
                                                selectedTextColor = IkariTeal,
                                                indicatorColor = IkariTeal.copy(alpha = 0.22f)
                                            ),
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp).tvFocusHighlight(RoundedCornerShape(12.dp), borderWidth = 2.dp, focusScale = 1.0f)
                                        )
                                        NavigationRailItem(
                                            selected = currentRoute is AppRoute.FtpHost,
                                            onClick = { switchTab(AppRoute.FtpHost) },
                                            icon = { Icon(Icons.Rounded.WifiTethering, contentDescription = null) },
                                            label = { Text("FTP Host") },
                                            colors = NavigationRailItemDefaults.colors(
                                                selectedIconColor = IkariTeal,
                                                selectedTextColor = IkariTeal,
                                                indicatorColor = IkariTeal.copy(alpha = 0.22f)
                                            ),
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp).tvFocusHighlight(RoundedCornerShape(12.dp), borderWidth = 2.dp, focusScale = 1.0f)
                                        )
                                        NavigationRailItem(
                                            selected = currentRoute is AppRoute.ToolsHub,
                                            onClick = { switchTab(AppRoute.ToolsHub) },
                                            icon = { Icon(Icons.Rounded.Build, contentDescription = null) },
                                            label = { Text(if (isPt) "Ferram." else "Tools") },
                                            colors = NavigationRailItemDefaults.colors(
                                                selectedIconColor = IkariTeal,
                                                selectedTextColor = IkariTeal,
                                                indicatorColor = IkariTeal.copy(alpha = 0.22f)
                                            ),
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp).tvFocusHighlight(RoundedCornerShape(12.dp), borderWidth = 2.dp, focusScale = 1.0f)
                                        )
                                    }
                                }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                AnimatedContent(
                                    targetState = currentRoute,
                                    transitionSpec = {
                                        fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(120))
                                    },
                                    label = "routeTransition"
                                ) { route ->
                                    when (route) {
                                        is AppRoute.Home -> HomeScreen(
                                            prefs = prefs,
                                            ftpState = ftpState,
                                            isPt = isPt,
                                            onNavigate = navigate
                                        )
                                        is AppRoute.MediaHub -> MediaHubScreen(
                                            isPt = isPt,
                                            onNavigate = navigate
                                        )
                                        is AppRoute.ToolsHub -> ToolsHubScreen(
                                            isPt = isPt,
                                            onNavigate = navigate
                                        )
                                        is AppRoute.Explorer -> androidx.compose.runtime.key(route.initialPath, explorerRootTick) { ExplorerScreen(
                                            initialPath = route.initialPath,
                                            prefs = prefs,
                                            isPt = isPt,
                                            onBackHome = popBack,
                                            onNavigate = navigate
                                        )
                                        }
                                        is AppRoute.VideoPlayer -> VideoPlayerScreen(
                                            path = route.path,
                                            prefs = prefs,
                                            isPt = isPt,
                                            onBack = popBack,
                                            onCastTv = { navigate(AppRoute.TvCast(it)) }
                                        )
                                        is AppRoute.MusicPlayer -> MusicPlayerScreen(
                                            initialPath = route.initialPath,
                                            prefs = prefs,
                                            isPt = isPt,
                                            onBack = popBack
                                        )
                                        is AppRoute.TextEditor -> TextEditorScreen(
                                            path = route.path,
                                            isPt = isPt,
                                            onBack = popBack
                                        )
                                        is AppRoute.PdfViewer -> PdfViewerScreen(
                                            path = route.path,
                                            isPt = isPt,
                                            onBack = popBack
                                        )
                                        is AppRoute.EpubReader -> EpubReaderScreen(
                                            path = route.path,
                                            prefs = prefs,
                                            isPt = isPt,
                                            onBack = popBack
                                        )
                                        is AppRoute.CategoryBrowser -> CategoryBrowserScreen(
                                            category = route.category,
                                            isPt = isPt,
                                            onBack = popBack,
                                            onNavigate = navigate
                                        )
                                        is AppRoute.TvCast -> TvCastScreen(
                                            path = route.path,
                                            isPt = isPt,
                                            onBack = popBack
                                        )
                                        is AppRoute.ImageEditor -> ImageEditorScreen(
                                            path = route.path,
                                            isPt = isPt,
                                            onBack = popBack
                                        )
                                        is AppRoute.ArchiveBrowser -> ArchiveBrowserScreen(
                                            path = route.path,
                                            isPt = isPt,
                                            onBack = popBack,
                                            onExtracted = { destPath ->
                                                popBack()
                                                navigate(AppRoute.Explorer(destPath))
                                            }
                                        )
                                        is AppRoute.QrScanner -> QrScannerScreen(
                                            isPt = isPt,
                                            onBack = popBack,
                                            onQrScanned = { scanned ->
                                                popBack()
                                                navigate(AppRoute.FtpClient(scanned))
                                            }
                                        )
                                        is AppRoute.FtpHost -> FtpHostScreen(
                                            prefs = prefs,
                                            ftpState = ftpState,
                                            isPt = isPt,
                                            onBack = popBack
                                        )
                                        is AppRoute.FtpClient -> FtpClientScreen(
                                            initialUrl = route.initialUrl,
                                            prefs = prefs,
                                            isPt = isPt,
                                            onBack = popBack,
                                            onOpenScanner = { navigate(AppRoute.QrScanner) },
                                            onNavigate = navigate
                                        )
                                        is AppRoute.StorageAnalyzer -> StorageAnalyzerScreen(
                                            isPt = isPt,
                                            onBack = popBack,
                                            onOpenExplorer = { navigate(AppRoute.Explorer(it)) }
                                        )
                                        is AppRoute.Duplicates -> DuplicatesScreen(
                                            isPt = isPt,
                                            onBack = popBack
                                        )
                                        is AppRoute.CacheCleaner -> CacheCleanerScreen(
                                            isPt = isPt,
                                            onBack = popBack
                                        )
                                        is AppRoute.ApkFinder -> ApkFinderScreen(
                                            isPt = isPt,
                                            onBack = popBack,
                                            onOpenFolder = { folder -> navigate(AppRoute.Explorer(folder)) }
                                        )
                                        is AppRoute.AppManager -> AppManagerScreen(
                                            isPt = isPt,
                                            onBack = popBack
                                        )
                                        is AppRoute.PrivateVault -> PrivateVaultScreen(
                                            prefs = prefs,
                                            isPt = isPt,
                                            onBack = popBack,
                                            onNavigate = navigate
                                        )
                                        is AppRoute.Trash -> TrashScreen(
                                            isPt = isPt,
                                            onBack = popBack
                                        )
                                        is AppRoute.FolderCompare -> FolderCompareScreen(
                                            isPt = isPt,
                                            onBack = popBack
                                        )
                                        is AppRoute.FavoritesTags -> FavoritesTagsScreen(
                                            prefs = prefs,
                                            isPt = isPt,
                                            onBack = popBack,
                                            onNavigate = navigate
                                        )
                                        is AppRoute.Settings -> SettingsScreen(
                                            prefs = prefs,
                                            themeMode = themeMode,
                                            lang = lang,
                                            onThemeChange = {
                                                themeMode = it
                                                prefs.themeMode = it
                                            },
                                            onLangChange = {
                                                lang = it
                                                prefs.language = it
                                            },
                                            onBack = popBack
                                        )
                                        is AppRoute.About -> AboutScreen(
                                            isPt = isPt,
                                            onBack = popBack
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
        }
    }

    private fun resolveIncomingIntent(intent: Intent?): AppRoute? {
        when (intent?.getStringExtra(com.mazokazorb.ikarifiles.widget.IkariWidgetUpdater.EXTRA_OPEN_ROUTE)) {
            "ftp_host" -> return AppRoute.FtpHost
            "explorer" -> return AppRoute.Explorer(Environment.getExternalStorageDirectory().absolutePath)
            "cache_cleaner" -> return AppRoute.CacheCleaner
            "music" -> return AppRoute.MusicPlayer(null)
        }
        if (intent?.action != Intent.ACTION_VIEW) return null
        val uri = intent.data ?: return null
        val localFile = when (uri.scheme) {
            "file" -> uri.path?.let { File(it) }
            "content" -> copyContentUriToCache(uri)
            else -> null
        } ?: return null
        return when (classifyExtension(localFile.extension)) {
            FileCategory.ARCHIVE -> AppRoute.ArchiveBrowser(localFile.absolutePath)
            FileCategory.VIDEO -> AppRoute.VideoPlayer(localFile.absolutePath)
            FileCategory.AUDIO -> AppRoute.MusicPlayer(localFile.absolutePath)
            FileCategory.IMAGE -> AppRoute.ImageEditor(localFile.absolutePath)
            FileCategory.PDF -> AppRoute.PdfViewer(localFile.absolutePath)
            FileCategory.DOCUMENT -> if (localFile.extension.equals("epub", true)) AppRoute.EpubReader(localFile.absolutePath) else null
            FileCategory.TEXT -> AppRoute.TextEditor(localFile.absolutePath)
            else -> null
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSplitInstallStatus(intent)
        resolveIncomingIntent(intent)?.let { pendingIntentRoute.value = it }
    }

    private fun handleSplitInstallStatus(incoming: Intent?) {
        if (incoming?.action != SplitApkInstaller.ACTION_SPLIT_INSTALL_STATUS) return
        val status = incoming.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    incoming.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    incoming.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    runCatching { startActivity(confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                Toast.makeText(this, "Pacote instalado com sucesso!", Toast.LENGTH_SHORT).show()
            }
            else -> {
                val msg = incoming.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Falha na instalação ($status)"
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun copyContentUriToCache(uri: Uri): File? {
        return runCatching {
            val name = contentResolver.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (c.moveToFirst() && idx >= 0) c.getString(idx) else null
            } ?: "shared_file"
            val dir = File(cacheDir, "opened").apply { mkdirs() }
            val dst = File(dir, name)
            contentResolver.openInputStream(uri)?.use { inp ->
                FileOutputStream(dst).use { out -> inp.copyTo(out, 65536) }
            }
            dst
        }.getOrNull()
    }
}

@Composable
private fun OnboardingScreen(
    themeMode: AppThemeMode,
    isPt: Boolean,
    onThemeChange: (AppThemeMode) -> Unit,
    onContinue: () -> Unit
) {
    val context = LocalContext.current
    val legacyLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { onContinue() }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Rounded.FolderOpen, null, tint = IkariTeal, modifier = Modifier.size(72.dp))
        Spacer(Modifier.height(16.dp))
        Text("IkariFiles", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            if (isPt) "Para gerenciar arquivos, compactar ZIP/7Z/RAR, reproduzir mídia e compartilhar via FTP, conceda acesso ao armazenamento."
            else "To manage files, handle ZIP/7Z/RAR, play media, and share over FTP, grant storage access.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)), selected = themeMode == AppThemeMode.DARK, onClick = { onThemeChange(AppThemeMode.DARK) }, label = { Text(if (isPt) "Escuro" else "Dark") })
            FilterChip(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)), selected = themeMode == AppThemeMode.LIGHT, onClick = { onThemeChange(AppThemeMode.LIGHT) }, label = { Text(if (isPt) "Claro" else "Light") })
            FilterChip(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)), selected = themeMode == AppThemeMode.OLED, onClick = { onThemeChange(AppThemeMode.OLED) }, label = { Text("OLED") })
        }
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                                data = Uri.parse("package:${context.packageName}")
                            }
                        )
                    }.onFailure {
                        runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
                    }
                    onContinue()
                } else {
                    legacyLauncher.launch(
                        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    )
                }
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = IkariTeal, contentColor = MaterialTheme.colorScheme.onPrimary)
        ) {
            Text(if (isPt) "Conceder acesso e começar" else "Grant access & start", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = onContinue) { Text(if (isPt) "Agora não" else "Not now") }
    }
}
