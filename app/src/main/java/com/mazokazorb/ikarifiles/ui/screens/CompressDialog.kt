package com.mazokazorb.ikarifiles.ui.screens

import android.widget.Toast
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.archive.ArchiveManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class SplitOption(val labelPt: String, val labelEn: String, val bytes: Long)

private val SPLIT_OPTIONS = listOf(
    SplitOption("Sem divisão", "No split", 0L),
    SplitOption("10 MB", "10 MB", 10L * 1024L * 1024L),
    SplitOption("25 MB", "25 MB", 25L * 1024L * 1024L),
    SplitOption("50 MB", "50 MB", 50L * 1024L * 1024L),
    SplitOption("100 MB", "100 MB", 100L * 1024L * 1024L)
)

@Composable
fun CompressDialog(
    selectedPaths: Set<String>,
    currentDir: File,
    isPt: Boolean,
    onDismiss: () -> Unit,
    onSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var arcName by remember { mutableStateOf("arquivo") }
    var fmt by remember { mutableStateOf(ArchiveManager.Format.ZIP) }
    var zipPass by remember { mutableStateOf("") }
    var splitBytes by remember { mutableLongStateOf(0L) }
    var working by remember { mutableStateOf(false) }
    var currentFile by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = { if (!working) onDismiss() },
        title = { Text(if (isPt) "Compactar (${selectedPaths.size})" else "Compress (${selectedPaths.size})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = arcName,
                    onValueChange = { arcName = it },
                    label = { Text(if (isPt) "Nome" else "Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ArchiveManager.Format.entries.forEach { f ->
                        FilterChip(
                            selected = fmt == f,
                            onClick = { fmt = f },
                            label = { Text(f.label, fontSize = 11.sp, maxLines = 1) }
                        )
                    }
                }
                if (fmt == ArchiveManager.Format.ZIP) {
                    OutlinedTextField(
                        value = zipPass,
                        onValueChange = { zipPass = it },
                        label = { Text(if (isPt) "Senha AES-256 (opcional)" else "AES-256 password (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        if (isPt) "Dividir em volumes (.z01, .zip):" else "Split into volumes (.z01, .zip):",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SPLIT_OPTIONS.forEach { opt ->
                            FilterChip(
                                selected = splitBytes == opt.bytes,
                                onClick = { splitBytes = opt.bytes },
                                label = { Text(if (isPt) opt.labelPt else opt.labelEn, fontSize = 11.sp, maxLines = 1) }
                            )
                        }
                    }
                }
                if (working) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    currentFile?.let { Text(it, fontSize = 11.sp, maxLines = 1, color = MaterialTheme.colorScheme.primary) }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !working,
                onClick = {
                    working = true
                    val sources = selectedPaths.map { File(it) }
                    val cleanName = arcName.trim().ifBlank { "arquivo" }
                    val outFile = File(currentDir, "$cleanName.${fmt.ext}")
                    scope.launch {
                        val res = runCatching {
                            withContext(Dispatchers.IO) {
                                ArchiveManager.compress(
                                    sources = sources,
                                    outputFile = outFile,
                                    format = fmt,
                                    password = zipPass.ifBlank { null },
                                    splitSizeBytes = if (fmt == ArchiveManager.Format.ZIP) splitBytes else 0L,
                                    onProgress = { name -> currentFile = name }
                                )
                            }
                        }
                        working = false
                        currentFile = null
                        Toast.makeText(
                            context,
                            if (res.isSuccess) {
                                if (isPt) "${outFile.name} criado!" else "${outFile.name} created!"
                            } else {
                                res.exceptionOrNull()?.localizedMessage ?: "Erro"
                            },
                            Toast.LENGTH_SHORT
                        ).show()
                        onSuccess()
                    }
                }
            ) { Text(if (isPt) "Compactar" else "Compress") }
        },
        dismissButton = {
            TextButton(enabled = !working, onClick = onDismiss) {
                Text(if (isPt) "Cancelar" else "Cancel")
            }
        }
    )
}
