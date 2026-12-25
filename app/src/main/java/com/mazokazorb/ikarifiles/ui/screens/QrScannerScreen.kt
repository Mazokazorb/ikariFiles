package com.mazokazorb.ikarifiles.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.viewinterop.AndroidView
import com.mazokazorb.ikarifiles.ftp.QrHelper
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QrScannerScreen(
    isPt: Boolean,
    onBack: () -> Unit,
    onQrScanned: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var hasCameraPerm by remember {
        mutableStateOf(
            context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var manualUrl by remember { mutableStateOf("") }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasCameraPerm = it
    }
    var showImagePicker by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!hasCameraPerm) permLauncher.launch(Manifest.permission.CAMERA)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text(if (isPt) "Ler QR Code FTP" else "Scan FTP QR Code", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { showImagePicker = true }) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Pick image")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                if (hasCameraPerm) {
                    CameraQrPreview(onDecoded = onQrScanned)
                    Box(
                        modifier = Modifier
                            .size(230.dp)
                            .border(3.dp, IkariTeal, RoundedCornerShape(16.dp))
                    )
                    Text(
                        if (isPt) "Aponte para o QR Code do outro aparelho" else "Point at the other device's QR code",
                        color = Color.White,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 24.dp)
                            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.CameraAlt, null, tint = Color.White, modifier = Modifier.size(48.dp))
                        Text(
                            if (isPt) "Permissão de câmera necessária" else "Camera permission required",
                            color = Color.White
                        )
                        Button(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { permLauncher.launch(Manifest.permission.CAMERA) }) {
                            Text(if (isPt) "Conceder permissão" else "Grant permission")
                        }
                    }
                }
            }

            Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        if (isPt) "Ou cole o endereço FTP manualmente:" else "Or paste FTP URL manually:",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = manualUrl,
                            onValueChange = { manualUrl = it },
                            placeholder = { Text("ftp://user:pass@192.168.1.5:2121", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { if (manualUrl.isNotBlank()) onQrScanned(manualUrl.trim()) },
                            colors = ButtonDefaults.buttonColors(containerColor = IkariTeal, contentColor = MaterialTheme.colorScheme.onPrimary)
                        ) {
                            Text(if (isPt) "Ir" else "Go")
                        }
                    }
                }
            }
        }
    }

    if (showImagePicker) {
        LocalFilePickerDialog(
            isPt = isPt,
            title = if (isPt) "Escolher imagem com QR" else "Choose QR image",
            allowedExtensions = setOf("jpg", "jpeg", "png", "webp", "bmp"),
            onSelectFile = { imgFile ->
                showImagePicker = false
                scope.launch {
                    val decoded = withContext(Dispatchers.IO) {
                        val bmp = runCatching { BitmapFactory.decodeFile(imgFile.absolutePath) }.getOrNull() ?: return@withContext null
                        try {
                            QrHelper.decodeFromBitmap(bmp)
                        } finally {
                            bmp.recycle()
                        }
                    }
                    if (decoded != null) {
                        onQrScanned(decoded)
                    } else {
                        Toast.makeText(
                            context,
                            if (isPt) "Nenhum QR Code encontrado na imagem" else "No QR code found in image",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            },
            onDismiss = { showImagePicker = false }
        )
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun CameraQrPreview(onDecoded: (String) -> Unit) {
    val context = LocalContext.current
    val found = remember { AtomicBoolean(false) }

    DisposableEffect(Unit) {
        onDispose { found.set(true) }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            val tv = TextureView(ctx)
            val thread = HandlerThread("QrCamThread").apply { start() }
            val handler = Handler(thread.looper)
            var camDevice: CameraDevice? = null
            var imageReader: ImageReader? = null

            tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                    runCatching {
                        val cm = ctx.getSystemService(CameraManager::class.java)
                        val camId = cm.cameraIdList.firstOrNull { id ->
                            cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) ==
                                CameraCharacteristics.LENS_FACING_BACK
                        } ?: cm.cameraIdList.firstOrNull() ?: return@runCatching

                        val ir = ImageReader.newInstance(640, 480, ImageFormat.YUV_420_888, 2)
                        imageReader = ir
                        var lastScan = 0L
                        ir.setOnImageAvailableListener({ reader ->
                            val img = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                            val now = System.currentTimeMillis()
                            if (!found.get() && now - lastScan > 250L) {
                                lastScan = now
                                val plane = img.planes[0]
                                val buf = plane.buffer
                                val data = ByteArray(buf.remaining())
                                buf.get(data)
                                val decoded = QrHelper.decodeFromYPlane(data, img.width, img.height)
                                if (!decoded.isNullOrBlank() && found.compareAndSet(false, true)) {
                                    tv.post { onDecoded(decoded) }
                                }
                            }
                            img.close()
                        }, handler)

                        cm.openCamera(camId, object : CameraDevice.StateCallback() {
                            override fun onOpened(camera: CameraDevice) {
                                camDevice = camera
                                surface.setDefaultBufferSize(640, 480)
                                val previewSurface = Surface(surface)
                                val targets = listOf(previewSurface, ir.surface)
                                @Suppress("DEPRECATION")
                                camera.createCaptureSession(targets, object : CameraCaptureSession.StateCallback() {
                                    override fun onConfigured(session: CameraCaptureSession) {
                                        val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                            addTarget(previewSurface)
                                            addTarget(ir.surface)
                                            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                                        }
                                        runCatching { session.setRepeatingRequest(req.build(), null, handler) }
                                    }

                                    override fun onConfigureFailed(session: CameraCaptureSession) {}
                                }, handler)
                            }

                            override fun onDisconnected(camera: CameraDevice) {
                                camera.close()
                            }

                            override fun onError(camera: CameraDevice, error: Int) {
                                camera.close()
                            }
                        }, handler)
                    }
                }

                override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}
                override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                    runCatching { camDevice?.close() }
                    runCatching { imageReader?.close() }
                    thread.quitSafely()
                    return true
                }

                override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
            }
            tv
        }
    )

}
