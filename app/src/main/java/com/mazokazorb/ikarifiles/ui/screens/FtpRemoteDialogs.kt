package com.mazokazorb.ikarifiles.ui.screens

import androidx.compose.foundation.shape.CircleShape
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mazokazorb.ikarifiles.model.FtpRemoteEntry
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import com.mazokazorb.ikarifiles.util.FormatUtils

@Composable
fun FtpEntryDetailsDialog(
    entry: FtpRemoteEntry,
    streamUrl: String?,
    isPt: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (isPt) "Detalhes do item" else "Item details",
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DetailRow(if (isPt) "Nome" else "Name", entry.name)
                DetailRow(
                    if (isPt) "Tipo" else "Type",
                    if (entry.isDirectory) (if (isPt) "Pasta" else "Folder")
                    else entry.name.substringAfterLast('.', if (isPt) "Arquivo" else "File").uppercase()
                )
                if (!entry.isDirectory) {
                    DetailRow(
                        if (isPt) "Tamanho" else "Size",
                        "${FormatUtils.formatBytes(entry.sizeBytes)} (${entry.sizeBytes} bytes)"
                    )
                }
                if (entry.rawDate.isNotBlank()) {
                    DetailRow(if (isPt) "Modificado" else "Modified", entry.rawDate)
                }
                DetailRow(if (isPt) "Caminho remoto" else "Remote path", entry.path, mono = true)
                if (!entry.isDirectory && !streamUrl.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (isPt) "Link direto de stream (HTTP):" else "Direct HTTP stream link:",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = IkariTeal
                    )
                    Text(
                        streamUrl,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                    val toCopy = if (!entry.isDirectory && !streamUrl.isNullOrBlank()) streamUrl else entry.path
                    FormatUtils.copyToClipboard(
                        context,
                        "FTP Path",
                        toCopy,
                        if (isPt) "Copiado!" else "Copied!"
                    )
                },
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))
            ) {
                Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isPt) "Copiar link/caminho" else "Copy link/path")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss,
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))
            ) {
                Text(if (isPt) "Fechar" else "Close")
            }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String, mono: Boolean = false) {
    Column {
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default
        )
    }
}

@Composable
fun FtpImagePreviewDialog(
    name: String,
    bytes: ByteArray,
    indexText: String? = null,
    onPrev: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val bitmap = remember(bytes) {
        runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier.onKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown) {
                    when (ev.key) {
                        Key.DirectionLeft -> if (onPrev != null) { onPrev(); true } else false
                        Key.DirectionRight -> if (onNext != null) { onNext(); true } else false
                        else -> false
                    }
                } else false
            }
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            name,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            maxLines = 1
                        )
                        if (indexText != null) {
                            Text(
                                indexText,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onDismiss,
                        modifier = Modifier.tvFocusHighlight(CircleShape)
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 200.dp, max = 420.dp)
                    )
                } else {
                    Text(
                        "Não foi possível exibir a imagem na memória.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp)
                    )
                }
                if (onPrev != null || onNext != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalIconButton(
                            enabled = onPrev != null,
                            onClick = { onPrev?.invoke() },
                            modifier = Modifier.tvFocusHighlight(CircleShape)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Previous")
                        }
                        if (indexText != null) {
                            Text(indexText, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FilledTonalIconButton(
                            enabled = onNext != null,
                            onClick = { onNext?.invoke() },
                            modifier = Modifier.tvFocusHighlight(CircleShape)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Next")
                        }
                    }
                }
            }
        }
    }
}
