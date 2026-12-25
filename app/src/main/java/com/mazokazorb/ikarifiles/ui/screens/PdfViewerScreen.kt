package com.mazokazorb.ikarifiles.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.Environment
import java.io.FileOutputStream
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.data.AnnotationStore
import com.mazokazorb.ikarifiles.data.DocAnnotation
import com.mazokazorb.ikarifiles.data.HighlightPalette
import com.mazokazorb.ikarifiles.data.SavedStroke
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.util.FormatUtils
import com.mazokazorb.ikarifiles.util.PdfTextExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// === NATIVE PDF VIEWER PRO (Zoom, Copy Text, Highlighter & Notes) ===
private data class HighlightStroke(val colorHex: Long, val points: List<Offset>)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerScreen(
    path: String,
    isPt: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val file = remember(path) { File(path) }
    val store = remember { AnnotationStore(context) }

    var pageCount by remember { mutableIntStateOf(0) }
    var pageIndex by remember { mutableIntStateOf(0) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var renderer by remember { mutableStateOf<PdfRenderer?>(null) }
    var pfd by remember { mutableStateOf<ParcelFileDescriptor?>(null) }

    // Zoom & pan
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    // Text copy
    var showTextDialog by remember { mutableStateOf(false) }
    var extractedText by remember { mutableStateOf("") }
    var extractingText by remember { mutableStateOf(false) }

    // Highlighter & annotations
    var highlightMode by remember { mutableStateOf(false) }
    var activeColorHex by remember { mutableLongStateOf(HighlightPalette.colors.first().second) }
    val pageStrokes = remember { mutableStateMapOf<Int, MutableList<HighlightStroke>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var annotations by remember(path) { mutableStateOf(store.getForDocument(path)) }
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    var draftQuoteForNote by remember { mutableStateOf("") }
    var editingPdfNote by remember { mutableStateOf<DocAnnotation?>(null) }
    var showAddNote by remember { mutableStateOf(false) }
    var showAnnotationsSheet by remember { mutableStateOf(false) }
    var showJumpDialog by remember { mutableStateOf(false) }

    DisposableEffect(path) {
        runCatching {
            val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            pfd = fd
            val r = PdfRenderer(fd)
            renderer = r
            pageCount = r.pageCount
        }.onFailure { errorMsg = it.localizedMessage }
        onDispose {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
        }
    }

    LaunchedEffect(renderer, pageIndex) {
        val r = renderer ?: return@LaunchedEffect
        if (pageCount <= 0) return@LaunchedEffect
        scale = 1f; offsetX = 0f; offsetY = 0f
        val saved = withContext(Dispatchers.IO) { store.getPdfStrokes(path, pageIndex) }
        if (saved.isNotEmpty() && !pageStrokes.containsKey(pageIndex)) {
            pageStrokes[pageIndex] = saved.map { st -> HighlightStroke(st.colorHex, st.points.map { (nx, ny) -> Offset(nx * canvasSize.width.coerceAtLeast(1), ny * canvasSize.height.coerceAtLeast(1)) }) }.toMutableList()
        }
        pageBitmap = withContext(Dispatchers.IO) {
            runCatching {
                val p = r.openPage(pageIndex.coerceIn(0, pageCount - 1))
                val bmp = Bitmap.createBitmap((p.width * 2).coerceAtMost(1800), (p.height * 2).coerceAtMost(2400), Bitmap.Config.ARGB_8888)
                bmp.eraseColor(android.graphics.Color.WHITE)
                p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                p.close()
                bmp
            }.getOrNull()
        }
    }

    fun openTextExtractor(fullDoc: Boolean) {
        showTextDialog = true
        extractingText = true
        scope.launch {
            extractedText = withContext(Dispatchers.IO) {
                if (fullDoc) PdfTextExtractor.extractAllPages(file).joinToString("\n\n---\n\n")
                else PdfTextExtractor.extractPageApprox(file, pageIndex, pageCount.coerceAtLeast(1))
            }
            extractingText = false
        }
    }

    val currentPageNotes = remember(annotations, pageIndex) {
        annotations.filter { it.locationIndex == pageIndex }
    }
    val pdfPrefs = remember { com.mazokazorb.ikarifiles.data.PrefsStore(context) }
    var pdfBookmarks by remember(path) { mutableStateOf(pdfPrefs.getPdfBookmarks(path)) }
    var showBookmarksDialog by remember { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.onPreviewKeyEvent { ev ->
            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (ev.key) {
                Key.PageDown, Key.MediaNext -> {
                    if (pageIndex < pageCount - 1) { pageIndex++; true } else false
                }
                Key.PageUp, Key.MediaPrevious -> {
                    if (pageIndex > 0) { pageIndex--; true } else false
                }
                else -> false
            }
        },
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
                title = {
                    Column(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp), focusScale = 1.03f).clickable { if (pageCount > 1) showJumpDialog = true }) {
                        Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        if (pageCount > 0) {
                            Text(
                                "${if (isPt) "Página" else "Page"} ${pageIndex + 1}/$pageCount" +
                                    (if (currentPageNotes.isNotEmpty()) " • ${currentPageNotes.size} nota(s)" else "") +
                                    (if (pdfBookmarks.isNotEmpty()) " • ${pdfBookmarks.size} ★" else ""),
                                fontSize = 11.sp,
                                color = IkariTeal
                            )
                        }
                    }
                },
                actions = {
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = {
                        pdfBookmarks = pdfPrefs.togglePdfBookmark(path, pageIndex)
                        Toast.makeText(
                            context,
                            if (pageIndex in pdfBookmarks) (if (isPt) "Página ${pageIndex + 1} marcada" else "Page ${pageIndex + 1} bookmarked")
                            else (if (isPt) "Marcação removida" else "Bookmark removed"),
                            Toast.LENGTH_SHORT
                        ).show()
                    }) {
                        Icon(
                            if (pageIndex in pdfBookmarks) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            contentDescription = if (isPt) "Marcar página" else "Bookmark page",
                            tint = if (pageIndex in pdfBookmarks) IkariTeal else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { openTextExtractor(false) }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = if (isPt) "Copiar texto" else "Copy text")
                    }
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { highlightMode = !highlightMode }) {
                        Icon(
                            Icons.Rounded.Draw,
                            contentDescription = if (isPt) "Marca-texto" else "Highlighter",
                            tint = if (highlightMode) Color(activeColorHex) else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { showAddNote = true }) {
                        Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = if (isPt) "Anotar" else "Add note")
                    }
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = {
                        val r = renderer ?: return@IconButton
                        scope.launch {
                            val outRes = withContext(Dispatchers.IO) {
                                runCatching {
                                    val doc = PdfDocument()
                                    for (i in 0 until r.pageCount) {
                                        val pg = r.openPage(i)
                                        val w = pg.width
                                        val h = pg.height
                                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                        bmp.eraseColor(android.graphics.Color.WHITE)
                                        pg.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                        pg.close()
                                        val saved = store.getPdfStrokes(path, i)
                                        val c = AndroidCanvas(bmp)
                                        saved.forEach { st ->
                                            if (st.points.size > 1) {
                                                val pt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                                    color = st.colorHex.toInt()
                                                    alpha = 98
                                                    style = Paint.Style.STROKE
                                                    strokeWidth = (w * 0.025f).coerceAtLeast(10f)
                                                    strokeCap = Paint.Cap.ROUND
                                                    strokeJoin = Paint.Join.ROUND
                                                }
                                                val pDraw = AndroidPath()
                                                pDraw.moveTo(st.points.first().first * w, st.points.first().second * h)
                                                st.points.drop(1).forEach { (nx, ny) -> pDraw.lineTo(nx * w, ny * h) }
                                                c.drawPath(pDraw, pt)
                                            }
                                        }
                                        val pageInfo = PdfDocument.PageInfo.Builder(w, h, i + 1).create()
                                        val pdfPage = doc.startPage(pageInfo)
                                        pdfPage.canvas.drawBitmap(bmp, 0f, 0f, null)
                                        doc.finishPage(pdfPage)
                                        bmp.recycle()
                                    }
                                    val outDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "IkariFiles").apply { mkdirs() }
                                    val outFile = File(outDir, "${file.nameWithoutExtension}-grifado.pdf")
                                    FileOutputStream(outFile).use { doc.writeTo(it) }
                                    doc.close()
                                    outFile.absolutePath
                                }
                            }
                            outRes.onSuccess {
                                Toast.makeText(context, if (isPt) "Salvo em: $it" else "Saved: $it", Toast.LENGTH_LONG).show()
                            }.onFailure {
                                Toast.makeText(context, it.localizedMessage ?: "Error", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }) {
                        Icon(Icons.Rounded.SaveAs, contentDescription = if (isPt) "Exportar PDF grifado" else "Export annotated PDF")
                    }
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { showAnnotationsSheet = true }) {
                        BadgedBox(badge = { if (annotations.isNotEmpty()) Badge { Text("${annotations.size}") } }) {
                            Icon(Icons.Rounded.EditNote, contentDescription = if (isPt) "Anotações" else "Notes")
                        }
                    }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                    if (highlightMode) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(if (isPt) "Marca-texto:" else "Highlighter:", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            HighlightPalette.colors.forEach { (_, hex) ->
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(Color(hex))
                                        .border(if (activeColorHex == hex) 2.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                        .clickable { activeColorHex = hex }
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { pageStrokes.remove(pageIndex); store.savePdfStrokes(path, pageIndex, emptyList()) }) {
                                Text(if (isPt) "Limpar" else "Clear", fontSize = 12.sp)
                            }
                        }
                    }
                    if (pageCount > 1) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalButton(enabled = pageIndex > 0, onClick = { pageIndex-- }) {
                                Icon(Icons.Rounded.ChevronLeft, null)
                                Text(if (isPt) "Anterior" else "Prev")
                            }
                            TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showJumpDialog = true }) {
                                Text("${pageIndex + 1} / $pageCount", fontWeight = FontWeight.Bold)
                            }
                            FilledTonalButton(enabled = pageIndex < pageCount - 1, onClick = { pageIndex++ }) {
                                Text(if (isPt) "Próxima" else "Next")
                                Icon(Icons.Rounded.ChevronRight, null)
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            when {
                errorMsg != null -> Text(errorMsg.orEmpty(), color = MaterialTheme.colorScheme.error)
                pageBitmap != null -> {
                    val bmpToShow = pageBitmap ?: return@Box
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offsetX,
                                translationY = offsetY
                            )
                            .pointerInput(highlightMode) {
                                if (!highlightMode) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        scale = (scale * zoom).coerceIn(1f, 4f)
                                        if (scale > 1.05f) {
                                            offsetX += pan.x
                                            offsetY += pan.y
                                        } else {
                                            offsetX = 0f; offsetY = 0f
                                        }
                                    }
                                }
                            }
                            .pointerInput(highlightMode, pageIndex, activeColorHex) {
                                if (highlightMode) {
                                    detectDragGestures(
                                        onDragStart = { currentStroke = listOf(it) },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            currentStroke = currentStroke + change.position
                                        },
                                        onDragEnd = {
                                            if (currentStroke.size > 1) {
                                                val list = pageStrokes.getOrPut(pageIndex) { mutableListOf() }
                                                list.add(HighlightStroke(activeColorHex, currentStroke))
                                                val w = canvasSize.width.coerceAtLeast(1).toFloat()
                                                val h = canvasSize.height.coerceAtLeast(1).toFloat()
                                                store.savePdfStrokes(path, pageIndex, list.map { st -> SavedStroke(st.colorHex, st.points.map { pt -> (pt.x / w) to (pt.y / h) }) })
                                            }
                                            currentStroke = emptyList()
                                        }
                                    )
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = bmpToShow.asImageBitmap(),
                            contentDescription = "PDF Page ${pageIndex + 1}",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                        Canvas(modifier = Modifier.fillMaxSize().onSizeChanged { sz ->
                            val firstMeasure = (canvasSize.width <= 1 && sz.width > 1)
                            canvasSize = sz
                            if (firstMeasure) {
                                val saved = store.getPdfStrokes(path, pageIndex)
                                if (saved.isNotEmpty()) {
                                    pageStrokes[pageIndex] = saved.map { st -> HighlightStroke(st.colorHex, st.points.map { (nx, ny) -> Offset(nx * sz.width, ny * sz.height) }) }.toMutableList()
                                }
                            }
                        }) {
                            val strokes = pageStrokes[pageIndex].orEmpty()
                            strokes.forEach { st ->
                                if (st.points.size > 1) {
                                    val pathDraw = Path().apply {
                                        moveTo(st.points.first().x, st.points.first().y)
                                        st.points.drop(1).forEach { lineTo(it.x, it.y) }
                                    }
                                    drawPath(
                                        path = pathDraw,
                                        color = Color(st.colorHex).copy(alpha = 0.38f),
                                        style = Stroke(width = 34f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    )
                                }
                            }
                            if (currentStroke.size > 1) {
                                val live = Path().apply {
                                    moveTo(currentStroke.first().x, currentStroke.first().y)
                                    currentStroke.drop(1).forEach { lineTo(it.x, it.y) }
                                }
                                drawPath(
                                    path = live,
                                    color = Color(activeColorHex).copy(alpha = 0.42f),
                                    style = Stroke(width = 34f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                        }
                    }
                }
                else -> CircularProgressIndicator(color = IkariTeal)
            }
        }
    }

    // Extract / Copy Text Dialog
    if (showTextDialog) {
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { showTextDialog = false },
            title = { Text(if (isPt) "Texto do PDF" else "PDF Text") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { openTextExtractor(false) }) {
                            Text(if (isPt) "Esta página" else "This page", fontSize = 12.sp)
                        }
                        FilledTonalButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { openTextExtractor(true) }) {
                            Text(if (isPt) "PDF inteiro" else "Full PDF", fontSize = 12.sp)
                        }
                    }
                    when {
                        extractingText -> Box(modifier = Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = IkariTeal)
                        }
                        extractedText.isBlank() -> Text(
                            if (isPt) "Nenhum texto selecionável encontrado (este PDF pode ser apenas imagem/digitalizado)."
                            else "No selectable text found (this PDF may be image-only/scanned).",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        else -> SelectionContainer {
                            Text(
                                extractedText,
                                fontSize = 13.sp,
                                modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp).verticalScroll(rememberScrollState())
                            )
                        }
                    }
                }
            },
            confirmButton = {
                if (extractedText.isNotBlank()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                            draftQuoteForNote = extractedText.take(260)
                            showTextDialog = false
                            showAddNote = true
                        }) { Text(if (isPt) "Grifar" else "Highlight") }
                        Button(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                            FormatUtils.copyToClipboard(context, "PDF", extractedText, if (isPt) "Texto copiado!" else "Text copied!")
                        }) { Text(if (isPt) "Copiar tudo" else "Copy all") }
                    }
                }
            },
            dismissButton = { TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showTextDialog = false }) { Text(if (isPt) "Fechar" else "Close") } }
        )
    }

    // Add Annotation Dialog
    if (showAddNote) {
        var quote by remember(draftQuoteForNote) { mutableStateOf(draftQuoteForNote) }
        var note by remember { mutableStateOf("") }
        var colorHex by remember { mutableLongStateOf(activeColorHex) }
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { showAddNote = false },
            title = { Text(if (isPt) "Nova anotação — Pág. ${pageIndex + 1}" else "New note — Page ${pageIndex + 1}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HighlightPalette.colors.forEach { (_, hex) ->
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .border(if (colorHex == hex) 2.5.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                    .tvFocusHighlight(CircleShape)
                                    .clickable { colorHex = hex }
                            )
                        }
                    }
                    OutlinedTextField(value = quote, onValueChange = { quote = it }, label = { Text(if (isPt) "Trecho grifado (opcional)" else "Highlighted quote (optional)") }, modifier = Modifier.fillMaxWidth(), maxLines = 3)
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text(if (isPt) "Sua anotação" else "Your note") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                }
            },
            confirmButton = {
                Button(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                    if (quote.isNotBlank() || note.isNotBlank()) {
                        annotations = store.add(
                            DocAnnotation(
                                docPath = path,
                                locationIndex = pageIndex,
                                locationLabel = "${if (isPt) "Página" else "Page"} ${pageIndex + 1}",
                                quote = quote.trim(),
                                note = note.trim(),
                                colorHex = colorHex
                            )
                        )
                        Toast.makeText(context, if (isPt) "Anotação salva!" else "Note saved!", Toast.LENGTH_SHORT).show()
                    }
                    draftQuoteForNote = ""
                    showAddNote = false
                }) { Text(if (isPt) "Salvar" else "Save") }
            },
            dismissButton = { TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showAddNote = false }) { Text(if (isPt) "Cancelar" else "Cancel") } }
        )
    }

    // Annotations List Dialog
    if (showAnnotationsSheet) {
        AlertDialog(
            onDismissRequest = { showAnnotationsSheet = false },
            shape = RoundedCornerShape(16.dp),
            title = {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isPt) "Anotações (${annotations.size})" else "Notes (${annotations.size})", fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    if (annotations.isNotEmpty()) {
                        TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                            val md = store.exportMarkdown(file.nameWithoutExtension, annotations, isPt)
                            FormatUtils.copyToClipboard(context, "PDF Notes", md, if (isPt) "Anotações copiadas em Markdown!" else "Notes copied as Markdown!")
                        }) { Text(if (isPt) "Exportar MD" else "Export MD") }
                    }
                }
            },
            text = {
                if (annotations.isEmpty()) {
                    Text(
                        if (isPt) "Nenhuma anotação ainda. Use o ícone de nota ou o marca-texto na barra superior."
                        else "No notes yet. Use the note icon or highlighter in the top bar.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(annotations, key = { it.id }) { a ->
                            Card(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)), modifier = Modifier.fillMaxWidth().tvFocusHighlight(RoundedCornerShape(12.dp)).clickable {
                                pageIndex = a.locationIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
                                showAnnotationsSheet = false
                            }) {
                                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                                    Box(modifier = Modifier.width(4.dp).height(42.dp).clip(RoundedCornerShape(2.dp)).background(Color(a.colorHex)))
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(a.locationLabel, fontSize = 11.sp, color = IkariTeal, fontWeight = FontWeight.Bold)
                                        if (a.quote.isNotBlank()) Text(a.quote, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        if (a.note.isNotBlank()) Text("📝 ${a.note}", fontSize = 12.sp, color = Color(a.colorHex))
                                    }
                                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { editingPdfNote = a }) {
                                        Icon(Icons.Rounded.Edit, null, tint = IkariTeal, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { annotations = store.delete(path, a.id) }) {
                                        Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showAnnotationsSheet = false }) { Text(if (isPt) "Fechar" else "Close") }
            }
        )
    }

    editingPdfNote?.let { target ->
        var qText by remember(target.id) { mutableStateOf(target.quote) }
        var nText by remember(target.id) { mutableStateOf(target.note) }
        var cHex by remember(target.id) { mutableLongStateOf(target.colorHex) }
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { editingPdfNote = null },
            title = { Text(if (isPt) "Editar anotação" else "Edit note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HighlightPalette.colors.forEach { (_, hex) ->
                            Box(
                                modifier = Modifier.size(28.dp).clip(CircleShape).background(Color(hex))
                                    .border(if (cHex == hex) 2.5.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                    .tvFocusHighlight(CircleShape)
                                    .clickable { cHex = hex }
                            )
                        }
                    }
                    OutlinedTextField(value = qText, onValueChange = { qText = it }, label = { Text(if (isPt) "Trecho" else "Quote") }, modifier = Modifier.fillMaxWidth(), maxLines = 3)
                    OutlinedTextField(value = nText, onValueChange = { nText = it }, label = { Text(if (isPt) "Anotação" else "Note") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                }
            },
            confirmButton = {
                Button(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                    annotations = store.update(path, target.id, qText.trim(), nText.trim(), cHex)
                    editingPdfNote = null
                }) { Text(if (isPt) "Salvar" else "Save") }
            },
            dismissButton = { TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { editingPdfNote = null }) { Text(if (isPt) "Cancelar" else "Cancel") } }
        )
    }

    // Jump to Page Dialog
    if (showJumpDialog) {
        var pageText by remember { mutableStateOf("${pageIndex + 1}") }
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { showJumpDialog = false },
            title = { Text(if (isPt) "Ir para página (1–$pageCount)" else "Go to page (1–$pageCount)") },
            text = {
                OutlinedTextField(value = pageText, onValueChange = { pageText = it.filter(Char::isDigit) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                Button(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                    val target = (pageText.toIntOrNull() ?: 1) - 1
                    pageIndex = target.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
                    showJumpDialog = false
                }) { Text(if (isPt) "Ir" else "Go") }
            },
            dismissButton = { TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showJumpDialog = false }) { Text(if (isPt) "Cancelar" else "Cancel") } }
        )
    }
}

