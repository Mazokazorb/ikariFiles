package com.mazokazorb.ikarifiles.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.data.PrefsStore
import com.mazokazorb.ikarifiles.ftp.FtpServerService
import com.mazokazorb.ikarifiles.model.AppLang
import com.mazokazorb.ikarifiles.model.AppThemeMode
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    prefs: PrefsStore,
    themeMode: AppThemeMode,
    lang: AppLang,
    onThemeChange: (AppThemeMode) -> Unit,
    onLangChange: (AppLang) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val isPt = lang == AppLang.PT
    var ftpConfig by remember { mutableStateOf(prefs.ftpConfig) }
    var portText by remember { mutableStateOf(ftpConfig.port.toString()) }
    var userText by remember { mutableStateOf(ftpConfig.username) }
    var passText by remember { mutableStateOf(ftpConfig.password) }
    var showHiddenFiles by remember { mutableStateOf(prefs.showHiddenFiles) }
    var tvDensityLarge by remember { mutableStateOf(prefs.tvDensityLarge) }
    var showTvKeyHints by remember { mutableStateOf(prefs.showTvKeyHints) }
    var ftpSpeedLimitText by remember { mutableStateOf(prefs.ftpSpeedLimitKbps.toString()) }
    var showBackupDialog by remember { mutableStateOf<String?>(null) }

    fun saveFtp(updated: com.mazokazorb.ikarifiles.model.FtpConfig) {
        ftpConfig = updated
        prefs.ftpConfig = updated
        if (FtpServerService.state.value.running) {
            FtpServerService.start(context)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
                title = { Text(if (isPt) "Configurações" else "Settings", fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Theme
            item {
                Card(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (isPt) "Tema" else "Theme", fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)), selected = themeMode == AppThemeMode.DARK, onClick = { onThemeChange(AppThemeMode.DARK) }, label = { Text(if (isPt) "Escuro" else "Dark") })
                            FilterChip(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)), selected = themeMode == AppThemeMode.LIGHT, onClick = { onThemeChange(AppThemeMode.LIGHT) }, label = { Text(if (isPt) "Claro" else "Light") })
                            FilterChip(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)), selected = themeMode == AppThemeMode.OLED, onClick = { onThemeChange(AppThemeMode.OLED) }, label = { Text("OLED") })
                        }
                    }
                }
            }

            // Language
            item {
                Card(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (isPt) "Idioma / Language" else "Language / Idioma", fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)), selected = lang == AppLang.PT, onClick = { onLangChange(AppLang.PT) }, label = { Text("Português (BR)") })
                            FilterChip(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)), selected = lang == AppLang.EN, onClick = { onLangChange(AppLang.EN) }, label = { Text("English") })
                        }
                    }
                }
            }

            // Explorer / Files
            item {
                Card(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (isPt) "Arquivos & TV" else "Files & TV", fontWeight = FontWeight.Bold, color = IkariTeal)
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(if (isPt) "Mostrar itens ocultos" else "Show hidden items")
                                Text(
                                    if (isPt) "Exibe arquivos e pastas que começam com ponto (ex: .nomedia, .env)" else "Shows files and folders starting with a dot (e.g. .nomedia, .env)",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(16.dp), focusScale = 1.05f),
                                checked = showHiddenFiles,
                                onCheckedChange = {
                                    showHiddenFiles = it
                                    prefs.showHiddenFiles = it
                                }
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(if (isPt) "Densidade grande na TV" else "Large TV density")
                                Text(
                                    if (isPt) "Aumenta escala de texto e controles para leitura do sofá" else "Scales text & controls for couch viewing",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(16.dp), focusScale = 1.05f),
                                checked = tvDensityLarge,
                                onCheckedChange = {
                                    tvDensityLarge = it
                                    prefs.tvDensityLarge = it
                                }
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(if (isPt) "Barra de atalhos do controle" else "Remote shortcut hint bar")
                                Text(
                                    if (isPt) "Mostra dicas discretas de teclas na parte inferior" else "Shows subtle key hints along the bottom",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(16.dp), focusScale = 1.05f),
                                checked = showTvKeyHints,
                                onCheckedChange = {
                                    showTvKeyHints = it
                                    prefs.showTvKeyHints = it
                                }
                            )
                        }
                    }
                }
            }

            // FTP Settings (Anonymous vs Random/Custom User+Password)
            item {
                Card(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (isPt) "Servidor FTP" else "FTP Server", fontWeight = FontWeight.Bold, color = IkariTeal)
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(if (isPt) "Acesso anônimo (sem senha)" else "Anonymous access (no password)")
                                Text(
                                    if (isPt) "Desligado = usa usuário e senha no QR Code" else "Off = user & password embedded in QR",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(16.dp), focusScale = 1.05f),
                                checked = ftpConfig.anonymous,
                                onCheckedChange = { saveFtp(ftpConfig.copy(anonymous = it)) }
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(if (isPt) "Modo somente leitura" else "Read-only mode")
                            Switch(
                                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(16.dp), focusScale = 1.05f),
                                checked = ftpConfig.readOnly,
                                onCheckedChange = { saveFtp(ftpConfig.copy(readOnly = it)) }
                            )
                        }
                        OutlinedTextField(
                            value = portText,
                            onValueChange = { portText = it.filter { c -> c.isDigit() } },
                            label = { Text(if (isPt) "Porta (1024-65535)" else "Port (1024-65535)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (!ftpConfig.anonymous) {
                            OutlinedTextField(
                                value = userText,
                                onValueChange = { userText = it },
                                label = { Text(if (isPt) "Usuário" else "Username") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = passText,
                                onValueChange = { passText = it },
                                label = { Text(if (isPt) "Senha" else "Password") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        OutlinedTextField(
                            value = ftpSpeedLimitText,
                            onValueChange = { ftpSpeedLimitText = it.filter { c -> c.isDigit() } },
                            label = { Text(if (isPt) "Limite de velocidade (KB/s, 0 = ilimitado)" else "Speed limit (KB/s, 0 = unlimited)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                                    saveFtp(
                                        ftpConfig.copy(
                                            port = portText.toIntOrNull()?.coerceIn(1024, 65535) ?: 2121,
                                            username = userText.ifBlank { "USER" },
                                            password = passText.ifBlank { PrefsStore.randomPassword() }
                                        )
                                    )
                                    prefs.ftpSpeedLimitKbps = ftpSpeedLimitText.toIntOrNull()?.coerceAtLeast(0) ?: 0
                                    Toast.makeText(context, if (isPt) "FTP salvo!" else "FTP saved!", Toast.LENGTH_SHORT).show()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = IkariTeal, contentColor = MaterialTheme.colorScheme.onPrimary)
                            ) { Text(if (isPt) "Salvar FTP" else "Save FTP") }
                            if (!ftpConfig.anonymous) {
                                OutlinedButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                                    val updated = prefs.regenerateFtpPassword()
                                    ftpConfig = updated
                                    passText = updated.password
                                    if (FtpServerService.state.value.running) FtpServerService.start(context)
                                }) {
                                    Text(if (isPt) "Gerar senha" else "Random pass")
                                }
                            }
                        }
                    }
                }
            }

            // JSON Backup
            item {
                Card(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (isPt) "Backup Offline (JSON)" else "Offline Backup (JSON)", fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                                val json = prefs.exportBackupJson()
                                FormatUtils.copyToClipboard(context, "IkariFiles Backup", json, if (isPt) "Backup JSON copiado!" else "JSON backup copied!")
                            }) {
                                Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isPt) "Exportar" else "Export")
                            }
                            OutlinedButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showBackupDialog = "" }) {
                                Icon(Icons.Rounded.Upload, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isPt) "Importar" else "Import")
                            }
                        }
                    }
                }
            }
        }
    }

    showBackupDialog?.let { initial ->
        var raw by remember { mutableStateOf(initial) }
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { showBackupDialog = null },
            title = { Text(if (isPt) "Importar Backup JSON" else "Import JSON Backup") },
            text = {
                OutlinedTextField(
                    value = raw,
                    onValueChange = { raw = it },
                    placeholder = { Text("{ ... }") },
                    modifier = Modifier.fillMaxWidth().height(160.dp)
                )
            },
            confirmButton = {
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                    val ok = prefs.importBackupJson(raw)
                    Toast.makeText(
                        context,
                        if (ok) (if (isPt) "Backup importado!" else "Imported!") else (if (isPt) "JSON inválido" else "Invalid JSON"),
                        Toast.LENGTH_SHORT
                    ).show()
                    if (ok) {
                        onThemeChange(prefs.themeMode)
                        onLangChange(prefs.language)
                    }
                    showBackupDialog = null
                }) { Text(if (isPt) "Importar" else "Import") }
            },
            dismissButton = { TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showBackupDialog = null }) { Text(if (isPt) "Cancelar" else "Cancel") } }
        )
    }
}
