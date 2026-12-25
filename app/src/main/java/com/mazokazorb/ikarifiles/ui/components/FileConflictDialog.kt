package com.mazokazorb.ikarifiles.ui.components

import android.os.StatFs
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import java.io.File

enum class ConflictResolution {
    REPLACE,
    SKIP,
    KEEP_BOTH
}

object FileConflictHelper {
    /**
     * Checks if [targetDir] has enough free space to receive [requiredBytes] (with a small 1 MB safety margin).
     */
    fun hasEnoughSpace(targetDir: File, requiredBytes: Long): Boolean {
        if (requiredBytes <= 0L) return true
        return runCatching {
            val probe = if (targetDir.exists()) targetDir else (targetDir.parentFile ?: targetDir)
            val stat = StatFs(probe.absolutePath)
            stat.availableBytes >= requiredBytes + (1024L * 1024L)
        }.getOrDefault(true)
    }

    /**
     * Computes a non-colliding file name in [dir] (e.g. `photo (1).jpg`).
     */
    fun uniqueTarget(dir: File, originalName: String): File {
        val base = File(dir, originalName)
        if (!base.exists()) return base
        val dot = originalName.lastIndexOf('.')
        val stem = if (dot > 0) originalName.substring(0, dot) else originalName
        val ext = if (dot > 0) originalName.substring(dot) else ""
        var counter = 1
        while (true) {
            val candidate = File(dir, "$stem ($counter)$ext")
            if (!candidate.exists()) return candidate
            counter++
        }
    }
}

/**
 * Shared conflict-resolution dialog used when copying, moving, or extracting files
 * that collide with an existing item at the destination.
 */
@Composable
fun FileConflictDialog(
    fileName: String,
    isPt: Boolean,
    onResolve: (resolution: ConflictResolution, applyToAll: Boolean) -> Unit,
    onCancel: () -> Unit
) {
    var applyToAll by remember { mutableStateOf(false) }

    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onCancel,
        title = {
            Text(
                if (isPt) "Arquivo já existe" else "File already exists",
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (isPt) "Já existe um item chamado \"$fileName\" nesta pasta. O que deseja fazer?"
                    else "An item named \"$fileName\" already exists here. What would you like to do?",
                    fontSize = 13.sp
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusHighlight(RoundedCornerShape(8.dp))
                        .clickable { applyToAll = !applyToAll }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = applyToAll, onCheckedChange = { applyToAll = it })
                    Text(
                        if (isPt) "Aplicar a todos os conflitos" else "Apply to all conflicts",
                        fontSize = 13.sp
                    )
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
                    onClick = { onResolve(ConflictResolution.SKIP, applyToAll) }
                ) {
                    Text(if (isPt) "Pular" else "Skip")
                }
                TextButton(
                    modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
                    onClick = { onResolve(ConflictResolution.KEEP_BOTH, applyToAll) }
                ) {
                    Text(if (isPt) "Manter ambos" else "Keep both")
                }
            }
        },
        confirmButton = {
            Button(
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
                onClick = { onResolve(ConflictResolution.REPLACE, applyToAll) }
            ) {
                Text(if (isPt) "Substituir" else "Replace")
            }
        }
    )
}
