package com.mazokazorb.ikarifiles.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mazokazorb.ikarifiles.data.PrefsStore
import com.mazokazorb.ikarifiles.ftp.FtpServerService
import com.mazokazorb.ikarifiles.ftp.QrHelper
import com.mazokazorb.ikarifiles.model.FtpServerState
import com.mazokazorb.ikarifiles.ui.theme.IkariMint
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.ui.theme.LocalIsTv
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import com.mazokazorb.ikarifiles.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FtpHostScreen(
    prefs: PrefsStore,
    ftpState: FtpServerState,
    isPt: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val isTv = LocalIsTv.current
    var cfg by remember { mutableStateOf(prefs.ftpConfig) }
    var showQrDialog by remember { mutableStateOf(false) }
    var showCredsDialog by remember { mutableStateOf(false) }
    var showFolderPicker by remember { mutableStateOf(false) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        FtpServerService.start(context)
    }

    val startOrStop: (Boolean) -> Unit = { turnOn ->
        if (turnOn) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                FtpServerService.start(context)
            }
        } else {
            FtpServerService.stop(context)
        }
    }

    val restartIfRunning: () -> Unit = {
        if (ftpState.running) FtpServerService.start(context)
    }

    val currentIp = ftpState.ipAddress.ifBlank { FormatUtils.getLocalIpAddress(context) }
    val httpPort = com.mazokazorb.ikarifiles.ftp.MediaHttpServer.httpPortFor(cfg.port)
    val httpUrl = "http://$currentIp:$httpPort"
    val displayUrl = if (cfg.anonymous) {
        "ftp://$currentIp:${cfg.port}"
    } else {
        "ftp://${cfg.username}:${cfg.password}@$currentIp:${cfg.port}"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack,
                        modifier = Modifier.tvFocusHighlight(CircleShape)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, null)
                    }
                },
                title = {
                    Column {
                        Text(
                            if (isPt) "Servidor FTP (Host)" else "FTP Server (Host)",
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (isPt) "Acesse seus arquivos na TV ou PC pela rede Wi-Fi"
                            else "Access your files on TV or PC over Wi-Fi",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        }
    ) { padding ->
        val contentPadding = if (isTv) PaddingValues(horizontal = 32.dp, vertical = 18.dp) else PaddingValues(16.dp)
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (isTv) {
                // Widescreen two-column TV layout
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1.1f),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            HostHeroCard(
                                ftpState = ftpState,
                                displayUrl = displayUrl,
                                currentIp = currentIp,
                                port = cfg.port,
                                anonymous = cfg.anonymous,
                                username = cfg.username,
                                password = cfg.password,
                                isPt = isPt,
                                isTv = true,
                                onToggle = { startOrStop(!ftpState.running) },
                                onCopy = {
                                    FormatUtils.copyToClipboard(
                                        context, "FTP URL", displayUrl,
                                        if (isPt) "Endereço copiado!" else "Address copied!"
                                    )
                                },
                                onShowQr = { showQrDialog = true },
                                onNewPass = {
                                    cfg = prefs.regenerateFtpPassword()
                                    restartIfRunning()
                                }
                            )
                            HostStatusCard(ftpState = ftpState, isPt = isPt)
                        }

                        Column(
                            modifier = Modifier.weight(0.9f),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            HostSettingsCard(
                                cfg = cfg,
                                isPt = isPt,
                                onAnonymousChange = { anon ->
                                    cfg = cfg.copy(anonymous = anon)
                                    prefs.ftpConfig = cfg
                                    restartIfRunning()
                                },
                                onReadOnlyChange = { ro ->
                                    cfg = cfg.copy(readOnly = ro)
                                    prefs.ftpConfig = cfg
                                    restartIfRunning()
                                },
                                onPortSelect = { port ->
                                    cfg = cfg.copy(port = port)
                                    prefs.ftpConfig = cfg
                                    restartIfRunning()
                                },
                                onEditCreds = { showCredsDialog = true },
                                onPickFolder = { showFolderPicker = true }
                            )
                        }
                    }
                }
            } else {
                // Phone stacked layout
                item {
                    HostHeroCard(
                        ftpState = ftpState,
                        displayUrl = displayUrl,
                        currentIp = currentIp,
                        port = cfg.port,
                        anonymous = cfg.anonymous,
                        username = cfg.username,
                        password = cfg.password,
                        isPt = isPt,
                        isTv = false,
                        onToggle = { startOrStop(!ftpState.running) },
                        onCopy = {
                            FormatUtils.copyToClipboard(
                                context, "FTP URL", displayUrl,
                                if (isPt) "Endereço copiado!" else "Address copied!"
                            )
                        },
                        onShowQr = { showQrDialog = true },
                        onNewPass = {
                            cfg = prefs.regenerateFtpPassword()
                            restartIfRunning()
                        }
                    )
                }
                item {
                    HostSettingsCard(
                        cfg = cfg,
                        isPt = isPt,
                        onAnonymousChange = { anon ->
                            cfg = cfg.copy(anonymous = anon)
                            prefs.ftpConfig = cfg
                            restartIfRunning()
                        },
                        onReadOnlyChange = { ro ->
                            cfg = cfg.copy(readOnly = ro)
                            prefs.ftpConfig = cfg
                            restartIfRunning()
                        },
                        onPortSelect = { port ->
                            cfg = cfg.copy(port = port)
                            prefs.ftpConfig = cfg
                            restartIfRunning()
                        },
                        onEditCreds = { showCredsDialog = true },
                        onPickFolder = { showFolderPicker = true }
                    )
                }
                item {
                    HostStatusCard(ftpState = ftpState, isPt = isPt)
                }
            }
        }
    }

    if (showQrDialog) {
        val qrBitmap: Bitmap? = remember(displayUrl) { QrHelper.generateQrBitmap(displayUrl, 640) }
        Dialog(onDismissRequest = { showQrDialog = false }) {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        if (isPt) "QR Code (opcional)" else "QR Code (optional)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (qrBitmap != null) {
                        Box(
                            modifier = Modifier
                                .size(220.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .padding(10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "FTP Host QR Code",
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    Text(displayUrl, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = IkariTeal)
                    TextButton(onClick = { showQrDialog = false },
                        modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))
                    ) {
                        Text(if (isPt) "Fechar" else "Close")
                    }
                }
            }
        }
    }

    if (showCredsDialog) {
        var userInput by remember(cfg) { mutableStateOf(cfg.username) }
        var passInput by remember(cfg) { mutableStateOf(cfg.password) }
        var portInput by remember(cfg) { mutableStateOf(cfg.port.toString()) }
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { showCredsDialog = false },
            title = { Text(if (isPt) "Credenciais e porta FTP" else "FTP credentials & port") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = portInput,
                        onValueChange = { portInput = it.filter(Char::isDigit).take(5) },
                        label = { Text(if (isPt) "Porta (1024–65535)" else "Port (1024–65535)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = userInput,
                        onValueChange = { userInput = it },
                        label = { Text(if (isPt) "Usuário" else "Username") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = passInput,
                        onValueChange = { passInput = it },
                        label = { Text(if (isPt) "Senha" else "Password") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                    val p = portInput.toIntOrNull()?.coerceIn(1024, 65535) ?: cfg.port
                    cfg = cfg.copy(
                        port = p,
                        username = userInput.trim().ifBlank { PrefsStore.DEFAULT_FTP_USER },
                        password = passInput.trim().ifBlank { PrefsStore.randomPassword() }
                    )
                    prefs.ftpConfig = cfg
                    restartIfRunning()
                    showCredsDialog = false
                    Toast.makeText(context, if (isPt) "Configuração salva" else "Settings saved", Toast.LENGTH_SHORT).show()
                }) {
                    Text(if (isPt) "Salvar" else "Save")
                }
            },
            dismissButton = {
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showCredsDialog = false }) {
                    Text(if (isPt) "Cancelar" else "Cancel")
                }
            }
        )
    }

    if (showFolderPicker) {
        FolderPickerDialog(
            initialDir = java.io.File(cfg.rootPath),
            isPt = isPt,
            onDismiss = { showFolderPicker = false },
            onSelect = { selectedDir ->
                cfg = cfg.copy(rootPath = selectedDir.absolutePath)
                prefs.ftpConfig = cfg
                restartIfRunning()
                showFolderPicker = false
            }
        )
    }
}
