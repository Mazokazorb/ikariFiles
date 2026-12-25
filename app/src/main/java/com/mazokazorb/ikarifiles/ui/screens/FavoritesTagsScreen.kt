package com.mazokazorb.ikarifiles.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.data.PrefsStore
import com.mazokazorb.ikarifiles.model.*
import com.mazokazorb.ikarifiles.util.FormatUtils
import java.io.File

// === FAVORITES & COLOR TAGS ===
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesTagsScreen(
    prefs: PrefsStore,
    isPt: Boolean,
    onBack: () -> Unit,
    onNavigate: (AppRoute) -> Unit
) {
    val context = LocalContext.current
    var favorites by remember { mutableStateOf(prefs.favorites.toList()) }
    var fileTags by remember { mutableStateOf(prefs.fileTags) }
    var filterTag by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
                title = { Text(if (isPt) "Favoritos & Tags" else "Favorites & Tags", fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text(if (isPt) "Favoritos (${favorites.size})" else "Favorites (${favorites.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            if (favorites.isEmpty()) {
                item { Text(if (isPt) "Nenhum favorito ainda. Toque na estrela dentro de uma pasta." else "No favorites yet.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(favorites, key = { it }) { p ->
                val f = File(p)
                Surface(
                    modifier = Modifier.fillMaxWidth().tvFocusHighlight(RoundedCornerShape(12.dp), focusScale = 1.02f).clickable {
                        if (f.isDirectory) onNavigate(AppRoute.Explorer(p)) else FormatUtils.openExternal(context, f)
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Star, null, tint = Color(0xFFFFB74D))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(f.name.ifBlank { p }, fontWeight = FontWeight.Medium)
                            Text(p, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { favorites = prefs.toggleFavorite(p).toList() }) {
                            Icon(Icons.Rounded.Close, null, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(8.dp))
                Text(if (isPt) "Tags Coloridas (${fileTags.size})" else "Color Tags (${fileTags.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = filterTag == null, onClick = { filterTag = null }, label = { Text(if (isPt) "Todas" else "All", fontSize = 11.sp) })
                    FileTagColor.entries.forEach { tc ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(tc.hex).copy(alpha = if (filterTag == null || filterTag == tc.id) 1f else 0.35f))
                                .tvFocusHighlight(CircleShape)
                                .clickable { filterTag = if (filterTag == tc.id) null else tc.id }
                        )
                    }
                }
            }

            val taggedList = fileTags.entries.filter { filterTag == null || it.value == filterTag }
            items(taggedList, key = { it.key }) { (p, tid) ->
                val f = File(p)
                val tc = FileTagColor.entries.find { it.id == tid }
                Surface(
                    modifier = Modifier.fillMaxWidth().tvFocusHighlight(RoundedCornerShape(12.dp), focusScale = 1.02f).clickable {
                        if (f.isDirectory) onNavigate(AppRoute.Explorer(p)) else FormatUtils.openExternal(context, f)
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (tc != null) Box(Modifier.size(12.dp).clip(CircleShape).background(Color(tc.hex)))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(f.name.ifBlank { p }, fontWeight = FontWeight.Medium)
                            Text(p, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { prefs.setFileTag(p, null); fileTags = prefs.fileTags }) {
                            Icon(Icons.Rounded.Close, null, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
