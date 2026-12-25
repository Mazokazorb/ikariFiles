package com.mazokazorb.ikarifiles.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.model.AppRoute
import com.mazokazorb.ikarifiles.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsHubScreen(
    isPt: Boolean,
    onNavigate: (AppRoute) -> Unit
) {
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(if (isPt) "Ferramentas" else "Tools", fontWeight = FontWeight.Bold)
                        Text(
                            if (isPt) "Controle avançado de armazenamento e apps" else "Advanced storage and app management",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text(
                    if (isPt) "Armazenamento & Limpeza" else "Storage & Cleanup",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            item {
                HubToolItem(
                    icon = Icons.Rounded.BarChart,
                    tint = IkariTeal,
                    title = if (isPt) "Raio-X do Espaço" else "Space X-Ray",
                    subtitle = if (isPt) "Analisa categorias e lista os maiores arquivos do aparelho" else "Breaks down categories and shows largest files",
                    onClick = { onNavigate(AppRoute.StorageAnalyzer) }
                )
            }
            item {
                HubToolItem(
                    icon = Icons.Rounded.ContentCopy,
                    tint = IkariTeal,
                    title = if (isPt) "Caça-Clones SHA-256" else "Clone Hunter SHA-256",
                    subtitle = if (isPt) "Encontra arquivos duplicados exatos com seleção inteligente" else "Finds exact duplicate files with smart select",
                    onClick = { onNavigate(AppRoute.Duplicates) }
                )
            }
            item {
                HubToolItem(
                    icon = Icons.Rounded.CleaningServices,
                    tint = IkariMint,
                    title = if (isPt) "Faxina Turbo" else "Turbo Cleanup",
                    subtitle = if (isPt) "Remove caches acessíveis, temporários e pastas vazias" else "Removes accessible caches, temp files & empty folders",
                    onClick = { onNavigate(AppRoute.CacheCleaner) }
                )
            }
            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    if (isPt) "Aplicativos & Organização" else "Apps & Organization",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            item {
                HubToolItem(
                    icon = Icons.Rounded.Android,
                    tint = IkariAmber,
                    title = if (isPt) "Radar de APKs" else "APK Radar",
                    subtitle = if (isPt) "Localiza instaladores soltos para liberar espaço com segurança" else "Finds loose APK installers to free space safely",
                    onClick = { onNavigate(AppRoute.ApkFinder) }
                )
            }
            item {
                HubToolItem(
                    icon = Icons.Rounded.Apps,
                    tint = IkariViolet,
                    title = if (isPt) "Central de Apps" else "App Center",
                    subtitle = if (isPt) "Inspeciona, compartilha APK ou gerencia apps instalados" else "Inspect, backup APK or manage installed apps",
                    onClick = { onNavigate(AppRoute.AppManager) }
                )
            }
            item {
                HubToolItem(
                    icon = Icons.AutoMirrored.Rounded.CompareArrows,
                    tint = IkariTeal,
                    title = if (isPt) "Comparador de Pastas" else "Folder Compare",
                    subtitle = if (isPt) "Compara duas pastas em modo recursivo ou por SHA-256" else "Compares two folders recursively or by SHA-256",
                    onClick = { onNavigate(AppRoute.FolderCompare) }
                )
            }
            item {
                HubToolItem(
                    icon = Icons.Rounded.Lock,
                    tint = IkariRose,
                    title = if (isPt) "Cofre Privado" else "Private Vault",
                    subtitle = if (isPt) "Esconde arquivos pessoais numa pasta protegida por PIN" else "Hides personal files in a PIN-protected folder",
                    onClick = { onNavigate(AppRoute.PrivateVault) }
                )
                HubToolItem(
                    icon = Icons.Rounded.DeleteOutline,
                    tint = IkariAmber,
                    title = if (isPt) "Lixeira" else "Trash",
                    subtitle = if (isPt) "Restaura ou exclui definitivamente itens removidos" else "Restore or permanently delete trashed items",
                    onClick = { onNavigate(AppRoute.Trash) }
                )
            }
            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    if (isPt) "Rede Local" else "Local Network",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            item {
                HubToolItem(
                    icon = Icons.Rounded.WifiTethering,
                    tint = IkariMint,
                    title = if (isPt) "Servidor FTP (Host)" else "FTP Server (Host)",
                    subtitle = if (isPt) "Compartilha seus arquivos na rede Wi-Fi para TV ou PC (sem precisar de QR)" else "Shares your files over Wi-Fi for TV or PC (no QR required)",
                    onClick = { onNavigate(AppRoute.FtpHost) }
                )
            }
            item {
                HubToolItem(
                    icon = Icons.Rounded.CloudQueue,
                    tint = IkariTeal,
                    title = if (isPt) "Cliente FTP" else "FTP Client",
                    subtitle = if (isPt) "Conecta em outro celular/PC com upload, renomear e excluir" else "Connects to another device with upload, rename & delete",
                    onClick = { onNavigate(AppRoute.FtpClient(null)) }
                )
            }
        }
    }
}
