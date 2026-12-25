package com.mazokazorb.ikarifiles.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// === INSTALLED APP MANAGER ===
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppManagerScreen(
    isPt: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var includeSystem by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(includeSystem) {
        loading = true
        apps = withContext(Dispatchers.IO) { StorageTools.listInstalledApps(context, includeSystem) }
        loading = false
    }

    val filtered = remember(apps, search) {
        if (search.isBlank()) apps
        else apps.filter { it.appName.contains(search, true) || it.packageName.contains(search, true) }
    }

    BackHandler(enabled = search.isNotBlank()) { search = "" }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
                title = { Text(if (isPt) "Apps Instalados (${filtered.size})" else "Installed Apps (${filtered.size})", fontWeight = FontWeight.Bold) },
                actions = {
                    FilterChip(
                        selected = includeSystem,
                        onClick = { includeSystem = !includeSystem },
                        label = { Text(if (isPt) "Sistema" else "System", fontSize = 11.sp) },
                        modifier = Modifier.padding(end = 8.dp).tvFocusHighlight(RoundedCornerShape(12.dp))
                    )
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text(if (isPt) "Buscar app ou pacote..." else "Search app or package...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
            )
            if (loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = IkariTeal)
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filtered, key = { it.packageName }) { app ->
                        Card(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val bmp = remember(app.icon) { runCatching { app.icon?.toBitmap(64, 64)?.asImageBitmap() }.getOrNull() }
                                if (bmp != null) {
                                    Image(bitmap = bmp, contentDescription = null, modifier = Modifier.size(44.dp))
                                } else {
                                    Icon(Icons.Rounded.Apps, null, modifier = Modifier.size(40.dp))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(app.appName, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("v${app.versionName} • ${FormatUtils.formatBytes(app.sizeBytes)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(app.packageName, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = {
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) { runCatching { StorageTools.exportInstalledApk(app) } }
                                        res.onSuccess { file ->
                                            android.media.MediaScannerConnection.scanFile(
                                                context,
                                                arrayOf(file.absolutePath),
                                                arrayOf("application/vnd.android.package-archive"),
                                                null
                                            )
                                        }
                                        Toast.makeText(
                                            context,
                                            res.fold(
                                                { "${if (isPt) "Extraído em Downloads:" else "Exported to Downloads:"} ${it.name}" },
                                                { it.localizedMessage ?: "Error" }
                                            ),
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }) {
                                    Icon(Icons.Rounded.SaveAlt, contentDescription = "Export APK", tint = IkariTeal)
                                }
                                IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                            data = Uri.parse("package:${app.packageName}")
                                        })
                                    }
                                }) {
                                    Icon(Icons.Rounded.Info, contentDescription = "App info")
                                }
                                if (!app.isSystem) {
                                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_DELETE).apply {
                                                data = Uri.parse("package:${app.packageName}")
                                            })
                                        }
                                    }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Uninstall", tint = MaterialTheme.colorScheme.error)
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
