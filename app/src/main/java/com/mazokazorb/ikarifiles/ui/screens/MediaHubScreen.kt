package com.mazokazorb.ikarifiles.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.model.AppRoute
import com.mazokazorb.ikarifiles.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaHubScreen(
    isPt: Boolean,
    onNavigate: (AppRoute) -> Unit
) {
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(if (isPt) "Mídia & Leitura" else "Media & Reading", fontWeight = FontWeight.Bold)
                        Text(
                            if (isPt) "Pastas filtradas por tipo de arquivo" else "Folders filtered by media type",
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    HubMediaCard(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.PlayCircle,
                        tint = IkariTeal,
                        title = if (isPt) "Vídeos" else "Videos",
                        subtitle = if (isPt) "Player, capítulos e TV Cast" else "Player, chapters & TV Cast",
                        onClick = { onNavigate(AppRoute.CategoryBrowser("VIDEO")) }
                    )
                    HubMediaCard(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.MusicNote,
                        tint = IkariMint,
                        title = if (isPt) "Músicas" else "Music",
                        subtitle = if (isPt) "Player, fila e letras .lrc" else "Player, queue & .lrc lyrics",
                        onClick = { onNavigate(AppRoute.CategoryBrowser("AUDIO")) }
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    HubMediaCard(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.Image,
                        tint = IkariAmber,
                        title = if (isPt) "Imagens" else "Pictures",
                        subtitle = if (isPt) "Editor Pro e filtros retrô" else "Pro editor & retro shaders",
                        onClick = { onNavigate(AppRoute.CategoryBrowser("IMAGE")) }
                    )
                    HubMediaCard(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.Description,
                        tint = IkariViolet,
                        title = if (isPt) "Documentos" else "Documents",
                        subtitle = if (isPt) "PDF, EPUB, grifos e notas" else "PDF, EPUB, highlights",
                        onClick = { onNavigate(AppRoute.CategoryBrowser("DOCS")) }
                    )
                }
            }
            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    if (isPt) "Atalhos de Leitura & Privacidade" else "Reading & Privacy Shortcuts",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            item {
                HubToolItem(
                    icon = Icons.Rounded.Star,
                    tint = IkariAmber,
                    title = if (isPt) "Favoritos & Tags Coloridas" else "Favorites & Color Tags",
                    subtitle = if (isPt) "Acesse rápido arquivos marcados e etiquetas por cor" else "Quickly open starred files and color tags",
                    onClick = { onNavigate(AppRoute.FavoritesTags) }
                )
            }
            item {
                HubToolItem(
                    icon = Icons.Rounded.Lock,
                    tint = IkariRose,
                    title = if (isPt) "Cofre Privado" else "Private Vault",
                    subtitle = if (isPt) "Pasta oculta protegida por PIN" else "PIN-protected hidden folder",
                    onClick = { onNavigate(AppRoute.PrivateVault) }
                )
            }
        }
    }
}

