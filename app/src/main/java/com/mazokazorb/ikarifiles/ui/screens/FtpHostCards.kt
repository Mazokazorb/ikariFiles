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
internal fun HostHeroCard(
    ftpState: FtpServerState,
    displayUrl: String,
    currentIp: String,
    port: Int,
    anonymous: Boolean,
    username: String,
    password: String,
    isPt: Boolean,
    isTv: Boolean,
    onToggle: () -> Unit,
    onCopy: () -> Unit,
    onShowQr: () -> Unit,
    onNewPass: () -> Unit
) {
    val active = ftpState.running
    val borderColor = if (active) IkariTeal else MaterialTheme.colorScheme.outlineVariant
    Card(
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, borderColor, RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(if (isTv) 54.dp else 48.dp)
                        .clip(CircleShape)
                        .background(if (active) IkariTeal.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.WifiTethering,
                        contentDescription = null,
                        tint = if (active) IkariTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(if (isTv) 30.dp else 26.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (active) {
                            if (isPt) "SERVIDOR ATIVO" else "SERVER RUNNING"
                        } else {
                            if (isPt) "SERVIDOR PARADO" else "SERVER STOPPED"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = if (isTv) 18.sp else 16.sp,
                        color = if (active) IkariMint else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        if (active) {
                            if (isPt) "${ftpState.connectedClients} cliente(s) conectado(s)"
                            else "${ftpState.connectedClients} client(s) connected"
                        } else {
                            if (isPt) "Toque em Iniciar para compartilhar na rede local"
                            else "Tap Start to share files on your local network"
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Large readable address block for TV & PC typing (no QR needed!)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier
                    .fillMaxWidth()
                    .tvFocusHighlight(RoundedCornerShape(12.dp))
                    .clickable(onClick = onCopy)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        displayUrl,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (isTv) 21.sp else 16.sp,
                        color = if (active) IkariMint else IkariTeal,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "IP: $currentIp",
                            fontFamily = FontFamily.Monospace,
                            fontSize = if (isTv) 15.sp else 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "${if (isPt) "Porta" else "Port"}: $port",
                            fontFamily = FontFamily.Monospace,
                            fontSize = if (isTv) 15.sp else 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        if (anonymous) {
                            if (isPt) "Acesso anônimo (sem usuário e senha)"
                            else "Anonymous access (no user or password)"
                        } else {
                            if (isPt) "Usuário: $username   •   Senha: $password"
                            else "User: $username   •   Pass: $password"
                        },
                        fontSize = if (isTv) 15.sp else 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "${if (isPt) "Stream/Navegador TV" else "TV Stream/Browser"}: http://$currentIp:${com.mazokazorb.ikarifiles.ftp.MediaHttpServer.httpPortFor(port)}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = if (isTv) 14.sp else 12.sp,
                        color = IkariMint
                    )
                }
            }

            Button(onClick = onToggle,
                modifier = Modifier                    .fillMaxWidth()
                    .height(if (isTv) 56.dp else 50.dp)
                    .tvFocusHighlight(RoundedCornerShape(12.dp), focusColor = Color.White),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (active) MaterialTheme.colorScheme.error else IkariTeal,
                    contentColor = if (active) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(
                    if (active) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = null
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (active) {
                        if (isPt) "Parar servidor FTP" else "Stop FTP server"
                    } else {
                        if (isPt) "Iniciar servidor FTP" else "Start FTP server"
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = if (isTv) 16.sp else 15.sp
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = onCopy,
                    modifier = Modifier                        .weight(1f)
                        .tvFocusHighlight(RoundedCornerShape(12.dp)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isPt) "Copiar" else "Copy", fontSize = 12.sp, maxLines = 1)
                }
                OutlinedButton(onClick = onShowQr,
                    modifier = Modifier                        .weight(1f)
                        .tvFocusHighlight(RoundedCornerShape(12.dp)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.QrCode2, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("QR", fontSize = 12.sp, maxLines = 1)
                }
                if (!anonymous) {
                    OutlinedButton(onClick = onNewPass,
                        modifier = Modifier                            .weight(1f)
                            .tvFocusHighlight(RoundedCornerShape(12.dp)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isPt) "Senha" else "Pass", fontSize = 12.sp, maxLines = 1)
                    }
                }
            }

            ftpState.error?.let { err ->
                Text(err, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
            }
        }
    }
}

@Composable
internal fun HostSettingsCard(
    cfg: com.mazokazorb.ikarifiles.model.FtpConfig,
    isPt: Boolean,
    onAnonymousChange: (Boolean) -> Unit,
    onReadOnlyChange: (Boolean) -> Unit,
    onPortSelect: (Int) -> Unit,
    onEditCreds: () -> Unit,
    onPickFolder: () -> Unit
) {
    Card(
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                if (isPt) "Configuração rápida" else "Quick settings",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(if (isPt) "Acesso anônimo" else "Anonymous access", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        if (isPt) "Mais fácil na TV (sem digitar senha)" else "Easier on TV (no password needed)",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = cfg.anonymous,
                    onCheckedChange = onAnonymousChange,
                    modifier = Modifier.tvFocusHighlight(CircleShape)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(if (isPt) "Somente leitura" else "Read-only", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        if (isPt) "Impede apagar ou alterar arquivos" else "Prevents deleting or modifying files",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = cfg.readOnly,
                    onCheckedChange = onReadOnlyChange,
                    modifier = Modifier.tvFocusHighlight(CircleShape)
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            Text(if (isPt) "Porta" else "Port", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(2121, 2221, 8021).forEach { p ->
                    FilterChip(
                        selected = cfg.port == p,
                        onClick = { onPortSelect(p) },
                        label = { Text("$p", fontFamily = FontFamily.Monospace) },
                        modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))
                    )
                }
            }

            OutlinedButton(onClick = onEditCreds,
                modifier = Modifier                    .fillMaxWidth()
                    .tvFocusHighlight(RoundedCornerShape(12.dp)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.ManageAccounts, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (isPt) "Editar porta / usuário / senha" else "Edit port / user / password")
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .tvFocusHighlight(RoundedCornerShape(12.dp))
                    .clickable(onClick = onPickFolder)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.FolderOpen, null, tint = IkariTeal, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(if (isPt) "Pasta compartilhada" else "Shared folder", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(cfg.rootPath, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun HostStatusCard(
    ftpState: FtpServerState,
    isPt: Boolean
) {
    if (ftpState.lastEvent.isBlank()) return
    Card(
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Info, null, tint = IkariTeal, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                "${if (isPt) "Status" else "Status"}: ${ftpState.lastEvent}",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
