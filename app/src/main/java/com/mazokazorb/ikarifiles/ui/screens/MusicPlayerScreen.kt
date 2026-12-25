package com.mazokazorb.ikarifiles.ui.screens

import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import java.io.FileOutputStream
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.activity.compose.BackHandler
import android.media.MediaMetadataRetriever
import com.mazokazorb.ikarifiles.ui.theme.LocalIsTv
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.mazokazorb.ikarifiles.audio.MusicEngine
import com.mazokazorb.ikarifiles.data.PrefsStore
import com.mazokazorb.ikarifiles.ui.theme.IkariMint
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.util.FormatUtils
import kotlinx.coroutines.delay
import java.io.File

private data class LrcLine(val timeMs: Long, val text: String)

private fun parseLrc(raw: String): List<LrcLine> {
    val re = Regex("\\[(\\d+):(\\d+(?:\\.\\d+)?)](.*)")
    return raw.lines().mapNotNull { line ->
        val m = re.matchEntire(line.trim()) ?: return@mapNotNull null
        val min = m.groupValues[1].toLongOrNull() ?: 0L
        val sec = m.groupValues[2].toDoubleOrNull() ?: 0.0
        val txt = m.groupValues[3].trim()
        if (txt.isBlank()) null else LrcLine((min * 60_000L + (sec * 1000).toLong()), txt)
    }.sortedBy { it.timeMs }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicPlayerScreen(
    initialPath: String?,
    prefs: PrefsStore,
    isPt: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val isTv = LocalIsTv.current
    val handleBack: () -> Unit = {
        val curPath = MusicEngine.state.value.currentTrack?.file?.path.orEmpty()
        val isStream = curPath.startsWith("http://") || curPath.startsWith("https://")
        if (isTv && isStream) {
            MusicEngine.stopAll(context)
        }
        onBack()
    }
    BackHandler { handleBack() }
    val musicState by MusicEngine.state.collectAsState()
    var likedPaths by remember { mutableStateOf(prefs.likedTracks) }
    var showQueue by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var showSpeed by remember { mutableStateOf(false) }
    var showId3Editor by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    var sliderDrag by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(initialPath) {
        if (!initialPath.isNullOrBlank()) {
            val isStream = initialPath.startsWith("http://") || initialPath.startsWith("https://")
            val current = MusicEngine.state.value.currentTrack?.file?.path
            if (current != initialPath) {
                if (isStream) MusicEngine.playStreamUrl(context, initialPath)
                else MusicEngine.playFromPath(context, initialPath)
            }
        } else if (MusicEngine.state.value.playlist.isEmpty()) {
            MusicEngine.restoreQueueState(context)
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            MusicEngine.syncPosition()
            delay(500)
        }
    }

    val track = musicState.currentTrack
    val lrcLines = remember(track?.file?.absolutePath) {
        val f = track?.file ?: return@remember emptyList<LrcLine>()
        val lrcFile = File(f.parentFile, "${f.nameWithoutExtension}.lrc")
        if (lrcFile.exists()) runCatching { parseLrc(lrcFile.readText(Charsets.UTF_8)) }.getOrDefault(emptyList())
        else emptyList()
    }
    val activeLrcIdx = remember(lrcLines, musicState.positionMs) {
        if (lrcLines.isEmpty()) -1
        else lrcLines.indexOfLast { it.timeMs <= musicState.positionMs }
    }

    val bgBrush = Brush.verticalGradient(
        listOf(MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.background)
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (ev.key) {
                    Key.MediaPlayPause, Key.Spacebar -> {
                        MusicEngine.togglePlayPause(context); true
                    }
                    Key.MediaNext -> {
                        MusicEngine.next(context); true
                    }
                    Key.MediaPrevious -> {
                        MusicEngine.prev(context); true
                    }
                    Key.MediaFastForward -> {
                        MusicEngine.seekTo(context, (musicState.positionMs + 10_000L).coerceAtMost(musicState.durationMs.coerceAtLeast(10_000L))); true
                    }
                    Key.MediaRewind -> {
                        MusicEngine.seekTo(context, (musicState.positionMs - 10_000L).coerceAtLeast(0L)); true
                    }
                    else -> false
                }
            }
            .background(bgBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = handleBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, null)
            }
            Text(
                if (isPt) "MÚSICAS" else "MUSIC",
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.6.sp,
                fontSize = 13.sp,
                color = IkariMint
            )
            IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { if (track != null) showId3Editor = true }) {
                Icon(Icons.Rounded.Edit, contentDescription = if (isPt) "Editar tags ID3" else "Edit ID3")
            }
        }

        if (track == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (isPt) "Selecione uma música na aba Mídia → Músicas." else "Pick a song in Media → Music.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Column
        }

        Spacer(Modifier.height(14.dp))

        // Album Art Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                tonalElevation = 4.dp,
                modifier = Modifier.size(250.dp)
            ) {
                var embeddedLocalBytes by remember(track.file.path) { mutableStateOf<ByteArray?>(null) }
                LaunchedEffect(track.file.path) {
                    val p = track.file.path
                    if (!p.startsWith("http://") && !p.startsWith("https://") && track.coverPath.isNullOrBlank()) {
                        embeddedLocalBytes = withContext(Dispatchers.IO) {
                            runCatching {
                                val mmr = MediaMetadataRetriever()
                                try {
                                    mmr.setDataSource(p)
                                    mmr.embeddedPicture
                                } finally {
                                    runCatching { mmr.release() }
                                }
                            }.getOrNull()
                        }
                    } else {
                        embeddedLocalBytes = null
                    }
                }
                val coverBmp = remember(track.coverPath, musicState.artworkBytes, embeddedLocalBytes) {
                    track.coverPath?.takeIf { File(it).exists() }?.let { runCatching { BitmapFactory.decodeFile(it) }.getOrNull() }
                        ?: musicState.artworkBytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull() }
                        ?: embeddedLocalBytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull() }
                }
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    if (coverBmp != null) {
                        Image(bitmap = coverBmp.asImageBitmap(), contentDescription = track.title, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    } else {
                        Icon(Icons.Rounded.MusicNote, null, tint = IkariMint, modifier = Modifier.size(110.dp))
                    }
                }
            }
        }

        // Track Title + Like
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${track.artist} • ${track.album}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val isLiked = track.file.absolutePath in likedPaths
            IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { likedPaths = prefs.toggleLikedTrack(track.file.absolutePath) }) {
                Icon(
                    if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    null,
                    tint = if (isLiked) IkariMint else MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Progress Slider
        val dur = musicState.durationMs.coerceAtLeast(1L).toFloat()
        val pos = sliderDrag ?: musicState.positionMs.toFloat().coerceIn(0f, dur)
        Slider(
            modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp), focusScale = 1.02f),
            value = pos,
            onValueChange = { sliderDrag = it },
            onValueChangeFinished = {
                sliderDrag?.let { MusicEngine.seekTo(context, it.toLong()) }
                sliderDrag = null
            },
            valueRange = 0f..dur,
            colors = SliderDefaults.colors(thumbColor = IkariMint, activeTrackColor = IkariMint)
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(FormatUtils.formatDuration(pos.toLong()), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(FormatUtils.formatDuration(musicState.durationMs), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Spacer(Modifier.height(10.dp))

        // Main Transport Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { MusicEngine.setShuffle(context, !musicState.shuffle) }) {
                Icon(Icons.Rounded.Shuffle, null, tint = if (musicState.shuffle) IkariMint else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { MusicEngine.prev(context) }) {
                Icon(Icons.Rounded.SkipPrevious, null, modifier = Modifier.size(36.dp))
            }
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(IkariMint)
                    .tvFocusHighlight(CircleShape, focusColor = Color.White, borderWidth = 3.5.dp, focusScale = 1.12f)
                    .clickable { MusicEngine.togglePlayPause(context) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (musicState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(38.dp)
                )
            }
            IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { MusicEngine.next(context) }) {
                Icon(Icons.Rounded.SkipNext, null, modifier = Modifier.size(36.dp))
            }
            IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { MusicEngine.cycleRepeat(context) }) {
                Icon(
                    if (musicState.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    null,
                    tint = if (musicState.repeatMode != Player.REPEAT_MODE_OFF) IkariMint else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Utility Strip (Sleep Timer, Lyrics, Speed, Queue)
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { showSleepTimer = true }) {
                val activeSleep = musicState.sleepEndEpochMs > System.currentTimeMillis()
                Icon(Icons.Rounded.Bedtime, contentDescription = "Sleep Timer", tint = if (activeSleep) IkariMint else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { showLyrics = true }) {
                Icon(Icons.Rounded.Lyrics, null, tint = if (lrcLines.isNotEmpty()) IkariMint else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showSpeed = true }) {
                Text("${musicState.speed}x", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, color = MaterialTheme.colorScheme.onSurface)
            }
            IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { showQueue = true }) {
                Icon(Icons.AutoMirrored.Rounded.QueueMusic, null)
            }
        }
    }

    // Queue Sheet (drag-and-drop reordering)
    if (showQueue) {
        MusicQueueSheet(
            playlist = musicState.playlist,
            currentIndex = musicState.currentIndex,
            isPt = isPt,
            onSelectTrack = { idx ->
                MusicEngine.player?.seekTo(idx, 0L)
                showQueue = false
            },
            onMoveTrack = { fromIdx, toIdx ->
                MusicEngine.moveQueueItem(context, fromIdx, toIdx)
            },
            onRemoveTrack = { idx ->
                MusicEngine.removeQueueItem(context, idx)
            },
            onClearQueue = {
                MusicEngine.clearQueue(context)
            },
            onDismiss = { showQueue = false }
        )
    }

    // Synced Lyrics Dialog
    if (showLyrics) {
        AlertDialog(
            onDismissRequest = { showLyrics = false },
            shape = RoundedCornerShape(16.dp),
            title = { Text(if (isPt) "Letra sincronizada (.lrc)" else "Synced Lyrics (.lrc)", fontWeight = FontWeight.Bold) },
            text = {
                if (lrcLines.isEmpty()) {
                    Text(
                        if (isPt) "Nenhum arquivo .lrc encontrado com o mesmo nome da música nesta pasta."
                        else "No matching .lrc file found in this folder.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(lrcLines) { idx, line ->
                            val active = idx == activeLrcIdx
                            Text(
                                line.text,
                                fontSize = if (active) 17.sp else 14.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                color = if (active) IkariMint else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).tvFocusHighlight(RoundedCornerShape(8.dp), focusScale = 1.02f).clickable { MusicEngine.seekTo(context, line.timeMs) }.padding(vertical = 4.dp, horizontal = 4.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showLyrics = false }) { Text(if (isPt) "Fechar" else "Close") }
            }
        )
    }

    // Sleep Timer Dialog
    if (showSleepTimer) {
        val remainingMin = ((musicState.sleepEndEpochMs - System.currentTimeMillis()) / 60_000L).coerceAtLeast(0L)
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { showSleepTimer = false },
            title = { Text(if (isPt) "Timer para pausar" else "Sleep timer") },
            text = {
                Column {
                    if (musicState.sleepEndEpochMs > System.currentTimeMillis()) {
                        Text(
                            if (isPt) "Pausando em ~$remainingMin min" else "Pausing in ~$remainingMin min",
                            color = IkariMint,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }
                    listOf(15, 30, 45, 60).forEach { mins ->
                        TextButton(onClick = {
                                MusicEngine.startSleepTimer(mins)
                                showSleepTimer = false
                                Toast.makeText(context, if (isPt) "Pausará em $mins min" else "Will pause in $mins min", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)).fillMaxWidth()
                        ) { Text("$mins min") }
                    }
                    if (musicState.sleepEndEpochMs > 0L) {
                        TextButton(onClick = {
                                MusicEngine.cancelSleepTimer()
                                showSleepTimer = false
                            },
                            modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)).fillMaxWidth()
                        ) { Text(if (isPt) "Cancelar timer" else "Cancel timer", color = MaterialTheme.colorScheme.error) }
                    }
                }
            },
            confirmButton = { TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showSleepTimer = false }) { Text(if (isPt) "Fechar" else "Close") } }
        )
    }

    // Speed Dialog
    if (showSpeed) {
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { showSpeed = false },
            title = { Text(if (isPt) "Velocidade" else "Playback speed") },
            text = {
                Column {
                    listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { sp ->
                        TextButton(onClick = { MusicEngine.setSpeed(context, sp); showSpeed = false }, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)).fillMaxWidth()) {
                            Text("${sp}x", color = if (sp == musicState.speed) IkariMint else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            },
            confirmButton = { TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showSpeed = false }) { Text(if (isPt) "Fechar" else "Close") } }
        )
    }

    // Simple ID3 / Metadata Editor Dialog
    if (showId3Editor && track != null) {
        var title by remember(track.file.absolutePath) { mutableStateOf(track.title) }
        var artist by remember(track.file.absolutePath) { mutableStateOf(track.artist) }
        var album by remember(track.file.absolutePath) { mutableStateOf(track.album) }
        var coverPath by remember(track.file.absolutePath) { mutableStateOf(track.coverPath) }
        val scope = rememberCoroutineScope()
        var showCoverPicker by remember { mutableStateOf(false) }

        if (showCoverPicker) {
            LocalFilePickerDialog(
                isPt = isPt,
                title = if (isPt) "Escolher capa" else "Choose cover",
                allowedExtensions = setOf("jpg", "jpeg", "png", "webp"),
                onSelectFile = { imgFile ->
                    showCoverPicker = false
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            runCatching {
                                val dir = File(context.filesDir, "covers").apply { mkdirs() }
                                val dst = File(dir, "cov_${track.file.absolutePath.hashCode()}.jpg")
                                imgFile.copyTo(dst, overwrite = true)
                                dst.absolutePath
                            }
                        }
                        res.onSuccess { coverPath = it }
                            .onFailure { Toast.makeText(context, it.localizedMessage ?: "Error", Toast.LENGTH_SHORT).show() }
                    }
                },
                onDismiss = { showCoverPicker = false }
            )
        }
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { showId3Editor = false },
            title = { Text(if (isPt) "Editar tags (Título / Artista / Álbum)" else "Edit tags (ID3)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(if (isPt) "Título" else "Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text(if (isPt) "Artista" else "Artist") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = album, onValueChange = { album = it }, label = { Text(if (isPt) "Álbum" else "Album") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val previewBmp = remember(coverPath) { coverPath?.takeIf { File(it).exists() }?.let { runCatching { BitmapFactory.decodeFile(it) }.getOrNull() } }
                        Box(modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                            if (previewBmp != null) Image(bitmap = previewBmp.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            else Icon(Icons.Rounded.Image, null, tint = IkariMint)
                        }
                        FilledTonalButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showCoverPicker = true }) {
                            Text(if (isPt) "Escolher capa" else "Pick cover", fontSize = 12.sp)
                        }
                    }
                    Text(
                        if (isPt) "As alterações são salvas no banco local do IkariFiles sem risco de corromper o arquivo de áudio."
                        else "Edits are saved locally in IkariFiles without risking audio file corruption.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                    MusicEngine.saveTrackOverride(context, track.file.absolutePath, title.trim(), artist.trim(), album.trim(), coverPath)
                    showId3Editor = false
                    Toast.makeText(context, if (isPt) "Tags atualizadas!" else "Tags updated!", Toast.LENGTH_SHORT).show()
                }) { Text(if (isPt) "Salvar" else "Save") }
            },
            dismissButton = { TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showId3Editor = false }) { Text(if (isPt) "Cancelar" else "Cancel") } }
        )
    }
}
