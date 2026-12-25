package com.mazokazorb.ikarifiles.ui.screens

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
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.model.*
import com.mazokazorb.ikarifiles.storage.StorageTools
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// === STORAGE ANALYZER ===
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageAnalyzerScreen(
    isPt: Boolean,
    onBack: () -> Unit,
    onOpenExplorer: (String) -> Unit
) {
    var breakdown by remember { mutableStateOf<StorageTools.StorageBreakdown?>(null) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        loading = true
        breakdown = withContext(Dispatchers.IO) { StorageTools.analyzeStorage() }
        loading = false
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
                title = { Text(if (isPt) "Analisador de Espaço" else "Storage Analyzer", fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        if (loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(color = IkariTeal)
                    Text(if (isPt) "Analisando arquivos..." else "Analyzing storage...")
                }
            }
        } else {
            val data = breakdown ?: return@Scaffold
            val total = data.totalScanned.coerceAtLeast(1L)
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Text(
                        "${if (isPt) "Total analisado:" else "Total scanned:"} ${FormatUtils.formatBytes(total)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                items(data.byCategory.entries.sortedByDescending { it.value }, key = { it.key.name }) { (cat, bytes) ->
                    val frac = (bytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(cat.name, fontWeight = FontWeight.Medium)
                            Text("${FormatUtils.formatBytes(bytes)} (${(frac * 100).toInt()}%)", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        LinearProgressIndicator(
                            progress = { frac },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                            color = IkariTeal
                        )
                    }
                }
                item {
                    Spacer(Modifier.height(8.dp))
                    Text(if (isPt) "Maiores arquivos" else "Largest files", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                items(data.largestFiles, key = { it.absolutePath }) { f ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusHighlight(RoundedCornerShape(12.dp), focusScale = 1.02f)
                            .clickable { f.parentFile?.let { onOpenExplorer(it.absolutePath) } }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                            Text(f.parent ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(FormatUtils.formatBytes(f.length()), fontSize = 12.sp, color = IkariTeal, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

