package com.mazokazorb.ikarifiles.ui.screens

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.BorderStroke
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.mazokazorb.ikarifiles.model.*
import com.mazokazorb.ikarifiles.storage.StorageTools
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.util.FormatUtils
import com.mazokazorb.ikarifiles.util.SplitApkInstaller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// === APK FINDER ===
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApkFinderScreen(
    isPt: Boolean,
    onBack: () -> Unit,
    onOpenFolder: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var apks by remember { mutableStateOf<List<ApkInfoItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        loading = true
        apks = withContext(Dispatchers.IO) { StorageTools.findApks(context) }
        loading = false
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
                title = { Text(if (isPt) "Localizador de APKs (${apks.size})" else "APK Finder (${apks.size})", fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        if (loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = IkariTeal)
            }
        } else if (apks.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text(if (isPt) "Nenhum arquivo APK encontrado." else "No APK files found.")
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(apks, key = { it.file.absolutePath }) { apk ->
                    val parentPath = apk.file.parent ?: ""
                    Card(
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().tvFocusHighlight(RoundedCornerShape(12.dp)).clickable {
                            if (parentPath.isNotBlank()) onOpenFolder(parentPath)
                        }
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val bmp = remember(apk.icon) { runCatching { apk.icon?.toBitmap(64, 64)?.asImageBitmap() }.getOrNull() }
                                if (bmp != null) {
                                    Image(bitmap = bmp, contentDescription = null, modifier = Modifier.size(44.dp))
                                } else {
                                    Icon(Icons.Rounded.Android, null, tint = IkariTeal, modifier = Modifier.size(40.dp))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("${apk.appName} v${apk.versionName}", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(apk.installedStatus, fontSize = 11.sp, color = IkariTeal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(FormatUtils.formatBytes(apk.sizeBytes), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (parentPath.isNotBlank()) {
                                        Text(
                                            parentPath,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { if (parentPath.isNotBlank()) onOpenFolder(parentPath) }) {
                                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = IkariTeal, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (isPt) "Abrir pasta" else "Folder", fontSize = 12.sp, color = IkariTeal, maxLines = 1)
                                }
                                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { if (SplitApkInstaller.isSplitBundle(apk.file)) { scope.launch(Dispatchers.IO) { SplitApkInstaller.install(context, apk.file, isPt) } } else FormatUtils.installApk(context, apk.file) }) {
                                    Icon(Icons.Rounded.InstallMobile, contentDescription = null, tint = IkariTeal, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (isPt) "Instalar" else "Install", fontSize = 12.sp, color = IkariTeal, maxLines = 1)
                                }
                                IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = {
                                    scope.launch {
                                        val ok = withContext(Dispatchers.IO) { runCatching { apk.file.delete() }.getOrDefault(false) }
                                        if (ok) {
                                            apks = apks.filterNot { it.file.absolutePath == apk.file.absolutePath }
                                            Toast.makeText(context, if (isPt) "APK excluído" else "APK deleted", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

