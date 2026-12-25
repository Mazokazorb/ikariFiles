package com.mazokazorb.ikarifiles.ui.screens

import androidx.activity.compose.BackHandler
import android.annotation.SuppressLint
import android.webkit.WebView
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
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
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mazokazorb.ikarifiles.data.AnnotationStore
import com.mazokazorb.ikarifiles.data.DocAnnotation
import com.mazokazorb.ikarifiles.data.HighlightPalette
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.Charset
import androidx.compose.ui.graphics.luminance
import android.webkit.WebSettings
import com.mazokazorb.ikarifiles.util.CharsetDetector

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextEditorScreen(
    path: String,
    isPt: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val file = remember(path) { File(path) }
    val isCodeFile = remember(path) {
        file.extension.lowercase() in setOf(
            "kt", "java", "py", "js", "ts", "tsx", "jsx", "json", "xml", "html", "htm", "css", "sh", "sql", "c", "cpp", "h", "rs", "go", "gradle"
        )
    }
    val isHtml = remember(path) { file.extension.lowercase() in setOf("html", "htm", "svg") }

    var text by remember { mutableStateOf("") }
    val undoStack = remember { mutableStateListOf<String>() }
    val redoStack = remember { mutableStateListOf<String>() }
    var modified by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var syntaxMode by remember { mutableStateOf(isCodeFile) }
    var wordWrap by remember { mutableStateOf(true) }
    var charsetName by remember { mutableStateOf(CharsetDetector.detectCharsetName(file)) }
    var fontSizeSp by remember { mutableFloatStateOf(14f) }
    var showFind by remember { mutableStateOf(false) }
    var showHtmlPreview by remember { mutableStateOf(false) }
    val noteStore = remember { AnnotationStore(context) }
    var docNotes by remember(path) { mutableStateOf(noteStore.getForDocument(path)) }
    var showDocNotes by remember { mutableStateOf(false) }
    var showAddDocNote by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }

    fun loadWithCharset(cs: String) {
        val loaded = runCatching { file.readText(Charset.forName(cs)) }.getOrDefault("")
        text = loaded
        undoStack.clear()
        redoStack.clear()
        modified = false
    }

    LaunchedEffect(path, charsetName) {
        withContext(Dispatchers.IO) { loadWithCharset(charsetName) }
    }

    val isDarkEditor = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val syntaxTransformation = remember(syntaxMode, isDarkEditor) {
        if (syntaxMode) {
            VisualTransformation { input ->
                TransformedText(highlightCode(input.text, isDarkEditor), OffsetMapping.Identity)
            }
        } else {
            VisualTransformation.None
        }
    }

    val tvScrollScope = rememberCoroutineScope()
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()

    BackHandler(enabled = modified) { showDiscardDialog = true }

    Scaffold(
        modifier = Modifier.onPreviewKeyEvent { ev ->
            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (ev.key) {
                Key.PageDown -> {
                    tvScrollScope.launch { vScroll.animateScrollTo((vScroll.value + 640).coerceAtMost(vScroll.maxValue)) }
                    true
                }
                Key.PageUp -> {
                    tvScrollScope.launch { vScroll.animateScrollTo((vScroll.value - 640).coerceAtLeast(0)) }
                    true
                }
                else -> false
            }
        },
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { if (modified) showDiscardDialog = true else onBack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
                title = {
                    Text(
                        "${file.name}${if (modified) " *" else ""}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                },
                actions = {
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), enabled = undoStack.isNotEmpty(), onClick = {
                        redoStack.add(text)
                        text = undoStack.removeAt(undoStack.lastIndex)
                        modified = true
                    }) { Icon(Icons.AutoMirrored.Rounded.Undo, "Undo") }
                    IconButton(enabled = redoStack.isNotEmpty(), onClick = {
                        undoStack.add(text)
                        text = redoStack.removeAt(redoStack.lastIndex)
                        modified = true
                    }) { Icon(Icons.AutoMirrored.Rounded.Redo, "Redo") }
                    if (isHtml || text.trimStart().startsWith("<html", ignoreCase = true) || text.trimStart().startsWith("<!doctype", ignoreCase = true)) {
                        IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { showHtmlPreview = true }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Run HTML", tint = IkariTeal)
                        }
                    }
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = {
                        val contentToSave = text
                        val cs = charsetName
                        tvScrollScope.launch {
                            val res = withContext(Dispatchers.IO) {
                                runCatching { file.writeText(contentToSave, Charset.forName(cs)) }
                            }
                            res.onSuccess {
                                modified = false
                                Toast.makeText(context, if (isPt) "Salvo!" else "Saved!", Toast.LENGTH_SHORT).show()
                            }.onFailure {
                                Toast.makeText(context, it.localizedMessage ?: "Error", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }) {
                        Icon(Icons.Rounded.Save, null, tint = if (modified) IkariTeal else LocalContentColor.current)
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // Compact toolbar strip
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)), selected = syntaxMode, onClick = { syntaxMode = !syntaxMode }, label = { Text("Syntax", fontSize = 11.sp) })
                FilterChip(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)), selected = wordWrap, onClick = { wordWrap = !wordWrap }, label = { Text("Wrap", fontSize = 11.sp) })
                FilterChip(
                    selected = false,
                    onClick = { charsetName = if (charsetName == "UTF-8") "ISO-8859-1" else "UTF-8" },
                    label = { Text(charsetName, fontSize = 11.sp) }
                )
                FilterChip(selected = showFind, onClick = { showFind = !showFind }, label = { Text(if (isPt) "Localizar" else "Find", fontSize = 11.sp) })
                FilterChip(selected = false, onClick = { showHtmlPreview = true }, label = { Text(if (isPt) "Executar HTML" else "Run HTML", fontSize = 11.sp) })
                FilterChip(selected = docNotes.isNotEmpty(), onClick = { showDocNotes = true }, label = { Text("${if (isPt) "Notas" else "Notes"} (${docNotes.size})", fontSize = 11.sp) })
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { fontSizeSp = (fontSizeSp - 2f).coerceAtLeast(10f) }) { Text("A-") }
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { fontSizeSp = (fontSizeSp + 2f).coerceAtMost(26f) }) { Text("A+") }
            }

            if (showFind) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(value = findQuery, onValueChange = { findQuery = it }, label = { Text(if (isPt) "Localizar" else "Find") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = replaceQuery, onValueChange = { replaceQuery = it }, label = { Text(if (isPt) "Substituir" else "Replace") }, singleLine = true, modifier = Modifier.weight(1f))
                    TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                        if (findQuery.isNotEmpty()) {
                            undoStack.add(text)
                            redoStack.clear()
                            text = text.replace(findQuery, replaceQuery)
                            modified = true
                        }
                    }) { Text("All") }
                }
            }

            val lines = remember(text) { text.split('\n').size.coerceAtLeast(1) }
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(vScroll)
                    .then(if (!wordWrap) Modifier.horizontalScroll(hScroll) else Modifier)
                    .padding(8.dp)
            ) {
                Text(
                    (1..lines).joinToString("\n"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                    fontFamily = FontFamily.Monospace,
                    fontSize = fontSizeSp.sp,
                    lineHeight = (fontSizeSp * 1.4f).sp,
                    modifier = Modifier.padding(end = 10.dp)
                )
                BasicTextField(
                    value = text,
                    onValueChange = { next ->
                        if (next != text) {
                            if (undoStack.size > 40) undoStack.removeAt(0)
                            undoStack.add(text)
                            redoStack.clear()
                            text = next
                            modified = true
                        }
                    },
                    visualTransformation = syntaxTransformation,
                    textStyle = TextStyle(
                        color = MaterialTheme.colorScheme.onBackground,
                        fontFamily = FontFamily.Monospace,
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp * 1.4f).sp
                    ),
                    cursorBrush = SolidColor(IkariTeal),
                    modifier = Modifier.weight(1f, fill = wordWrap).fillMaxHeight()
                )
            }
        }
    }


    if (showDocNotes) {
        AlertDialog(
            onDismissRequest = { showDocNotes = false },
            shape = RoundedCornerShape(16.dp),
            title = {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isPt) "Grifos & Notas (${docNotes.size})" else "Notes (${docNotes.size})", fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    Row {
                        if (docNotes.isNotEmpty()) {
                            TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                                val md = noteStore.exportMarkdown(file.name, docNotes, isPt)
                                FormatUtils.copyToClipboard(context, "Notes", md, if (isPt) "Notas copiadas em Markdown!" else "Notes copied as Markdown!")
                            }) { Text("MD") }
                        }
                        FilledTonalButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showAddDocNote = true }) { Text(if (isPt) "+ Nota" else "+ Note") }
                    }
                }
            },
            text = {
                if (docNotes.isEmpty()) {
                    Text(
                        if (isPt) "Nenhuma anotação neste documento ainda." else "No annotations for this document yet.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(docNotes, key = { it.id }) { a ->
                            Card(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)), modifier = Modifier.fillMaxWidth()) {
                                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                                    Box(modifier = Modifier.width(4.dp).height(38.dp).background(Color(a.colorHex)))
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        if (a.quote.isNotBlank()) Text(a.quote, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        if (a.note.isNotBlank()) Text("📝 ${a.note}", fontSize = 12.sp, color = Color(a.colorHex))
                                    }
                                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { docNotes = noteStore.delete(path, a.id) }) {
                                        Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showDocNotes = false }) { Text(if (isPt) "Fechar" else "Close") }
            }
        )
    }

    if (showAddDocNote) {
        var qText by remember { mutableStateOf("") }
        var nText by remember { mutableStateOf("") }
        var cHex by remember { mutableLongStateOf(HighlightPalette.colors.first().second) }
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { showAddDocNote = false },
            title = { Text(if (isPt) "Grifar / Anotar documento" else "Highlight / Annotate") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HighlightPalette.colors.forEach { (_, hex) ->
                            Box(
                                modifier = Modifier.size(26.dp).background(Color(hex), CircleShape)
                                    .border(if (cHex == hex) 2.5.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                    .tvFocusHighlight(CircleShape)
                                    .clickable { cHex = hex }
                            )
                        }
                    }
                    OutlinedTextField(value = qText, onValueChange = { qText = it }, label = { Text(if (isPt) "Trecho (opcional)" else "Quote (optional)") }, modifier = Modifier.fillMaxWidth(), maxLines = 3)
                    OutlinedTextField(value = nText, onValueChange = { nText = it }, label = { Text(if (isPt) "Anotação" else "Note") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                }
            },
            confirmButton = {
                Button(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                    if (qText.isNotBlank() || nText.isNotBlank()) {
                        docNotes = noteStore.add(DocAnnotation(docPath = path, locationIndex = 0, locationLabel = file.name, quote = qText.trim(), note = nText.trim(), colorHex = cHex))
                    }
                    showAddDocNote = false
                }) { Text(if (isPt) "Salvar" else "Save") }
            },
            dismissButton = { TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showAddDocNote = false }) { Text(if (isPt) "Cancelar" else "Cancel") } }
        )
    }

    if (showHtmlPreview) {
        Dialog(
            onDismissRequest = { showHtmlPreview = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        navigationIcon = { IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { showHtmlPreview = false }) { Icon(Icons.Rounded.Close, null) } },
                        title = { Text(if (isPt) "Prévia ao vivo (antes de salvar)" else "Live HTML Preview", fontSize = 15.sp, fontWeight = FontWeight.Bold) }
                    )
                }
            ) { p ->
                AndroidView(
                    modifier = Modifier.fillMaxSize().padding(p),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowContentAccess = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            val baseUrl = file.parentFile?.toURI()?.toString() ?: "file:///"
                            loadDataWithBaseURL(baseUrl, text, "text/html", "UTF-8", null)
                        }
                    }
                )
            }
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(if (isPt) "Alterações não salvas" else "Unsaved changes", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    if (isPt) "Deseja sair sem salvar as alterações em ${file.name}?"
                    else "Leave without saving changes to ${file.name}?"
                )
            },
            confirmButton = {
                Button(
                    modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
                    onClick = {
                        val contentToSave = text
                        val cs = charsetName
                        showDiscardDialog = false
                        tvScrollScope.launch {
                            val res = withContext(Dispatchers.IO) {
                                runCatching { file.writeText(contentToSave, Charset.forName(cs)) }
                            }
                            res.onSuccess {
                                modified = false
                                onBack()
                            }.onFailure {
                                Toast.makeText(context, it.localizedMessage ?: "Error", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                ) { Text(if (isPt) "Salvar e sair" else "Save & exit") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
                        onClick = {
                            showDiscardDialog = false
                            modified = false
                            onBack()
                        }
                    ) { Text(if (isPt) "Descartar" else "Discard", color = MaterialTheme.colorScheme.error) }
                    TextButton(
                        modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
                        onClick = { showDiscardDialog = false }
                    ) { Text(if (isPt) "Cancelar" else "Cancel") }
                }
            }
        )
    }
}

private val CODE_KEYWORDS = Regex(
    "\\b(fun|val|var|class|object|interface|if|else|when|for|while|return|import|package|def|function|const|let|async|await|try|catch|finally|public|private|protected|void|int|String|Boolean|true|false|null|None|SELECT|FROM|WHERE|INSERT|UPDATE|DELETE)\\b"
)
private val CODE_STRINGS = Regex("(\"[^\"\\n]*\"|'[^'\\n]*')")
private val CODE_COMMENTS = Regex("(//[^\\n]*|#[^\\n]*)")
private val CODE_NUMBERS = Regex("\\b\\d+(\\.\\d+)?\\b")

private fun highlightCode(src: String, isDark: Boolean): AnnotatedString = buildAnnotatedString {
    append(src)
    val kwColor = if (isDark) Color(0xFF82AAFF) else Color(0xFF1D4ED8)
    val numColor = if (isDark) Color(0xFFF78C6C) else Color(0xFFC2410C)
    val strColor = if (isDark) Color(0xFFC3E88D) else Color(0xFF15803D)
    val cmtColor = if (isDark) Color(0xFF6A7B85) else Color(0xFF475569)
    CODE_KEYWORDS.findAll(src).forEach {
        addStyle(SpanStyle(color = kwColor, fontWeight = FontWeight.SemiBold), it.range.first, it.range.last + 1)
    }
    CODE_NUMBERS.findAll(src).forEach {
        addStyle(SpanStyle(color = numColor), it.range.first, it.range.last + 1)
    }
    CODE_STRINGS.findAll(src).forEach {
        addStyle(SpanStyle(color = strColor), it.range.first, it.range.last + 1)
    }
    CODE_COMMENTS.findAll(src).forEach {
        addStyle(SpanStyle(color = cmtColor), it.range.first, it.range.last + 1)
    }
}

