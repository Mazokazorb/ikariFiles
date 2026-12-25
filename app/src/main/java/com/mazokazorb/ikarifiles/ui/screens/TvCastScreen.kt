package com.mazokazorb.ikarifiles.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.BorderStroke
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.cast.DlnaDevice
import com.mazokazorb.ikarifiles.cast.TvCastServer
import com.mazokazorb.ikarifiles.ftp.QrHelper
import com.mazokazorb.ikarifiles.model.FileCategory
import com.mazokazorb.ikarifiles.model.classifyExtension
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.util.FormatUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvCastScreen(
    path: String,
    isPt: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val initialFile = remember(path) { File(path) }

    val playlist = remember(path) {
        initialFile.parentFile?.listFiles()
            ?.filter { it.isFile && classifyExtension(it.extension) == FileCategory.VIDEO }
            ?.sortedBy { it.name.lowercase() }
            ?.ifEmpty { listOf(initialFile) } ?: listOf(initialFile)
    }
    var currentIndex by remember(path) {
        mutableIntStateOf(playlist.indexOfFirst { it.absolutePath == initialFile.absolutePath }.coerceAtLeast(0))
    }
    val videoFile = playlist[currentIndex.coerceIn(0, playlist.lastIndex)]

    var watchUrl by remember { mutableStateOf("") }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var devices by remember { mutableStateOf<List<DlnaDevice>>(emptyList()) }
    var activeDlna by remember { mutableStateOf<DlnaDevice?>(null) }
    var showQr by remember { mutableStateOf(true) }

    var castState by remember { mutableStateOf(TvCastServer.state) }
    var sliderDrag by remember { mutableStateOf<Float?>(null) }

    // Start or switch video without killing stream on screen rotation
    LaunchedEffect(videoFile.absolutePath) {
        val url = TvCastServer.startOrSwitch(videoFile)
        watchUrl = url
        qrBitmap = QrHelper.generateQrBitmap(url, 420)
        activeDlna?.let { target ->
            TvCastServer.dlnaSetUriAndPlay(target, videoFile, TvCastServer.streamUrl)
        }
    }

    LaunchedEffect(Unit) {
        scanning = true
        devices = TvCastServer.discoverDlnaDevices()
        scanning = false
    }

    // Sync HUD state (Browser polling + real DLNA GetPositionInfo)
    LaunchedEffect(activeDlna) {
        while (true) {
            val dev = activeDlna
            if (dev != null) {
                val posInfo = TvCastServer.dlnaGetPositionInfo(dev)
                if (posInfo != null) {
                    castState = TvCastServer.state.copy(
                        tvCurrentSec = posInfo.first,
                        tvDurationSec = posInfo.second,
                        tvConnected = true
                    )
                } else {
                    castState = TvCastServer.state
                }
            } else {
                castState = TvCastServer.state
            }
            delay(800)
        }
    }

    fun sendPlayPause() {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        val nextPlay = !castState.tvPlaying
        activeDlna?.let { dev ->
            scope.launch { if (nextPlay) TvCastServer.dlnaPlay(dev) else TvCastServer.dlnaPause(dev) }
        }
        TvCastServer.sendCommand(if (nextPlay) "play" else "pause")
    }

    fun sendSeek(targetSec: Double) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val clamped = targetSec.coerceAtLeast(0.0)
        activeDlna?.let { dev -> scope.launch { TvCastServer.dlnaSeek(dev, clamped.toLong()) } }
        TvCastServer.sendCommand("seek", targetSec = clamped)
    }

    fun sendVolume(vol: Float) {
        TvCastServer.sendCommand("volume", volume = vol, muted = false)
        activeDlna?.let { dev -> scope.launch { TvCastServer.dlnaSetVolume(dev, (vol * 100).toInt()) } }
    }

    fun sendMuteToggle() {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val next = !castState.muted
        TvCastServer.sendCommand("mute", muted = next)
        activeDlna?.let { dev -> scope.launch { TvCastServer.dlnaSetMute(dev, next) } }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
                title = {
                    Column {
                        Text(if (isPt) "Controle da TV" else "TV Remote Control", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text(
                            when {
                                activeDlna != null -> "DLNA • ${activeDlna?.name.orEmpty()}"
                                castState.tvConnected -> if (isPt) "TV conectada via navegador" else "TV connected via browser"
                                else -> if (isPt) "Pronto para conectar" else "Ready to connect"
                            },
                            fontSize = 11.sp,
                            color = if (activeDlna != null || castState.tvConnected) IkariTeal else IkariTeal
                        )
                    }
                },
                actions = {
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { showQr = !showQr }) {
                        Icon(Icons.Rounded.QrCode2, contentDescription = "QR", tint = if (showQr) IkariTeal else LocalContentColor.current)
                    }
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = {
                        scope.launch {
                            scanning = true
                            devices = TvCastServer.discoverDlnaDevices()
                            scanning = false
                        }
                    }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = if (isPt) "Procurar TVs" else "Scan TVs")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Now Casting Video Card
            item {
                Card(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(IkariTeal.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.CastConnected, null, tint = IkariTeal, modifier = Modifier.size(26.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(videoFile.nameWithoutExtension, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${FormatUtils.formatBytes(videoFile.length())} • ${currentIndex + 1}/${playlist.size}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (watchUrl.isNotBlank()) {
                            IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, watchUrl)
                                }
                                runCatching { context.startActivity(Intent.createChooser(send, if (isPt) "Compartilhar link da TV" else "Share TV link")) }
                            }) {
                                Icon(Icons.Rounded.Share, null, tint = IkariTeal)
                            }
                        }
                    }
                }
            }

            // QR & Browser Link (universal Smart TV mode)
            if (showQr && watchUrl.isNotBlank()) {
                item {
                    Card(
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                if (isPt) "Abra este link no navegador da Smart TV" else "Open this link on your Smart TV browser",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                            qrBitmap?.let { bmp ->
                                Surface(shape = RoundedCornerShape(12.dp), color = Color.White) {
                                    Image(bmp.asImageBitmap(), contentDescription = "TV Cast QR", modifier = Modifier.size(156.dp).padding(8.dp))
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.Black.copy(alpha = 0.25f),
                                modifier = Modifier.fillMaxWidth().tvFocusHighlight(RoundedCornerShape(12.dp), focusScale = 1.02f).clickable {
                                    FormatUtils.copyToClipboard(context, "TV URL", watchUrl, if (isPt) "Endereço da TV copiado!" else "TV URL copied!")
                                }
                            ) {
                                Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(watchUrl, fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = IkariTeal, modifier = Modifier.weight(1f))
                                    Icon(Icons.Rounded.ContentCopy, null, tint = IkariTeal, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }

            // Remote Control Panel
            item {
                Card(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)), modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(if (isPt) "Controle Remoto" else "Remote Control", fontWeight = FontWeight.Bold, color = IkariTeal)
                            if (playlist.size > 1) {
                                Row {
                                    IconButton(
                                        enabled = currentIndex > 0,
                                        onClick = { currentIndex-- }
                                    ) { Icon(Icons.Rounded.SkipPrevious, null) }
                                    IconButton(
                                        enabled = currentIndex < playlist.lastIndex,
                                        onClick = { currentIndex++ }
                                    ) { Icon(Icons.Rounded.SkipNext, null) }
                                }
                            }
                        }

                        // Timeline
                        val dur = castState.tvDurationSec.coerceAtLeast(1.0).toFloat()
                        val pos = sliderDrag ?: castState.tvCurrentSec.toFloat().coerceIn(0f, dur)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Slider(
                                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp), focusScale = 1.02f),
                                value = pos,
                                onValueChange = { sliderDrag = it },
                                onValueChangeFinished = {
                                    sliderDrag?.let { sendSeek(it.toDouble()) }
                                    sliderDrag = null
                                },
                                valueRange = 0f..dur,
                                colors = SliderDefaults.colors(thumbColor = IkariTeal, activeTrackColor = IkariTeal)
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(FormatUtils.formatDuration((pos * 1000).toLong()), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    if (castState.tvDurationSec > 0) FormatUtils.formatDuration((castState.tvDurationSec * 1000).toLong()) else "--:--",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Transport Buttons
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { sendSeek(castState.tvCurrentSec - 30) }) {
                                Icon(Icons.Rounded.FastRewind, null, modifier = Modifier.size(28.dp))
                            }
                            FilledTonalIconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { sendSeek(castState.tvCurrentSec - 10) }) {
                                Icon(Icons.Rounded.Replay10, null)
                            }
                            Box(
                                modifier = Modifier
                                    .size(74.dp)
                                    .clip(CircleShape)
                                    .background(IkariTeal)
                                    .tvFocusHighlight(CircleShape, focusColor = Color.White, borderWidth = 3.5.dp, focusScale = 1.12f)
                                    .clickable { sendPlayPause() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    if (castState.tvPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(40.dp)
                                )
                            }
                            FilledTonalIconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { sendSeek(castState.tvCurrentSec + 10) }) {
                                Icon(Icons.Rounded.Forward10, null)
                            }
                            IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { sendSeek(castState.tvCurrentSec + 30) }) {
                                Icon(Icons.Rounded.FastForward, null, modifier = Modifier.size(28.dp))
                            }
                        }

                        // Volume Row (works in BOTH Web TV & DLNA RenderingControl!)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { sendMuteToggle() }) {
                                Icon(
                                    if (castState.muted) Icons.AutoMirrored.Rounded.VolumeMute else Icons.AutoMirrored.Rounded.VolumeUp,
                                    null,
                                    tint = if (castState.muted) MaterialTheme.colorScheme.error else IkariTeal
                                )
                            }
                            Slider(
                                value = castState.volume,
                                onValueChange = { sendVolume(it) },
                                modifier = Modifier.weight(1f).tvFocusHighlight(RoundedCornerShape(12.dp), focusScale = 1.02f)
                            )
                            Text("${(castState.volume * 100).toInt()}%", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }

                        // Speed Chips (Browser TV mode)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                                FilterChip(
                        modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
                                    selected = castState.speed == spd,
                                    onClick = { TvCastServer.sendCommand("speed", speed = spd) },
                                    label = { Text("${spd}x", fontSize = 11.sp) }
                                )
                            }
                        }

                        // Explicit Stop Button
                        OutlinedButton(onClick = {
                                activeDlna?.let { dev -> scope.launch { TvCastServer.dlnaStop(dev) } }
                                TvCastServer.sendCommand("stop")
                                TvCastServer.stop()
                                Toast.makeText(context, if (isPt) "Transmissão encerrada" else "Cast stopped", Toast.LENGTH_SHORT).show()
                                onBack()
                            },
                            modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)).fillMaxWidth(),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Icon(Icons.Rounded.StopCircle, null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (isPt) "Parar na TV e encerrar" else "Stop on TV & close")
                        }
                    }
                }
            }

            // DLNA Devices List
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (isPt) "Smart TVs / DLNA na rede (${devices.size})" else "Smart TVs / DLNA on Wi-Fi (${devices.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (scanning) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = IkariTeal)
                }
            }

            if (devices.isEmpty() && !scanning) {
                item {
                    Text(
                        if (isPt) "Nenhuma TV DLNA encontrada. Use o QR Code ou link acima no navegador da TV."
                        else "No DLNA TVs found. Use the QR Code or link above in your TV browser.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(devices, key = { it.locationUrl }) { dev ->
                    val selected = activeDlna?.locationUrl == dev.locationUrl
                    Card(
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().tvFocusHighlight(RoundedCornerShape(12.dp), focusScale = 1.02f).clickable {
                            activeDlna = dev
                            showQr = false
                            scope.launch {
                                val ok = TvCastServer.dlnaSetUriAndPlay(dev, videoFile, TvCastServer.streamUrl)
                                Toast.makeText(
                                    context,
                                    if (ok) (if (isPt) "Transmitindo para ${dev.name}!" else "Casting to ${dev.name}!")
                                    else (if (isPt) "Falha DLNA. Use o navegador da TV." else "DLNA failed. Use TV browser."),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Tv, null, tint = if (selected) IkariTeal else MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dev.name, fontWeight = FontWeight.SemiBold)
                                Text(dev.host, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (selected) Icon(Icons.Rounded.CheckCircle, null, tint = IkariTeal)
                        }
                    }
                }
            }
        }
    }
}
