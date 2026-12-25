package com.mazokazorb.ikarifiles.ui.screens

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.model.*
import com.mazokazorb.ikarifiles.storage.StorageTools
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// === CACHE & JUNK CLEANER (Direct, no Accessibility) ===
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CacheCleanerScreen(
    isPt: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<JunkItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    fun scan() {
        scope.launch {
            loading = true
            items = withContext(Dispatchers.IO) { StorageTools.scanJunk(context) }
            loading = false
        }
    }

    LaunchedEffect(Unit) { scan() }

    val selectedBytes = items.filter { it.selected }.sumOf { it.sizeBytes }
    val allSelected = items.isNotEmpty() && items.all { it.selected }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
                title = { Text(if (isPt) "Limpador de Cache" else "Cache Cleaner", fontWeight = FontWeight.Bold) },
                actions = {
                    if (items.isNotEmpty() && !loading) {
                        TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                            val target = !allSelected
                            items = items.map { it.copy(selected = target) }
                        }) {
                            Text(
                                if (allSelected) (if (isPt) "Desmarcar" else "Clear")
                                else (if (isPt) "Selecionar tudo" else "Select all"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = IkariTeal
                            )
                        }
                    }
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { scan() }) { Icon(Icons.Rounded.Refresh, null) }
                }
            )
        },
        bottomBar = {
            if (items.isNotEmpty() && !loading) {
                Surface(tonalElevation = 3.dp) {
                    Button(onClick = {
                            scope.launch {
                                val (count, freed) = withContext(Dispatchers.IO) { StorageTools.cleanJunk(items) }
                                Toast.makeText(
                                    context,
                                    if (isPt) "$count itens limpos (${FormatUtils.formatBytes(freed)})"
                                    else "Cleaned $count items (${FormatUtils.formatBytes(freed)})",
                                    Toast.LENGTH_LONG
                                ).show()
                                scan()
                            }
                        },
                        modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(16.dp)
                            .height(50.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = IkariTeal, contentColor = MaterialTheme.colorScheme.onPrimary)
                    ) {
                        Icon(Icons.Rounded.CleaningServices, null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${if (isPt) "Limpar agora" else "Clean now"} (${FormatUtils.formatBytes(selectedBytes)})",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    ) { padding ->
        if (loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = IkariTeal)
            }
        } else if (items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text(if (isPt) "Tudo limpo! Nenhum lixo acessível encontrado." else "All clean! No accessible junk found.")
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(items.size, key = { idx -> items[idx].file.absolutePath }) { idx ->
                    val item = items[idx]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusHighlight(RoundedCornerShape(12.dp))
                            .clickable {
                                items = items.toMutableList().also { it[idx] = item.copy(selected = !item.selected) }
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = item.selected,
                            onCheckedChange = {
                                items = items.toMutableList().also { list -> list[idx] = item.copy(selected = it) }
                            }
                        )
                        Column(Modifier.weight(1f)) {
                            Text(item.label, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.type.name, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(FormatUtils.formatBytes(item.sizeBytes), fontSize = 12.sp, color = IkariTeal)
                    }
                }
            }
        }
    }
}

