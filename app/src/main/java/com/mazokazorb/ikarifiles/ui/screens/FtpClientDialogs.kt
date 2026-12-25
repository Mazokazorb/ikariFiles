package com.mazokazorb.ikarifiles.ui.screens

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mazokazorb.ikarifiles.model.FtpRemoteEntry
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight

@Composable
internal fun FtpDeleteConfirmDialog(
    targets: List<FtpRemoteEntry>,
    isPt: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onDismiss,
        title = { Text(if (isPt) "Excluir no FTP?" else "Delete on FTP?") },
        text = {
            Text(
                if (targets.size == 1) {
                    if (isPt) "Excluir \"${targets.first().name}\"${if (targets.first().isDirectory) " e todo o conteúdo dentro dela" else ""}?"
                    else "Delete \"${targets.first().name}\"?"
                } else {
                    if (isPt) "Excluir ${targets.size} itens (pastas serão apagadas recursivamente)?"
                    else "Delete ${targets.size} items?"
                }
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm,
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))
            ) { Text(if (isPt) "Excluir" else "Delete", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss,
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))
            ) { Text(if (isPt) "Cancelar" else "Cancel") }
        }
    )
}

@Composable
internal fun FtpMkdirDialog(
    isPt: Boolean,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onDismiss,
        title = { Text(if (isPt) "Nova pasta remota" else "New remote folder") },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
        confirmButton = {
            TextButton(onClick = { onCreate(name.trim()) },
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))
            ) { Text(if (isPt) "Criar" else "Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss,
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))
            ) { Text(if (isPt) "Cancelar" else "Cancel") }
        }
    )
}

@Composable
internal fun FtpRenameDialog(
    initialName: String,
    isPt: Boolean,
    onRename: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var newName by remember { mutableStateOf(initialName) }
    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onDismiss,
        title = { Text(if (isPt) "Renomear no FTP" else "Rename remote") },
        text = { OutlinedTextField(value = newName, onValueChange = { newName = it }, singleLine = true) },
        confirmButton = {
            TextButton(onClick = { onRename(newName.trim()) },
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))
            ) { Text("OK") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss,
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))
            ) { Text(if (isPt) "Cancelar" else "Cancel") }
        }
    )
}

@Composable
internal fun FtpDisconnectConfirmDialog(
    connectedLabel: String,
    isPt: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onDismiss,
        title = { Text(if (isPt) "Sair da conexão FTP?" else "Leave FTP connection?") },
        text = {
            Text(
                if (isPt) "Você está na pasta raiz ($connectedLabel). Deseja encerrar a conexão e voltar?"
                else "You are at the root folder ($connectedLabel). Disconnect and leave?"
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm,
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))
            ) { Text(if (isPt) "Sair" else "Leave", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss,
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))
            ) { Text(if (isPt) "Cancelar" else "Cancel") }
        }
    )
}
