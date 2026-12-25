package com.mazokazorb.ikarifiles.ui.screens

import android.app.Activity
import androidx.activity.compose.BackHandler
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import androidx.media3.ui.CaptionStyleCompat
import android.util.TypedValue
import android.graphics.Typeface
import android.graphics.Color as AndroidColor
import android.os.Build
import android.util.Rational
import android.view.ViewGroup
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Environment
import android.widget.Toast
import java.io.FileOutputStream
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.mazokazorb.ikarifiles.data.PrefsStore
import com.mazokazorb.ikarifiles.model.FileCategory
import com.mazokazorb.ikarifiles.model.VideoChapter
import com.mazokazorb.ikarifiles.model.classifyExtension
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import com.mazokazorb.ikarifiles.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoPlayerScreen(
    path: String,
    prefs: PrefsStore,
    isPt: Boolean,
    onBack: () -> Unit,
    onCastTv: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val isTv = com.mazokazorb.ikarifiles.ui.theme.LocalIsTv.current
    val playerScope = rememberCoroutineScope()
    LaunchedEffect(Unit) { com.mazokazorb.ikarifiles.audio.MusicEngine.stopAll(context) }
    val activity = context as? Activity
    val audioMgr = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val isRemoteStream = remember(path) { VideoPlayerRules.isRemoteStream(path) }
    val remoteDisplayName = remember(path) { if (isRemoteStream) VideoPlayerRules.extractRemoteDisplayName(path) else "" }
    val initialFile = remember(path) { if (isRemoteStream) File(remoteDisplayName.ifBlank { "stream.mp4" }) else File(path) }

    // Playlist of sibling videos in the same folder (local files only)
    val playlist = remember(path) { VideoPlayerRules.buildSiblingPlaylist(initialFile, isRemoteStream) }
    var currentIndex by remember {
        mutableIntStateOf(playlist.indexOfFirst { it.absolutePath == initialFile.absolutePath }.coerceAtLeast(0))
    }
    val currentFile = playlist[currentIndex.coerceIn(0, playlist.lastIndex)]
    val playbackKey = if (isRemoteStream) path else currentFile.absolutePath

    DisposableEffect(activity) {
        activity?.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            activity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
    val exoPlayer = remember(playbackKey) {
        ExoPlayer.Builder(context).build().apply {
            val uri = if (isRemoteStream) Uri.parse(path) else Uri.fromFile(currentFile)
            val subParam = if (isRemoteStream) runCatching { uri.getQueryParameter("sub") }.getOrNull() else null
            val mediaItem = if (!subParam.isNullOrBlank()) {
                val subMime = if (subParam.lowercase().contains(".vtt")) androidx.media3.common.MimeTypes.TEXT_VTT else androidx.media3.common.MimeTypes.APPLICATION_SUBRIP
                val subCfg = MediaItem.SubtitleConfiguration.Builder(Uri.parse(subParam))
                    .setMimeType(subMime)
                    .setLanguage("pt")
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    .build()
                MediaItem.Builder().setUri(uri).setSubtitleConfigurations(listOf(subCfg)).build()
            } else {
                MediaItem.fromUri(uri)
            }
            setMediaItem(mediaItem)
            prepare()
            val saved = prefs.getVideoPosition(playbackKey)
            if (saved > 5000L) seekTo(saved)
            playWhenReady = true
        }
    }

    var isPlaying by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var controlsVisible by remember { mutableStateOf(true) }
    var lastInteractionTick by remember { mutableIntStateOf(0) }
    val playerFocusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }
    val unlockFocusRequester = remember { FocusRequester() }
    var locked by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(1f) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }

    // A-B Repeat Loop
    var loopA by remember { mutableStateOf<Long?>(null) }
    var loopB by remember { mutableStateOf<Long?>(null) }

    // Sleep timer
    var sleepEndTime by remember { mutableStateOf<Long?>(null) }

    // Custom bookmarks
    var customBookmarks by remember(currentFile.absolutePath) {
        mutableStateOf(prefs.getVideoBookmarks(currentFile.absolutePath))
    }

    // Dialogs & sheets
    var showChapters by remember { mutableStateOf(false) }
    var showTracks by remember { mutableStateOf(false) }
    var showSubStyle by remember { mutableStateOf(false) }
    var showToolsMenu by remember { mutableStateOf(false) }
    var subFontSizeSp by remember { mutableFloatStateOf(prefs.subFontSizeSp) }
    var subBgStyle by remember { mutableIntStateOf(prefs.subBgStyle) }
    var subTextColor by remember { mutableIntStateOf(prefs.subTextColor) }
    var subBottomPadding by remember { mutableFloatStateOf(prefs.subBottomPadding) }
    var subOffsetMs by remember { mutableLongStateOf(0L) }
    var subReloadJob by remember { mutableStateOf<Job?>(null) }
    var lastLocalSub by remember { mutableStateOf<Pair<File, String?>?>(null) }
    var lastRemoteSubBytes by remember { mutableStateOf<Triple<String, ByteArray, String?>?>(null) }
    var showSpeed by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var showPlaylist by remember { mutableStateOf(false) }
    var autoPlayNext by remember { mutableStateOf(true) }
    var showSubtitlePicker by remember { mutableStateOf(false) }
    var forceLocalSubPicker by remember { mutableStateOf(false) }
    var overlayBadge by remember { mutableStateOf<String?>(null) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPosMs by remember { mutableLongStateOf(0L) }
    var scrubCommitTick by remember { mutableIntStateOf(0) }
    var seekHoldTicks by remember { mutableIntStateOf(0) }

    // Auto-commit D-pad scrub preview cleanly 550ms after the last Left/Right press
    LaunchedEffect(scrubCommitTick) {
        if (scrubCommitTick > 0 && isScrubbing) {
            delay(550L)
            val target = scrubPosMs.coerceIn(0L, durationMs.coerceAtLeast(0L))
            exoPlayer.seekTo(target)
            positionMs = target
            isScrubbing = false
            seekHoldTicks = 0
        }
    }

    val resizeLabel = when (resizeMode) {
        AspectRatioFrameLayout.RESIZE_MODE_FIT -> if (isPt) "Ajustar" else "Fit"
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> if (isPt) "Cortar" else "Crop"
        AspectRatioFrameLayout.RESIZE_MODE_FILL -> if (isPt) "Esticar" else "Stretch"
        else -> "Fit"
    }

    // Parse REAL embedded chapters (MKV/WebM EBML or MP4/MOV/M4V chpl) over local file or HTTP Range stream
    var embeddedChapters by remember(playbackKey) { mutableStateOf<List<VideoChapter>>(emptyList()) }
    LaunchedEffect(playbackKey, durationMs > 0L) {
        if (embeddedChapters.isEmpty()) {
            val parsed = withContext(Dispatchers.IO) {
                com.mazokazorb.ikarifiles.util.VideoChapterParser.parse(path, isRemoteStream, durationMs)
            }
            if (parsed.isNotEmpty()) {
                embeddedChapters = parsed
            }
        }
    }

    // Use REAL embedded chapters first + custom bookmarks; ONLY generate 10-min auto chapters if none exist!
    val chapters = remember(durationMs, customBookmarks, embeddedChapters) {
        val list = mutableListOf<VideoChapter>()
        var idx = 1
        if (embeddedChapters.isNotEmpty()) {
            embeddedChapters.forEach { ch ->
                val end = if (ch.endMs > ch.startMs) ch.endMs else durationMs.coerceAtLeast(ch.startMs)
                list.add(ch.copy(index = idx++, endMs = end))
            }
        }
        customBookmarks.forEach { (ms, title) ->
            list.add(VideoChapter(idx++, "★ $title", ms, ms, isCustom = true))
        }
        if (embeddedChapters.isEmpty() && customBookmarks.isEmpty() && durationMs > 0L) {
            val stepMs = if (durationMs <= 20 * 60_000L) 2 * 60_000L else 10 * 60_000L
            var start = 0L
            var autoIdx = 1
            while (start < durationMs) {
                val end = (start + stepMs).coerceAtMost(durationMs)
                list.add(VideoChapter(idx++, "${if (isPt) "Capítulo" else "Chapter"} $autoIdx", start, end))
                start = end
                autoIdx++
            }
        }
        list.sortedBy { it.startMs }
    }

    val currentChapter = chapters.filter { !it.isCustom }.firstOrNull { positionMs in it.startMs..it.endMs }

    LaunchedEffect(exoPlayer) {
        while (true) {
            isPlaying = exoPlayer.isPlaying
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            prefs.saveVideoPosition(playbackKey, positionMs)

            // A-B Repeat check
            val a = loopA
            val b = loopB
            if (a != null && b != null && b > a && positionMs >= b) {
                exoPlayer.seekTo(a)
            }

            // Sleep timer check
            sleepEndTime?.let { end ->
                if (System.currentTimeMillis() >= end) {
                    exoPlayer.pause()
                    sleepEndTime = null
                    overlayBadge = if (isPt) "Timer finalizado" else "Sleep timer ended"
                }
            }

            if (autoPlayNext && durationMs > 0 && positionMs >= durationMs - 600L && currentIndex < playlist.lastIndex) {
                currentIndex++
            }
            delay(300L)
        }
    }

    LaunchedEffect(overlayBadge) {
        if (overlayBadge != null) {
            delay(1100L)
            overlayBadge = null
        }
    }

    // Auto-hide video controls after 4s of inactivity while playing (TV & mobile)
    val anyModalOpen = showChapters || showTracks || showSubStyle || showToolsMenu || showSpeed || showSleep || showInfo || showPlaylist || showSubtitlePicker
    LaunchedEffect(controlsVisible, isPlaying, lastInteractionTick, anyModalOpen, locked, isScrubbing) {
        if (controlsVisible && isPlaying && !anyModalOpen && !locked && !isScrubbing) {
            delay(4000L)
            controlsVisible = false
        }
    }

    // Transfer TV D-pad focus into controls when shown, and back to root Box when hidden
    LaunchedEffect(controlsVisible, locked) {
        if (controlsVisible) {
            delay(80L)
            runCatching {
                if (locked) unlockFocusRequester.requestFocus()
                else playPauseFocusRequester.requestFocus()
            }
        } else {
            runCatching { playerFocusRequester.requestFocus() }
        }
    }

    BackHandler(enabled = locked) {
        controlsVisible = true
        lastInteractionTick++
        Toast.makeText(context, if (isPt) "Tela bloqueada — destrave para sair" else "Screen locked — unlock to exit", Toast.LENGTH_SHORT).show()
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            prefs.saveVideoPosition(playbackKey, exoPlayer.currentPosition)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            exoPlayer.release()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(playerFocusRequester)
            .focusable(enabled = !controlsVisible)
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (anyModalOpen) return@onPreviewKeyEvent false
                when (ev.key) {
                    Key.MediaPlayPause, Key.Spacebar -> {
                        if (!locked) {
                            if (exoPlayer.isPlaying) {
                                exoPlayer.pause()
                                overlayBadge = "❚❚"
                                controlsVisible = true
                            } else {
                                exoPlayer.play()
                                overlayBadge = "▶"
                            }
                            lastInteractionTick++
                        }
                        true
                    }
                    Key.MediaPlay -> {
                        if (!locked) { exoPlayer.play(); overlayBadge = "▶"; lastInteractionTick++ }
                        true
                    }
                    Key.MediaPause -> {
                        if (!locked) { exoPlayer.pause(); overlayBadge = "❚❚"; controlsVisible = true; lastInteractionTick++ }
                        true
                    }
                    Key.MediaFastForward -> {
                        if (!locked) {
                            val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(durationMs)
                            exoPlayer.seekTo(target)
                            overlayBadge = "+10s »"
                            lastInteractionTick++
                        }
                        true
                    }
                    Key.MediaRewind -> {
                        if (!locked) {
                            val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                            exoPlayer.seekTo(target)
                            overlayBadge = "« -10s"
                            lastInteractionTick++
                        }
                        true
                    }
                    Key.DirectionLeft -> {
                        if (!controlsVisible && !locked) {
                            val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                            exoPlayer.seekTo(target)
                            overlayBadge = "« -10s"
                            true
                        } else {
                            lastInteractionTick++
                            false
                        }
                    }
                    Key.DirectionRight -> {
                        if (!controlsVisible && !locked) {
                            val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(durationMs)
                            exoPlayer.seekTo(target)
                            overlayBadge = "+10s »"
                            true
                        } else {
                            lastInteractionTick++
                            false
                        }
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (!controlsVisible) {
                            controlsVisible = true
                            lastInteractionTick++
                            true
                        } else {
                            lastInteractionTick++
                            false
                        }
                    }
                    Key.DirectionUp, Key.DirectionDown, Key.Menu -> {
                        if (!controlsVisible) {
                            controlsVisible = true
                            lastInteractionTick++
                            true
                        } else {
                            lastInteractionTick++
                            false
                        }
                    }
                    else -> {
                        if (controlsVisible) lastInteractionTick++
                        false
                    }
                }
            }
            .pointerInput(locked) {
                detectTapGestures(
                    onTap = {
                        controlsVisible = !controlsVisible
                        if (controlsVisible) lastInteractionTick++
                    },
                    onLongPress = {
                        if (!locked) {
                            exoPlayer.setPlaybackSpeed(2f)
                            overlayBadge = "2.0x »"
                        }
                    },
                    onPress = {
                        tryAwaitRelease()
                        if (exoPlayer.playbackParameters.speed != speed) {
                            exoPlayer.setPlaybackSpeed(speed)
                        }
                    },
                    onDoubleTap = { offset ->
                        if (locked) return@detectTapGestures
                        val third = size.width / 3f
                        when {
                            offset.x < third -> {
                                exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                                overlayBadge = "« -10s"
                            }
                            offset.x > third * 2 -> {
                                exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(durationMs))
                                overlayBadge = "+10s »"
                            }
                            else -> {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                overlayBadge = if (exoPlayer.isPlaying) "▶" else "❚❚"
                            }
                        }
                    }
                )
            }
            .pointerInput(locked) {
                if (locked) return@pointerInput
                var startX = 0f
                var horizDrag = false
                detectDragGestures(
                    onDragStart = { start -> startX = start.x; horizDrag = false },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        if (abs(dragAmount.x) > abs(dragAmount.y) || horizDrag) {
                            horizDrag = true
                            val deltaMs = (dragAmount.x * 120).toLong()
                            val target = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, durationMs)
                            exoPlayer.seekTo(target)
                            overlayBadge = FormatUtils.formatDuration(target)
                        } else if (startX < size.width / 2f) {
                            val lp = activity?.window?.attributes
                            if (lp != null) {
                                val cur = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                                val next = (cur - dragAmount.y / 600f).coerceIn(0.05f, 1f)
                                lp.screenBrightness = next
                                activity.window.attributes = lp
                                overlayBadge = "☀ ${(next * 100).toInt()}%"
                            }
                        } else {
                            val maxVol = audioMgr.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                            val curVol = audioMgr.getStreamVolume(AudioManager.STREAM_MUSIC)
                            if (abs(dragAmount.y) > 8f) {
                                val nextVol = (curVol + if (dragAmount.y < 0) 1 else -1).coerceIn(0, maxVol)
                                audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, nextVol, 0)
                                overlayBadge = "🔊 ${(nextVol * 100 / maxVol.coerceAtLeast(1))}%"
                            }
                        }
                    }
                )
            }
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                            keepScreenOn = true
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    this.resizeMode = resizeMode
                }
            },
            update = { view ->
                view.resizeMode = resizeMode
                view.subtitleView?.let { sv ->
                    sv.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, subFontSizeSp)
                    sv.setBottomPaddingFraction(subBottomPadding)
                    val fgColor = when (subTextColor) {
                        1 -> AndroidColor.parseColor("#FFEB3B")
                        2 -> AndroidColor.parseColor("#4DE8E0")
                        3 -> AndroidColor.parseColor("#69F0AE")
                        else -> AndroidColor.WHITE
                    }
                    val bgColor = when (subBgStyle) {
                        1 -> AndroidColor.argb(145, 0, 0, 0)
                        2 -> AndroidColor.BLACK
                        else -> AndroidColor.TRANSPARENT
                    }
                    val edgeType = if (subBgStyle == 0) CaptionStyleCompat.EDGE_TYPE_OUTLINE else CaptionStyleCompat.EDGE_TYPE_NONE
                    sv.setStyle(
                        CaptionStyleCompat(
                            fgColor,
                            bgColor,
                            AndroidColor.TRANSPARENT,
                            edgeType,
                            AndroidColor.BLACK,
                            Typeface.DEFAULT_BOLD
                        )
                    )
                }
            }
        )

        overlayBadge?.let { badge ->
            Surface(color = Color.Black.copy(alpha = 0.72f), shape = RoundedCornerShape(12.dp), modifier = Modifier.align(Alignment.Center)) {
                Text(badge, color = IkariTeal, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp))
            }
        }

        AnimatedVisibility(visible = controlsVisible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (locked) {
                    PlayerGlassIconButton(
                        icon = Icons.Rounded.Lock,
                        contentDescription = if (isPt) "Destravar tela" else "Unlock screen",
                        active = true,
                        size = 46.dp,
                        onClick = { locked = false },
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .statusBarsPadding()
                            .padding(16.dp)
                            .focusRequester(unlockFocusRequester)
                    )
                } else {
                    // ZONE 1 — Clean 1-line Top Bar (Back + Title | Lock + Tools Menu)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.88f), Color.Black.copy(alpha = 0.42f), Color.Transparent)))
                            .statusBarsPadding()
                            .displayCutoutPadding()
                            .padding(horizontal = if (isTv) 28.dp else 14.dp, vertical = if (isTv) 16.dp else 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PlayerGlassIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = if (isPt) "Voltar" else "Back",
                            onClick = onBack
                        )
                        Column(modifier = Modifier.weight(1f).padding(horizontal = 2.dp)) {
                            Text(
                                currentFile.nameWithoutExtension,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 15.sp
                            )
                            currentChapter?.let { ch ->
                                Text(
                                    "${ch.title} • ${FormatUtils.formatDuration(positionMs)}",
                                    color = IkariTeal,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        PlayerGlassIconButton(
                            icon = Icons.Rounded.LockOpen,
                            contentDescription = if (isPt) "Bloquear tela" else "Lock screen",
                            onClick = { locked = true }
                        )
                        PlayerGlassIconButton(
                            icon = Icons.Rounded.MoreVert,
                            contentDescription = if (isPt) "Mais ferramentas" else "More tools",
                            active = showToolsMenu || loopA != null || sleepEndTime != null,
                            onClick = { showToolsMenu = !showToolsMenu }
                        )
                    }

                    // ZONE 2 — Pure Center Transport Controls (spacious on both Portrait & Landscape)
                    Row(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (isTv) 22.dp else 14.dp)
                    ) {
                        PlayerGlassIconButton(
                            icon = Icons.Rounded.SkipPrevious,
                            contentDescription = if (isPt) "Capítulo anterior" else "Previous chapter",
                            enabled = chapters.isNotEmpty() || currentIndex > 0,
                            size = 44.dp,
                            onClick = {
                                if (chapters.isNotEmpty()) {
                                    val curIdx = chapters.indexOfLast { it.startMs <= positionMs + 1500L }.coerceAtLeast(0)
                                    val targetIdx = if (positionMs - chapters[curIdx].startMs > 5000L) curIdx else (curIdx - 1).coerceAtLeast(0)
                                    val target = chapters[targetIdx]
                                    exoPlayer.seekTo(target.startMs)
                                    overlayBadge = "${target.title} • ${FormatUtils.formatDuration(target.startMs)}"
                                } else if (currentIndex > 0) {
                                    currentIndex--
                                }
                            }
                        )
                        PlayerGlassIconButton(
                            icon = Icons.Rounded.Replay10,
                            contentDescription = "-10s",
                            size = 48.dp,
                            onClick = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) }
                        )
                        Surface(
                            onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                            shape = CircleShape,
                            color = IkariTeal,
                            border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.28f)),
                            modifier = Modifier
                                .size(66.dp)
                                .focusRequester(playPauseFocusRequester)
                                .tvFocusHighlight(CircleShape, focusColor = Color.White, borderWidth = 3.5.dp, focusScale = 1.08f)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                Icon(
                                    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause" else "Play",
                                    tint = Color.White,
                                    modifier = Modifier.size(38.dp)
                                )
                            }
                        }
                        PlayerGlassIconButton(
                            icon = Icons.Rounded.Forward10,
                            contentDescription = "+10s",
                            size = 48.dp,
                            onClick = { exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(durationMs)) }
                        )
                        PlayerGlassIconButton(
                            icon = Icons.Rounded.SkipNext,
                            contentDescription = if (isPt) "Próximo capítulo" else "Next chapter",
                            enabled = chapters.isNotEmpty() || currentIndex < playlist.lastIndex,
                            size = 44.dp,
                            onClick = {
                                if (chapters.isNotEmpty()) {
                                    val nextCh = chapters.firstOrNull { it.startMs > positionMs + 1000L }
                                    if (nextCh != null) {
                                        exoPlayer.seekTo(nextCh.startMs)
                                        overlayBadge = "${nextCh.title} • ${FormatUtils.formatDuration(nextCh.startMs)}"
                                    }
                                } else if (currentIndex < playlist.lastIndex) {
                                    currentIndex++
                                }
                            }
                        )
                    }

                    // ZONE 3 — Clean Bottom Bar (SeekBar + compact 1-line essential actions)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.92f))))
                            .navigationBarsPadding()
                            .displayCutoutPadding()
                            .padding(horizontal = if (isTv) 28.dp else 14.dp, vertical = if (isTv) 16.dp else 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val shownPosMs = if (isScrubbing) scrubPosMs else positionMs
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                FormatUtils.formatDuration(shownPosMs),
                                color = if (isScrubbing) IkariTeal else Color.White,
                                fontSize = 12.sp,
                                fontWeight = if (isScrubbing) FontWeight.Bold else FontWeight.Medium
                            )
                            VideoSeekBar(
                                positionMs = positionMs,
                                durationMs = durationMs,
                                chapters = chapters,
                                isScrubbing = isScrubbing,
                                scrubPosMs = scrubPosMs,
                                onScrubChange = { target ->
                                    isScrubbing = true
                                    scrubPosMs = target.coerceIn(0L, durationMs.coerceAtLeast(0L))
                                    lastInteractionTick++
                                },
                                onScrubCommit = { target ->
                                    val clamped = target.coerceIn(0L, durationMs.coerceAtLeast(0L))
                                    exoPlayer.seekTo(clamped)
                                    positionMs = clamped
                                    isScrubbing = false
                                    seekHoldTicks = 0
                                    scrubCommitTick = 0
                                    lastInteractionTick++
                                },
                                onDpadStep = { direction ->
                                    val baseStep = when {
                                        durationMs in 1L..180_000L -> 5_000L
                                        seekHoldTicks > 10 -> 60_000L
                                        seekHoldTicks > 3 -> 30_000L
                                        else -> 10_000L
                                    }
                                    val origin = if (isScrubbing) scrubPosMs else positionMs
                                    val next = (origin + direction * baseStep).coerceIn(0L, durationMs.coerceAtLeast(0L))
                                    isScrubbing = true
                                    scrubPosMs = next
                                    seekHoldTicks++
                                    scrubCommitTick++
                                    lastInteractionTick++
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 10.dp)
                            )
                            Text(
                                FormatUtils.formatDuration(durationMs),
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PlayerToolButton(
                                icon = Icons.Rounded.Speed,
                                label = "${speed}x",
                                active = speed != 1f,
                                onClick = { showSpeed = true }
                            )
                            PlayerToolButton(
                                icon = Icons.Rounded.ClosedCaption,
                                label = if (isPt) "Legenda" else "Subtitle",
                                onClick = { forceLocalSubPicker = false; showSubtitlePicker = true }
                            )
                            PlayerToolButton(
                                icon = Icons.Rounded.Tune,
                                label = if (subOffsetMs != 0L) "${if (subOffsetMs > 0) "+" else ""}${String.format("%.1f", subOffsetMs / 1000.0)}s" else (if (isPt) "Sincronia" else "Sync"),
                                active = subOffsetMs != 0L,
                                onClick = {
                                    controlsVisible = false
                                    showSubStyle = true
                                }
                            )
                            PlayerToolButton(
                                icon = Icons.Rounded.AspectRatio,
                                label = resizeLabel,
                                active = resizeMode != AspectRatioFrameLayout.RESIZE_MODE_FIT,
                                onClick = {
                                    resizeMode = when (resizeMode) {
                                        AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                    }
                                }
                            )
                            if (!isTv) {
                                PlayerToolButton(
                                    icon = Icons.Rounded.ScreenRotation,
                                    label = if (isPt) "Girar" else "Rotate",
                                    onClick = {
                                        val isLand = activity?.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                        activity?.requestedOrientation = if (isLand) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Compact glass Tools Menu popup (keeps the player screen uncluttered on Phone & TV)
    if (showToolsMenu) {
        AlertDialog(
            shape = RoundedCornerShape(18.dp),
            containerColor = Color(0xF00D161A),
            onDismissRequest = { showToolsMenu = false },
            title = {
                Text(
                    if (isPt) "Ferramentas do Player" else "Player Tools",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        PlayerToolButton(
                            icon = Icons.Rounded.Subtitles,
                            label = if (isPt) "Faixas" else "Tracks",
                            onClick = { showToolsMenu = false; showTracks = true },
                            modifier = Modifier.weight(1f)
                        )
                        PlayerToolButton(
                            icon = Icons.Rounded.Bookmarks,
                            label = if (isPt) "Capítulos" else "Chapters",
                            onClick = { showToolsMenu = false; showChapters = true },
                            modifier = Modifier.weight(1f)
                        )
                        PlayerToolButton(
                            icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                            label = "Playlist",
                            onClick = { showToolsMenu = false; showPlaylist = true },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        PlayerToolButton(
                            icon = Icons.Rounded.Repeat,
                            label = when {
                                loopA != null && loopB != null -> "A-B ✓"
                                loopA != null -> "A→?"
                                else -> "A-B"
                            },
                            active = loopA != null,
                            onClick = {
                                when {
                                    loopA == null -> { loopA = positionMs; overlayBadge = "A: ${FormatUtils.formatDuration(positionMs)}" }
                                    loopB == null -> { loopB = positionMs; overlayBadge = "A-B Loop ON" }
                                    else -> { loopA = null; loopB = null; overlayBadge = "A-B OFF" }
                                }
                                showToolsMenu = false
                            },
                            modifier = Modifier.weight(1f)
                        )
                        PlayerToolButton(
                            icon = Icons.Rounded.Bedtime,
                            label = if (sleepEndTime != null) "Timer ✓" else "Timer",
                            active = sleepEndTime != null,
                            onClick = { showToolsMenu = false; showSleep = true },
                            modifier = Modifier.weight(1f)
                        )
                        PlayerToolButton(
                            icon = Icons.Rounded.PictureInPictureAlt,
                            label = "PiP",
                            onClick = {
                                showToolsMenu = false
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
                                    runCatching {
                                        activity.enterPictureInPictureMode(PictureInPictureParams.Builder().build())
                                    }.onFailure {
                                        Toast.makeText(context, "PiP indisponível", Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    Toast.makeText(context, "PiP indisponível", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        PlayerToolButton(
                            icon = Icons.Rounded.PhotoCamera,
                            label = if (isPt) "Print" else "Snap",
                            onClick = {
                                showToolsMenu = false
                                if (isRemoteStream) {
                                    Toast.makeText(context, if (isPt) "Print indisponível em stream remoto" else "Snapshot unavailable for remote streams", Toast.LENGTH_SHORT).show()
                                } else {
                                    val targetPath = currentFile.absolutePath
                                    val snapPosUs = positionMs * 1000L
                                    playerScope.launch {
                                        val savedName = withContext(Dispatchers.IO) {
                                            val mmr = MediaMetadataRetriever()
                                            var frame: Bitmap? = null
                                            try {
                                                mmr.setDataSource(targetPath)
                                                frame = mmr.getFrameAtTime(snapPosUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                                                if (frame != null) {
                                                    val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "IkariFiles").apply { mkdirs() }
                                                    val out = File(dir, "frame_${System.currentTimeMillis()}.jpg")
                                                    FileOutputStream(out).use { frame.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                                                    out.name
                                                } else null
                                            } catch (_: Throwable) {
                                                null
                                            } finally {
                                                runCatching { frame?.recycle() }
                                                runCatching { mmr.release() }
                                            }
                                        }
                                        if (savedName != null) {
                                            Toast.makeText(context, "${if (isPt) "Print salvo:" else "Saved:"} $savedName", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, if (isPt) "Não foi possível capturar o frame" else "Could not capture frame", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        PlayerToolButton(
                            icon = Icons.Rounded.SkipNext,
                            label = if (autoPlayNext) "Auto ✓" else "Auto",
                            active = autoPlayNext,
                            onClick = {
                                autoPlayNext = !autoPlayNext
                                overlayBadge = if (autoPlayNext) "Auto-Próx ON" else "Auto-Próx OFF"
                                showToolsMenu = false
                            },
                            modifier = Modifier.weight(1f)
                        )
                        PlayerToolButton(
                            icon = Icons.Rounded.Info,
                            label = "Info",
                            onClick = { showToolsMenu = false; showInfo = true },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
                    onClick = { showToolsMenu = false }
                ) {
                    Text(if (isPt) "Fechar" else "Close", color = IkariTeal)
                }
            }
        )
    }

    if (showChapters) {
        VideoChaptersDialog(
            chapters = chapters,
            currentChapterIndex = currentChapter?.index,
            positionMs = positionMs,
            isPt = isPt,
            onAddBookmark = {
                val title = "Marcador ${FormatUtils.formatDuration(positionMs)}"
                val updated = (customBookmarks + (positionMs to title)).sortedBy { it.first }
                customBookmarks = updated
                prefs.saveVideoBookmarks(currentFile.absolutePath, updated)
            },
            onSeekChapter = { ch ->
                exoPlayer.seekTo(ch.startMs)
                overlayBadge = "${ch.title} • ${FormatUtils.formatDuration(ch.startMs)}"
                showChapters = false
            },
            onDismiss = { showChapters = false }
        )
    }

    if (showTracks) {
        VideoTracksSheet(exoPlayer = exoPlayer, isPt = isPt, onDismiss = { showTracks = false })
    }

    if (showSubStyle) {
        fun reloadWithOffset(newOffsetMs: Long) {
            subOffsetMs = newOffsetMs
            subReloadJob?.cancel()
            val loc = lastLocalSub
            val rem = lastRemoteSubBytes
            if (loc != null) {
                subReloadJob = playerScope.launch {
                    val prepared = withContext(Dispatchers.IO) {
                        runCatching { SubtitleCharsetHelper.prepareUtf8Subtitle(context, loc.first, loc.second, offsetMs = newOffsetMs) }.getOrNull()
                    }
                    if (prepared != null) {
                        val subConfig = MediaItem.SubtitleConfiguration.Builder(prepared.uri)
                            .setMimeType(prepared.mimeType)
                            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                            .build()
                        val pos = exoPlayer.currentPosition
                        val videoUri = if (isRemoteStream) Uri.parse(path) else Uri.fromFile(currentFile)
                        exoPlayer.setMediaItem(MediaItem.Builder().setUri(videoUri).setSubtitleConfigurations(listOf(subConfig)).build(), pos)
                        exoPlayer.prepare()
                        exoPlayer.setPlaybackSpeed(speed)
                        exoPlayer.playWhenReady = true
                    }
                }
            } else if (rem != null) {
                subReloadJob = playerScope.launch {
                    val prepared = withContext(Dispatchers.IO) {
                        runCatching {
                            val ext = rem.first.substringAfterLast('.', "srt").lowercase().ifBlank { "srt" }
                            val tmpDir = File(context.cacheDir, "subs_ftp").apply { mkdirs() }
                            val tmpFile = File(tmpDir, "sync_tmp.$ext")
                            tmpFile.writeBytes(rem.second)
                            try {
                                SubtitleCharsetHelper.prepareUtf8Subtitle(context, tmpFile, rem.third, offsetMs = newOffsetMs)
                            } finally {
                                runCatching { tmpFile.delete() }
                            }
                        }.getOrNull()
                    }
                    if (prepared != null) {
                        val subConfig = MediaItem.SubtitleConfiguration.Builder(prepared.uri)
                            .setMimeType(prepared.mimeType)
                            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                            .build()
                        val pos = exoPlayer.currentPosition
                        val videoUri = if (isRemoteStream) Uri.parse(path) else Uri.fromFile(currentFile)
                        exoPlayer.setMediaItem(MediaItem.Builder().setUri(videoUri).setSubtitleConfigurations(listOf(subConfig)).build(), pos)
                        exoPlayer.prepare()
                        exoPlayer.setPlaybackSpeed(speed)
                        exoPlayer.playWhenReady = true
                    }
                }
            }
        }

        // Compact floating top-edge glass bar so the video & bottom subtitle stay 100% visible (especially on TV)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = if (isTv) 28.dp else 12.dp, vertical = if (isTv) 14.dp else 10.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xCC0D161A),
                border = BorderStroke(1.dp, IkariTeal.copy(alpha = 0.55f)),
                tonalElevation = 0.dp,
                modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Row 1: Timing offset controls + Close
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            if (isPt) "Sincronia: ${if (subOffsetMs > 0) "+" else ""}${String.format("%.1f", subOffsetMs / 1000.0)}s"
                            else "Sync: ${if (subOffsetMs > 0) "+" else ""}${String.format("%.1f", subOffsetMs / 1000.0)}s",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(end = 4.dp)
                        )
                        listOf(-500L to "-0.5s", -100L to "-0.1s", 0L to "0s", 100L to "+0.1s", 500L to "+0.5s").forEach { (delta, lbl) ->
                            val isZero = delta == 0L
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isZero && subOffsetMs == 0L) IkariTeal.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .tvFocusHighlight(RoundedCornerShape(8.dp))
                                    .clickable { reloadWithOffset(if (isZero) 0L else subOffsetMs + delta) }
                            ) {
                                Text(
                                    lbl,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f, fill = false))
                        PlayerGlassIconButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = if (isPt) "Fechar" else "Close",
                            size = 32.dp,
                            onClick = { showSubStyle = false }
                        )
                    }
                    // Row 2: Size (- / +) + Background style + Pick .srt shortcut
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            if (isPt) "Tam: ${subFontSizeSp.toInt()}sp" else "Size: ${subFontSizeSp.toInt()}sp",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 11.sp
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .tvFocusHighlight(RoundedCornerShape(8.dp))
                                .clickable {
                                    val next = (subFontSizeSp - 2f).coerceAtLeast(12f)
                                    subFontSizeSp = next
                                    prefs.subFontSizeSp = next
                                }
                        ) {
                            Text("A-", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .tvFocusHighlight(RoundedCornerShape(8.dp))
                                .clickable {
                                    val next = (subFontSizeSp + 2f).coerceAtMost(32f)
                                    subFontSizeSp = next
                                    prefs.subFontSizeSp = next
                                }
                        ) {
                            Text("A+", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                        }
                        listOf(
                            0 to (if (isPt) "Contorno" else "Outline"),
                            1 to (if (isPt) "Leve" else "Light box"),
                            2 to (if (isPt) "Sólida" else "Solid")
                        ).forEach { (styleId, label) ->
                            val selected = subBgStyle == styleId
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) IkariTeal.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.12f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .tvFocusHighlight(RoundedCornerShape(8.dp))
                                    .clickable { subBgStyle = styleId; prefs.subBgStyle = styleId }
                            ) {
                                Text(label, color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                            }
                        }
                        if (lastLocalSub == null && lastRemoteSubBytes == null) {
                            Text(
                                if (isPt) "• Carregue um .srt em Legenda para sincronizar"
                                else "• Load a .srt via Subtitle to sync",
                                color = Color(0xFFFFD54F),
                                fontSize = 10.sp
                            )
                        }
                    }
                    // Row 3: Subtitle text color + Vertical height (bottom padding fraction)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            if (isPt) "Cor:" else "Color:",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 11.sp
                        )
                        listOf(
                            0 to Color.White,
                            1 to Color(0xFFFFEB3B),
                            2 to Color(0xFF4DE8E0),
                            3 to Color(0xFF69F0AE)
                        ).forEach { (colorId, swatch) ->
                            val selected = subTextColor == colorId
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .tvFocusHighlight(CircleShape)
                                    .background(swatch)
                                    .then(
                                        if (selected) Modifier.border(2.5.dp, IkariTeal, CircleShape)
                                        else Modifier.border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                                    )
                                    .clickable {
                                        subTextColor = colorId
                                        prefs.subTextColor = colorId
                                    }
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (isPt) "Altura: ${(subBottomPadding * 100).toInt()}%"
                            else "Height: ${(subBottomPadding * 100).toInt()}%",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 11.sp
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .tvFocusHighlight(RoundedCornerShape(8.dp))
                                .clickable {
                                    val next = (subBottomPadding - 0.04f).coerceAtLeast(0.02f)
                                    subBottomPadding = next
                                    prefs.subBottomPadding = next
                                }
                        ) {
                            Text("↓", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .tvFocusHighlight(RoundedCornerShape(8.dp))
                                .clickable {
                                    val next = (subBottomPadding + 0.04f).coerceAtMost(0.40f)
                                    subBottomPadding = next
                                    prefs.subBottomPadding = next
                                }
                        ) {
                            Text("↑", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                        }
                    }
                }
            }
        }
    }

    if (showPlaylist) {
        VideoPlaylistSheet(
            playlist = playlist,
            currentIndex = currentIndex,
            isPt = isPt,
            onSelect = { idx -> currentIndex = idx; showPlaylist = false },
            onDismiss = { showPlaylist = false }
        )
    }

    if (showSpeed) {
        VideoSpeedDialog(
            currentSpeed = speed,
            isPt = isPt,
            onSelectSpeed = { sp -> speed = sp; exoPlayer.setPlaybackSpeed(sp); showSpeed = false },
            onDismiss = { showSpeed = false }
        )
    }

    if (showSleep) {
        VideoSleepDialog(
            isPt = isPt,
            onSelectMinutes = { min ->
                sleepEndTime = if (min == 0) null else System.currentTimeMillis() + min * 60_000L
                overlayBadge = if (min == 0) "Timer OFF" else "Timer: ${min}min"
                showSleep = false
            },
            onDismiss = { showSleep = false }
        )
    }

    if (showInfo) {
        VideoInfoDialog(
            currentFile = currentFile,
            durationMs = durationMs,
            width = exoPlayer.videoSize.width,
            height = exoPlayer.videoSize.height,
            isPt = isPt,
            onDismiss = { showInfo = false }
        )
    }

    if (showSubtitlePicker) {
        fun applyPreparedSubtitle(prepared: PreparedSubtitle?) {
            if (prepared == null) {
                Toast.makeText(
                    context,
                    if (isPt) "Erro ao ler a legenda" else "Failed to read subtitle",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                val subConfig = MediaItem.SubtitleConfiguration.Builder(prepared.uri)
                    .setMimeType(prepared.mimeType)
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    .build()
                val pos = exoPlayer.currentPosition
                val videoUri = if (isRemoteStream) Uri.parse(path) else Uri.fromFile(currentFile)
                val item = MediaItem.Builder()
                    .setUri(videoUri)
                    .setSubtitleConfigurations(listOf(subConfig))
                    .build()
                exoPlayer.setMediaItem(item, pos)
                exoPlayer.prepare()
                exoPlayer.setPlaybackSpeed(speed)
                exoPlayer.playWhenReady = true
                Toast.makeText(
                    context,
                    if (isPt) "Legenda carregada (${prepared.detectedCharset} → UTF-8)"
                    else "Subtitle loaded (${prepared.detectedCharset} → UTF-8)",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        val useFtpSubPicker = isRemoteStream && !forceLocalSubPicker && com.mazokazorb.ikarifiles.ftp.FtpClientSession.connected
        if (useFtpSubPicker) {
            FtpSubtitlePickerDialog(
                initialRemotePath = com.mazokazorb.ikarifiles.ftp.FtpClientSession.currentPath,
                videoBaseName = currentFile.nameWithoutExtension,
                isPt = isPt,
                onSelectRemote = { entry, forcedCharset ->
                    showSubtitlePicker = false
                    playerScope.launch {
                        val prepared = withContext(Dispatchers.IO) {
                            runCatching {
                                val bytes = com.mazokazorb.ikarifiles.ftp.FtpClientSession.client.downloadToBytes(
                                    entry.path,
                                    maxBytes = 8 * 1024 * 1024
                                )
                                val ext = entry.name.substringAfterLast('.', "srt").lowercase().ifBlank { "srt" }
                                val tmpDir = File(context.cacheDir, "subs_ftp").apply { mkdirs() }
                                val safeName = entry.name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9._-]"), "_").take(64)
                                val tmpFile = File(tmpDir, "${safeName}.$ext")
                                tmpFile.writeBytes(bytes)
                                lastLocalSub = null
                                lastRemoteSubBytes = Triple(entry.name, bytes, forcedCharset)
                                try {
                                    SubtitleCharsetHelper.prepareUtf8Subtitle(context, tmpFile, forcedCharset, offsetMs = subOffsetMs)
                                } finally {
                                    runCatching { tmpFile.delete() }
                                }
                            }.getOrNull()
                        }
                        applyPreparedSubtitle(prepared)
                    }
                },
                onSwitchToLocal = { forceLocalSubPicker = true },
                onDismiss = { showSubtitlePicker = false }
            )
        } else {
            val startDir = if (isRemoteStream) {
                Environment.getExternalStorageDirectory()
            } else {
                currentFile.parentFile ?: Environment.getExternalStorageDirectory()
            }
            SubtitlePickerDialog(
                initialDir = startDir,
                videoBaseName = currentFile.nameWithoutExtension,
                isPt = isPt,
                onSelect = { file, forcedCharset ->
                    showSubtitlePicker = false
                    playerScope.launch {
                        lastRemoteSubBytes = null
                        lastLocalSub = file to forcedCharset
                        val prepared = withContext(Dispatchers.IO) {
                            runCatching { SubtitleCharsetHelper.prepareUtf8Subtitle(context, file, forcedCharset, offsetMs = subOffsetMs) }.getOrNull()
                        }
                        applyPreparedSubtitle(prepared)
                    }
                },
                onDismiss = { showSubtitlePicker = false }
            )
        }
    }
}

@Composable
private fun PlayerGlassIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    enabled: Boolean = true,
    size: androidx.compose.ui.unit.Dp = 42.dp
) {
    val bg = when {
        active -> IkariTeal.copy(alpha = 0.24f)
        else -> Color.White.copy(alpha = 0.12f)
    }
    val borderColor = when {
        active -> IkariTeal.copy(alpha = 0.72f)
        else -> Color.White.copy(alpha = 0.16f)
    }
    val tint = when {
        !enabled -> Color.White.copy(alpha = 0.35f)
        active -> IkariTeal
        else -> Color.White
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = bg,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .size(size)
            .tvFocusHighlight(CircleShape, focusColor = Color.White, borderWidth = 3.dp, focusScale = 1.12f)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun PlayerToolButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false
) {
    val bg = if (active) IkariTeal.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.12f)
    val borderColor = if (active) IkariTeal.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.16f)
    val contentColor = if (active) IkariTeal else Color.White
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = bg,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .height(38.dp)
            .tvFocusHighlight(RoundedCornerShape(12.dp), focusColor = IkariTeal, borderWidth = 3.dp, focusScale = 1.07f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(16.dp))
            Text(
                text = label,
                color = contentColor,
                fontSize = 12.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun VideoSeekBar(
    positionMs: Long,
    durationMs: Long,
    chapters: List<VideoChapter>,
    isScrubbing: Boolean,
    scrubPosMs: Long,
    onScrubChange: (Long) -> Unit,
    onScrubCommit: (Long) -> Unit,
    onDpadStep: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    var barWidthPx by remember { mutableIntStateOf(1) }
    val activePos = if (isScrubbing) scrubPosMs else positionMs
    val progress = if (durationMs > 0L) (activePos.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val highlighted = isFocused || isScrubbing

    val trackHeight by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (highlighted) 7.dp else 4.dp,
        label = "seekTrackHeight"
    )
    val thumbRadius by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (highlighted) 10.dp else 6.dp,
        label = "seekThumbRadius"
    )

    Column(modifier = modifier) {
        // Floating preview pill above the bar while focused or scrubbing
        if (isScrubbing || isFocused) {
            val deltaMs = activePos - positionMs
            val deltaLabel = when {
                !isScrubbing || deltaMs == 0L -> ""
                deltaMs > 0L -> " (+${FormatUtils.formatDuration(deltaMs)})"
                else -> " (-${FormatUtils.formatDuration(-deltaMs)})"
            }
            BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                val pillOffset = (maxWidth * progress - 44.dp).coerceIn(0.dp, (maxWidth - 88.dp).coerceAtLeast(0.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Black.copy(alpha = 0.86f),
                    border = BorderStroke(1.dp, IkariTeal.copy(alpha = 0.75f)),
                    modifier = Modifier.offset(x = pillOffset)
                ) {
                    Text(
                        text = "${FormatUtils.formatDuration(activePos)}$deltaLabel",
                        color = if (isScrubbing) IkariTeal else Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .onSizeChanged { barWidthPx = it.width.coerceAtLeast(1) }
                .onFocusChanged { isFocused = it.isFocused }
                .focusable()
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (ev.key) {
                        Key.DirectionLeft -> {
                            onDpadStep(-1)
                            true
                        }
                        Key.DirectionRight -> {
                            onDpadStep(+1)
                            true
                        }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            if (isScrubbing) {
                                onScrubCommit(scrubPosMs)
                                true
                            } else {
                                false
                            }
                        }
                        else -> false
                    }
                }
                .pointerInput(durationMs) {
                    detectTapGestures { offset ->
                        if (durationMs > 0L) {
                            val frac = (offset.x / barWidthPx.toFloat()).coerceIn(0f, 1f)
                            onScrubCommit((frac * durationMs).toLong())
                        }
                    }
                }
                .pointerInput(durationMs) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            if (durationMs > 0L) {
                                val frac = (offset.x / barWidthPx.toFloat()).coerceIn(0f, 1f)
                                onScrubChange((frac * durationMs).toLong())
                            }
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            if (durationMs > 0L) {
                                val frac = (change.position.x / barWidthPx.toFloat()).coerceIn(0f, 1f)
                                onScrubChange((frac * durationMs).toLong())
                            }
                        },
                        onDragEnd = {
                            onScrubCommit(scrubPosMs)
                        },
                        onDragCancel = {
                            onScrubCommit(scrubPosMs)
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxWidth().height(28.dp)) {
                val trackH = trackHeight.toPx()
                val cy = size.height / 2f
                val corner = CornerRadius(trackH / 2f, trackH / 2f)

                // Inactive track
                drawRoundRect(
                    color = Color.White.copy(alpha = if (highlighted) 0.34f else 0.24f),
                    topLeft = Offset(0f, cy - trackH / 2f),
                    size = Size(size.width, trackH),
                    cornerRadius = corner
                )

                // Played track
                val playedW = (size.width * progress).coerceIn(0f, size.width)
                if (highlighted && playedW > 0f) {
                    drawRoundRect(
                        color = IkariTeal.copy(alpha = 0.28f),
                        topLeft = Offset(0f, cy - (trackH + 4.dp.toPx()) / 2f),
                        size = Size(playedW, trackH + 4.dp.toPx()),
                        cornerRadius = CornerRadius((trackH + 4.dp.toPx()) / 2f, (trackH + 4.dp.toPx()) / 2f)
                    )
                }
                if (playedW > 0f) {
                    drawRoundRect(
                        color = IkariTeal,
                        topLeft = Offset(0f, cy - trackH / 2f),
                        size = Size(playedW, trackH),
                        cornerRadius = corner
                    )
                }

                // Subtle chapter/bookmark ticks
                if (durationMs > 0L) {
                    chapters.forEach { ch ->
                        val x = ((ch.startMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)) * size.width
                        if (x in 6f..(size.width - 6f)) {
                            drawLine(
                                color = if (ch.isCustom) Color(0xFFFFD54F).copy(alpha = 0.9f) else Color.White.copy(alpha = 0.55f),
                                start = Offset(x, cy - trackH / 2f - 1.dp.toPx()),
                                end = Offset(x, cy + trackH / 2f + 1.dp.toPx()),
                                strokeWidth = 2.dp.toPx()
                            )
                        }
                    }
                }

                // Thumb with crisp white halo when focused or scrubbing (no bulky outer box)
                val r = thumbRadius.toPx()
                val thumbX = playedW.coerceIn(r, (size.width - r).coerceAtLeast(r))
                if (highlighted) {
                    drawCircle(
                        color = Color.White,
                        radius = r + 2.5.dp.toPx(),
                        center = Offset(thumbX, cy)
                    )
                }
                drawCircle(
                    color = IkariTeal,
                    radius = r,
                    center = Offset(thumbX, cy)
                )
            }
        }
    }
}
