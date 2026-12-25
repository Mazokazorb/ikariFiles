package com.mazokazorb.ikarifiles.ui.screens

import androidx.compose.foundation.shape.CircleShape
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import com.mazokazorb.ikarifiles.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Pure, lightweight Image Viewer (editing mode removed as requested).
 * Supports pinch-to-zoom, double-tap zoom, pan, preview rotation, share, and file info.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageEditorScreen(
    path: String,
    isPt: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val file = remember(path) { File(path) }
    var bitmap by remember(path) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(path) { mutableStateOf(true) }
    var showInfo by remember { mutableStateOf(false) }

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var rotationDeg by remember { mutableFloatStateOf(0f) }

    val transformState = rememberTransformableState { zoomChange, offsetChange, _ ->
        val newScale = (scale * zoomChange).coerceIn(1f, 5f)
        scale = newScale
        offset = if (newScale > 1f) offset + offsetChange else Offset.Zero
    }

    LaunchedEffect(path) {
        loading = true
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, opts)
                var sample = 1
                while (opts.outWidth / sample > 2400 || opts.outHeight / sample > 2400) sample *= 2
                BitmapFactory.decodeFile(
                    file.absolutePath,
                    BitmapFactory.Options().apply { inSampleSize = sample }
                )
            }.getOrNull()
        }
        loading = false
    }

    Scaffold(
        containerColor = Color.Black,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black.copy(alpha = 0.85f),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                navigationIcon = {
                    IconButton(onClick = onBack,
                        modifier = Modifier.tvFocusHighlight(CircleShape)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Text(
                        file.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                },
                actions = {
                    IconButton(onClick = { rotationDeg = (rotationDeg + 90f) % 360f },
                        modifier = Modifier.tvFocusHighlight(CircleShape)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = if (isPt) "Girar visualização" else "Rotate preview")
                    }
                    IconButton(onClick = { FormatUtils.shareFile(context, file) },
                        modifier = Modifier.tvFocusHighlight(CircleShape)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = if (isPt) "Compartilhar" else "Share")
                    }
                    IconButton(onClick = { showInfo = true },
                        modifier = Modifier.tvFocusHighlight(CircleShape)
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = if (isPt) "Detalhes" else "Details")
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .padding(padding)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.2f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = 2.5f
                            }
                        }
                    )
                }
                .transformable(state = transformState),
            contentAlignment = Alignment.Center
        ) {
            val currentBmp = bitmap
            when {
                loading -> CircularProgressIndicator(color = Color.White)
                currentBmp != null -> {
                    Image(
                        bitmap = currentBmp.asImageBitmap(),
                        contentDescription = file.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                                rotationZ = rotationDeg
                            }
                    )
                }
                else -> {
                    Text(
                        if (isPt) "Não foi possível abrir a imagem." else "Failed to load image.",
                        color = Color.LightGray,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }

    if (showInfo) {
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { showInfo = false },
            title = { Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${if (isPt) "Tamanho" else "Size"}: ${FormatUtils.formatBytes(file.length())}", fontSize = 13.sp)
                    bitmap?.let { b ->
                        Text("${if (isPt) "Resolução" else "Resolution"}: ${b.width} × ${b.height} px", fontSize = 13.sp)
                    }
                    Text("${if (isPt) "Modificado" else "Modified"}: ${FormatUtils.formatDate(file.lastModified())}", fontSize = 13.sp)
                    Text("${if (isPt) "Caminho" else "Path"}: ${file.absolutePath}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = { showInfo = false },
                    modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))
                ) { Text("OK") }
            }
        )
    }
}
