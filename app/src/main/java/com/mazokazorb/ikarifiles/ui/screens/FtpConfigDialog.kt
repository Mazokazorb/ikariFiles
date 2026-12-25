package com.mazokazorb.ikarifiles.ui.screens

import androidx.compose.foundation.shape.CircleShape
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import android.hardware.camera2.*
import android.widget.Toast
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.mazokazorb.ikarifiles.ftp.FtpConnectionParams
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal

@Composable
internal fun FtpConfigDialog(
    initial: FtpConnectionParams,
    isPt: Boolean,
    onDismiss: () -> Unit,
    onSaveAndConnect: (FtpConnectionParams) -> Unit
) {
    val context = LocalContext.current
    var host by remember(initial) { mutableStateOf(initial.host) }
    var portText by remember(initial) { mutableStateOf(initial.port.toString()) }
    var useFtps by remember(initial) { mutableStateOf(initial.useFtps) }
    var username by remember(initial) { mutableStateOf(initial.username) }
    var password by remember(initial) { mutableStateOf(initial.password) }
    var showPass by remember { mutableStateOf(false) }
    var anonymous by remember(initial) { mutableStateOf(initial.anonymous) }
    var showMore by remember { mutableStateOf(false) }
    var label by remember(initial) { mutableStateOf(initial.label) }
    var initialPath by remember(initial) { mutableStateOf(initial.initialPath) }
    var charset by remember(initial) { mutableStateOf(initial.charset) }
    var passiveMode by remember(initial) { mutableStateOf(initial.passiveMode) }

    AlertDialog(
        shape = RoundedCornerShape(16.dp),
        onDismissRequest = onDismiss,
        title = { Text(if (useFtps) "FTPS" else "FTP", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it.trim() },
                    label = { Text("Host") },
                    placeholder = { Text(if (isPt) "Exemplo: 192.168.1.101" else "Example: 192.168.1.101") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter { c -> c.isDigit() } },
                    label = { Text(if (isPt) "Porta" else "Port") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp), focusScale = 1.03f).clickable { useFtps = false }
                    ) {
                        RadioButton(selected = !useFtps, onClick = { useFtps = false })
                        Text("FTP", fontWeight = FontWeight.Medium)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp), focusScale = 1.03f).clickable { useFtps = true }
                    ) {
                        RadioButton(selected = useFtps, onClick = { useFtps = true })
                        Text("FTPS", fontWeight = FontWeight.Medium)
                    }
                }
                Text(
                    if (useFtps) (if (isPt) "TLS explícito (aceita cert. local autoassinado)" else "Explicit TLS (accepts local self-signed cert)")
                    else (if (isPt) "Não seguro" else "Not secure"),
                    color = if (useFtps) IkariTeal else Color(0xFFE53935),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(if (isPt) "Nome de usuário" else "Username") },
                    placeholder = { Text("USER") },
                    enabled = !anonymous,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(if (isPt) "Senha" else "Password") },
                    enabled = !anonymous,
                    singleLine = true,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { showPass = !showPass }) {
                            Icon(if (showPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp), focusScale = 1.03f).clickable { anonymous = !anonymous }
                ) {
                    Checkbox(checked = anonymous, onCheckedChange = { anonymous = it })
                    Text(if (isPt) "Anônimo" else "Anonymous")
                }

                if (showMore) {
                    HorizontalDivider(thickness = 0.5.dp)
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text(if (isPt) "Nome / Apelido (opcional)" else "Label (optional)") },
                        placeholder = { Text("PC") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = initialPath,
                        onValueChange = { initialPath = it },
                        label = { Text(if (isPt) "Diretório inicial" else "Initial path") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(if (isPt) "Codificação" else "Encoding", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)), selected = charset == "UTF-8", onClick = { charset = "UTF-8" }, label = { Text("UTF-8") })
                        FilterChip(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)), selected = charset == "ISO-8859-1", onClick = { charset = "ISO-8859-1" }, label = { Text("ISO-8859-1") })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(if (isPt) "Modo passivo (PASV)" else "Passive mode (PASV)", fontSize = 13.sp)
                        Switch(checked = passiveMode, onCheckedChange = { passiveMode = it })
                    }
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showMore = !showMore }) {
                    Text(if (showMore) (if (isPt) "Menos" else "Less") else (if (isPt) "Mais" else "More"), color = IkariTeal)
                }
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = onDismiss) {
                    Text(if (isPt) "Cancelar" else "Cancel")
                }
            }
        },
        confirmButton = {
            TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                val cleanHost = host.removePrefix("ftp://").removePrefix("ftps://").trim()
                if (cleanHost.isBlank()) {
                    Toast.makeText(context, if (isPt) "Informe o Host" else "Enter Host", Toast.LENGTH_SHORT).show()
                    return@TextButton
                }
                val params = FtpConnectionParams(
                    host = cleanHost,
                    port = portText.toIntOrNull()?.coerceIn(1, 65535) ?: 21,
                    username = if (anonymous) "" else username.trim().ifBlank { "USER" },
                    password = if (anonymous) "" else password,
                    useFtps = useFtps,
                    anonymous = anonymous,
                    passiveMode = passiveMode,
                    charset = charset,
                    initialPath = initialPath.ifBlank { "/" },
                    label = label.trim()
                )
                onSaveAndConnect(params)
            }) {
                Text("OK", color = IkariTeal, fontWeight = FontWeight.Bold)
            }
        }
    )
}
