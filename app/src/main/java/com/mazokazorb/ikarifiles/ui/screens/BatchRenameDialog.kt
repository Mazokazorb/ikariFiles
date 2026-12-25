package com.mazokazorb.ikarifiles.ui.screens

import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import java.io.File

internal fun computeBatchRenamedName(
    original: File,
    index: Int,
    prefix: String,
    suffix: String,
    findText: String,
    replaceText: String,
    addNumbering: Boolean
): String {
    val isDir = original.isDirectory
    val baseName = if (isDir) original.name else original.nameWithoutExtension
    val ext = if (isDir || original.extension.isBlank()) "" else ".${original.extension}"
    var core = if (findText.isNotEmpty()) baseName.replace(findText, replaceText) else baseName
    if (prefix.isNotEmpty()) core = "$prefix$core"
    if (suffix.isNotEmpty()) core = "$core$suffix"
    if (addNumbering) core = "${core}_${"%03d".format(index + 1)}"
    return "$core$ext"
}

@Composable
fun BatchRenameDialog(
    files: List<File>,
    isPt: Boolean,
    onDismiss: () -> Unit,
    onApply: (renamedCount: Int) -> Unit
) {
    var prefix by remember { mutableStateOf("") }
    var suffix by remember { mutableStateOf("") }
    var findText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var addNumbering by remember { mutableStateOf(true) }

    val preview = remember(files, prefix, suffix, findText, replaceText, addNumbering) {
        files.mapIndexed { idx, f ->
            f to computeBatchRenamedName(f, idx, prefix, suffix, findText, replaceText, addNumbering)
        }
    }

    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (isPt) "Renomear em lote (${files.size})" else "Batch rename (${files.size})",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = prefix,
                    onValueChange = { prefix = it },
                    label = { Text(if (isPt) "Prefixo" else "Prefix") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = suffix,
                    onValueChange = { suffix = it },
                    label = { Text(if (isPt) "Sufixo" else "Suffix") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = findText,
                        onValueChange = { findText = it },
                        label = { Text(if (isPt) "Substituir" else "Find") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = replaceText,
                        onValueChange = { replaceText = it },
                        label = { Text(if (isPt) "Por" else "Replace") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(if (isPt) "Numerar (_001, _002...)" else "Number (_001, _002...)", fontSize = 13.sp)
                    Switch(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(16.dp), focusScale = 1.05f), checked = addNumbering, onCheckedChange = { addNumbering = it })
                }
                HorizontalDivider(thickness = 0.5.dp)
                Text(if (isPt) "Prévia:" else "Preview:", fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = IkariTeal)
                preview.take(4).forEach { (orig, next) ->
                    Text(
                        "${orig.name} → $next",
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (preview.size > 4) {
                    Text("+${preview.size - 4}...", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                var okCount = 0
                preview.forEach { (orig, newName) ->
                    if (newName.isNotBlank() && newName != orig.name) {
                        val target = File(orig.parentFile, newName)
                        if (!target.exists() && orig.renameTo(target)) okCount++
                    }
                }
                onApply(okCount)
            }) {
                Text(if (isPt) "Aplicar" else "Apply", color = IkariTeal, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = onDismiss) { Text(if (isPt) "Cancelar" else "Cancel") }
        }
    )
}
