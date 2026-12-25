package com.mazokazorb.ikarifiles.ui.screens

import android.text.Html
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.data.AnnotationStore
import com.mazokazorb.ikarifiles.data.DocAnnotation
import com.mazokazorb.ikarifiles.data.HighlightPalette
import com.mazokazorb.ikarifiles.data.PrefsStore
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile
import com.mazokazorb.ikarifiles.ui.theme.LocalIsTv
import androidx.compose.ui.text.style.TextAlign

private data class EpubChapter(
    val index: Int,
    val title: String,
    val paragraphs: List<String>
)

private data class EpubBook(
    val title: String,
    val author: String,
    val chapters: List<EpubChapter>
)

private enum class ReaderTheme(val bg: Long, val fg: Long, val muted: Long, val labelPt: String, val labelEn: String) {
    DARK(0xFF101318, 0xFFEAECEF, 0xFF8B949E, "Escuro", "Dark"),
    SEPIA(0xFFF4ECD8, 0xFF3E3022, 0xFF7B6A55, "Sépia", "Sepia"),
    LIGHT(0xFFFFFFFF, 0xFF1A1D21, 0xFF656D76, "Claro", "Light")
}

private fun parseEpub(file: File): EpubBook {
    ZipFile(file).use { zip ->
        fun readEntry(entryPath: String): String? {
            val normalized = entryPath.removePrefix("/").replace("\\", "/")
            val entry = zip.getEntry(normalized)
                ?: zip.entries().asSequence().firstOrNull { it.name.equals(normalized, ignoreCase = true) }
                ?: return null
            return zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
        }

        val containerXml = readEntry("META-INF/container.xml") ?: ""
        val opfPath = Regex("full-path=\"([^\"]+)\"").find(containerXml)?.groupValues?.get(1)
            ?: zip.entries().asSequence().firstOrNull { it.name.endsWith(".opf", ignoreCase = true) }?.name
            ?: return EpubBook(file.nameWithoutExtension, "", emptyList())

        val opfDir = opfPath.substringBeforeLast("/", "").let { if (it.isBlank()) "" else "$it/" }
        val opf = readEntry(opfPath) ?: ""

        val title = Regex("<dc:title[^>]*>(.*?)</dc:title>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .find(opf)?.groupValues?.get(1)?.let { stripHtml(it) }?.ifBlank { file.nameWithoutExtension }
            ?: file.nameWithoutExtension
        val author = Regex("<dc:creator[^>]*>(.*?)</dc:creator>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .find(opf)?.groupValues?.get(1)?.let { stripHtml(it) } ?: ""

        val manifest = mutableMapOf<String, String>()
        Regex("<item\\s+[^>]*>", RegexOption.IGNORE_CASE).findAll(opf).forEach { m ->
            val tag = m.value
            val id = Regex("id=\"([^\"]+)\"").find(tag)?.groupValues?.get(1) ?: return@forEach
            val href = Regex("href=\"([^\"]+)\"").find(tag)?.groupValues?.get(1) ?: return@forEach
            manifest[id] = java.net.URLDecoder.decode(href, "UTF-8")
        }

        val spineIds = Regex("<itemref\\s+[^>]*idref=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
            .findAll(opf).map { it.groupValues[1] }.toList()

        val htmlPaths = if (spineIds.isNotEmpty()) {
            spineIds.mapNotNull { id ->
                manifest[id]?.let { rawHref ->
                    val clean = rawHref.substringBefore("#")
                    normalizeZipPath(opfDir + clean)
                }
            }
        } else {
            zip.entries().asSequence()
                .map { it.name }
                .filter { it.endsWith(".xhtml", true) || it.endsWith(".html", true) || it.endsWith(".htm", true) }
                .sorted()
                .toList()
        }

        val chapters = htmlPaths.mapIndexedNotNull { idx, entryPath ->
            val raw = readEntry(entryPath) ?: return@mapIndexedNotNull null
            val chTitle = Regex("<h[1-3][^>]*>(.*?)</h[1-3]>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                .find(raw)?.groupValues?.get(1)?.let { stripHtml(it) }?.trim()?.take(80)
                ?.ifBlank { null }
                ?: Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                    .find(raw)?.groupValues?.get(1)?.let { stripHtml(it) }?.trim()?.take(80)?.ifBlank { null }
                ?: "Capítulo ${idx + 1}"

            val body = Regex("<body[^>]*>(.*?)</body>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                .find(raw)?.groupValues?.get(1) ?: raw
            val cleaned = body
                .replace(Regex("<script[^>]*>.*?</script>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")
                .replace(Regex("<style[^>]*>.*?</style>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")
                .replace(Regex("</(p|div|h[1-6]|li|br|blockquote)>", RegexOption.IGNORE_CASE), "\n\n")
            val text = stripHtml(cleaned)
            val paragraphs = text.split(Regex("\n{2,}"))
                .map { it.replace(Regex("[ \t\r\n]+"), " ").trim() }
                .filter { it.isNotBlank() }
            if (paragraphs.isEmpty()) null else EpubChapter(idx, chTitle, paragraphs)
        }

        return EpubBook(title, author, chapters)
    }
}


private fun normalizeZipPath(raw: String): String {
    val parts = raw.replace("\\", "/").split("/")
    val stack = ArrayDeque<String>()
    for (part in parts) {
        when (part) {
            "", "." -> {}
            ".." -> if (stack.isNotEmpty()) stack.removeLast()
            else -> stack.addLast(part)
        }
    }
    return stack.joinToString("/")
}

private fun stripHtml(s: String): String =
    Html.fromHtml(s, Html.FROM_HTML_MODE_LEGACY).toString()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpubReaderScreen(
    path: String,
    prefs: PrefsStore,
    isPt: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val isTv = LocalIsTv.current
    val file = remember(path) { File(path) }
    val store = remember { AnnotationStore(context) }

    var book by remember { mutableStateOf<EpubBook?>(null) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var chapterIndex by remember { mutableIntStateOf(prefs.getVideoPosition("epub:$path").toInt()) }
    var fontSize by remember { mutableFloatStateOf(18f) }
    var lineHeightMult by remember { mutableFloatStateOf(prefs.epubLineHeight) }
    var marginDp by remember { mutableIntStateOf(prefs.epubMarginDp) }
    var justifyText by remember { mutableStateOf(prefs.epubJustify) }
    var readerTheme by remember { mutableStateOf(ReaderTheme.DARK) }
    var showBookSearch by remember { mutableStateOf(false) }
    var bookSearchQuery by remember { mutableStateOf("") }

    var showChapters by remember { mutableStateOf(false) }
    var showAnnotations by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var draftHighlightQuote by remember { mutableStateOf<String?>(null) }
    var editingAnnotation by remember { mutableStateOf<DocAnnotation?>(null) }
    var annotations by remember(path) { mutableStateOf(store.getForDocument(path)) }

    LaunchedEffect(path) {
        loading = true
        val res = withContext(Dispatchers.IO) { runCatching { parseEpub(file) } }
        loading = false
        res.onSuccess {
            book = it
            if (it.chapters.isNotEmpty()) {
                chapterIndex = chapterIndex.coerceIn(0, it.chapters.lastIndex)
            }
        }.onFailure { errorMsg = it.localizedMessage }
    }

    LaunchedEffect(chapterIndex) {
        if (book != null) prefs.saveVideoPosition("epub:$path", chapterIndex.toLong())
    }

    val currentChapter = book?.chapters?.getOrNull(chapterIndex)
    val chapterHighlights = remember(annotations, chapterIndex) {
        annotations.filter { it.locationIndex == chapterIndex }
    }
    val bgColor = Color(readerTheme.bg)
    val fgColor = Color(readerTheme.fg)
    val mutedColor = Color(readerTheme.muted)

    val epubScrollScope = rememberCoroutineScope()
    val epubListState = rememberLazyListState()
    LaunchedEffect(chapterIndex) {
        epubListState.scrollToItem(0)
    }

    Scaffold(
        modifier = Modifier.onPreviewKeyEvent { ev ->
            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val maxCh = (book?.chapters?.lastIndex ?: 0).coerceAtLeast(0)
            when (ev.key) {
                Key.MediaNext -> {
                    if (chapterIndex < maxCh) { chapterIndex++; true } else false
                }
                Key.MediaPrevious -> {
                    if (chapterIndex > 0) { chapterIndex--; true } else false
                }
                Key.PageDown -> {
                    epubScrollScope.launch {
                        val next = (epubListState.firstVisibleItemIndex + 2)
                        epubListState.animateScrollToItem(next)
                    }
                    true
                }
                Key.PageUp -> {
                    epubScrollScope.launch {
                        val prev = (epubListState.firstVisibleItemIndex - 2).coerceAtLeast(0)
                        epubListState.animateScrollToItem(prev)
                    }
                    true
                }
                else -> false
            }
        },
        containerColor = bgColor,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = bgColor, titleContentColor = fgColor, navigationIconContentColor = fgColor, actionIconContentColor = fgColor),
                navigationIcon = { IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
                title = {
                    Column {
                        Text(book?.title ?: file.nameWithoutExtension, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        val count = book?.chapters?.size ?: 0
                        if (count > 0) {
                            val pct = ((chapterIndex + 1) * 100 / count)
                            Text("${if (isPt) "Cap." else "Ch."} ${chapterIndex + 1}/$count • $pct%", fontSize = 11.sp, color = IkariTeal)
                        }
                    }
                },
                actions = {
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { showBookSearch = true }) {
                        Icon(Icons.Rounded.Search, contentDescription = if (isPt) "Buscar no livro" else "Search in book")
                    }
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { showAnnotations = true }) {
                        BadgedBox(badge = { if (annotations.isNotEmpty()) Badge { Text("${annotations.size}") } }) {
                            Icon(Icons.Rounded.EditNote, contentDescription = if (isPt) "Anotações" else "Notes")
                        }
                    }
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { showSettings = true }) {
                        Icon(Icons.Rounded.TextFields, contentDescription = "Fonte & Tema")
                    }
                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { showChapters = true }) {
                        Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = if (isPt) "Capítulos" else "Chapters")
                    }
                }
            )
        },
        bottomBar = {
            val count = book?.chapters?.size ?: 0
            if (count > 0) {
                Surface(color = bgColor, tonalElevation = 2.dp) {
                    Column {
                        LinearProgressIndicator(
                            progress = { (chapterIndex + 1).toFloat() / count.toFloat() },
                            modifier = Modifier.fillMaxWidth().height(3.dp),
                            color = IkariTeal
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), enabled = chapterIndex > 0, onClick = { chapterIndex-- }) {
                                Icon(Icons.Rounded.ChevronLeft, null, tint = if (chapterIndex > 0) IkariTeal else mutedColor)
                                Text(if (isPt) "Anterior" else "Prev", color = if (chapterIndex > 0) IkariTeal else mutedColor)
                            }
                            Text(
                                currentChapter?.title ?: "",
                                fontSize = 12.sp,
                                color = mutedColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                            )
                            TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), enabled = chapterIndex < count - 1, onClick = { chapterIndex++ }) {
                                Text(if (isPt) "Próximo" else "Next", color = if (chapterIndex < count - 1) IkariTeal else mutedColor)
                                Icon(Icons.Rounded.ChevronRight, null, tint = if (chapterIndex < count - 1) IkariTeal else mutedColor)
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding).background(bgColor)) {
            when {
                loading -> CircularProgressIndicator(color = IkariTeal, modifier = Modifier.align(Alignment.Center))
                errorMsg != null -> Text(errorMsg.orEmpty(), color = MaterialTheme.colorScheme.error, modifier = Modifier.align(Alignment.Center).padding(24.dp))
                currentChapter == null -> Text(
                    if (isPt) "Não foi possível extrair capítulos deste EPUB." else "Could not extract chapters from this EPUB.",
                    color = mutedColor,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp)
                )
                else -> {
                    val contentList: @Composable () -> Unit = {
                        LazyColumn(
                            state = epubListState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = marginDp.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            item {
                                Text(
                                    currentChapter.title,
                                    color = IkariTeal,
                                    fontSize = (fontSize + 4).sp,
                                    fontWeight = FontWeight.Bold,
                                    lineHeight = (fontSize + 10).sp
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    if (isPt) "Toque em um parágrafo para grifar ou anotar" else "Tap any paragraph to highlight or add a note",
                                    fontSize = 11.sp,
                                    color = mutedColor
                                )
                            }
                            itemsIndexed(currentChapter.paragraphs) { _, para ->
                                val matched = chapterHighlights.firstOrNull { h ->
                                    h.quote.isNotBlank() && para.contains(h.quote.take(36), ignoreCase = true)
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (matched != null) Color(matched.colorHex).copy(alpha = 0.24f) else Color.Transparent)
                                        .tvFocusHighlight(RoundedCornerShape(12.dp), focusScale = 1.02f)
                                        .clickable { draftHighlightQuote = para.take(240) }
                                        .padding(horizontal = if (matched != null) 10.dp else 0.dp, vertical = if (matched != null) 6.dp else 2.dp)
                                ) {
                                    Column {
                                        Text(
                                            para,
                                            color = fgColor,
                                            fontSize = fontSize.sp,
                                            lineHeight = (fontSize * lineHeightMult).sp,
                                            textAlign = if (justifyText) TextAlign.Justify else TextAlign.Start,
                                            fontFamily = FontFamily.Serif
                                        )
                                        if (matched != null && matched.note.isNotBlank()) {
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                "📝 ${matched.note}",
                                                fontSize = 12.sp,
                                                color = Color(matched.colorHex),
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (isTv) contentList() else SelectionContainer { contentList() }
                }
            }
        }
    }

    // Highlight / Annotation dialog for tapped paragraph
    draftHighlightQuote?.let { quote ->
        var noteText by remember { mutableStateOf("") }
        var selectedColor by remember { mutableLongStateOf(HighlightPalette.colors.first().second) }
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { draftHighlightQuote = null },
            title = { Text(if (isPt) "Grifar e Anotar" else "Highlight & Note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(shape = RoundedCornerShape(12.dp), color = Color(selectedColor).copy(alpha = 0.22f)) {
                        Text(quote.take(160), fontSize = 12.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(10.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        HighlightPalette.colors.forEach { (_, hex) ->
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .border(if (selectedColor == hex) 2.5.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                    .tvFocusHighlight(CircleShape)
                                    .clickable { selectedColor = hex }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text(if (isPt) "Anotação (opcional)" else "Note (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2
                    )
                    TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                        FormatUtils.copyToClipboard(context, "EPUB", quote, if (isPt) "Trecho copiado!" else "Excerpt copied!")
                    }) {
                        Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isPt) "Copiar trecho" else "Copy excerpt")
                    }
                }
            },
            confirmButton = {
                Button(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                    val label = currentChapter?.title ?: "Cap. ${chapterIndex + 1}"
                    annotations = store.add(
                        DocAnnotation(
                            docPath = path,
                            locationIndex = chapterIndex,
                            locationLabel = label,
                            quote = quote,
                            note = noteText.trim(),
                            colorHex = selectedColor
                        )
                    )
                    draftHighlightQuote = null
                    Toast.makeText(context, if (isPt) "Grifo salvo!" else "Highlight saved!", Toast.LENGTH_SHORT).show()
                }) { Text(if (isPt) "Salvar" else "Save") }
            },
            dismissButton = { TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { draftHighlightQuote = null }) { Text(if (isPt) "Cancelar" else "Cancel") } }
        )
    }

    // In-book Search Dialog (#26)
    if (showBookSearch && book != null) {
        val hits = remember(book, bookSearchQuery) {
            val q = bookSearchQuery.trim()
            if (q.length < 2) emptyList()
            else book?.chapters.orEmpty().flatMap { ch ->
                ch.paragraphs.mapIndexedNotNull { pIdx, p ->
                    if (p.contains(q, ignoreCase = true)) Triple(ch.index, ch.title, pIdx to p) else null
                }
            }.take(40)
        }
        AlertDialog(
            onDismissRequest = { showBookSearch = false },
            shape = RoundedCornerShape(16.dp),
            title = { Text(if (isPt) "Buscar no livro" else "Search in book", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = bookSearchQuery,
                        onValueChange = { bookSearchQuery = it },
                        placeholder = { Text(if (isPt) "Digite 2+ letras..." else "Type 2+ chars...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (hits.isEmpty() && bookSearchQuery.trim().length >= 2) {
                        Text(if (isPt) "Nenhum resultado." else "No matches.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
                            items(hits, key = { "${it.first}_${it.third.first}" }) { (chIdx, chTitle, pPair) ->
                                ListItem(
                                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).tvFocusHighlight(RoundedCornerShape(12.dp)).clickable {
                                        chapterIndex = chIdx
                                        showBookSearch = false
                                        epubScrollScope.launch { epubListState.animateScrollToItem((pPair.first + 1).coerceAtLeast(0)) }
                                    },
                                    headlineContent = { Text(chTitle, fontWeight = FontWeight.Bold, color = IkariTeal, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    supportingContent = { Text(pPair.second.take(120), maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 12.sp) }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showBookSearch = false }) { Text(if (isPt) "Fechar" else "Close") }
            }
        )
    }

    // Chapters Dialog
    if (showChapters && book != null) {
        val chaptersList = book?.chapters.orEmpty()
        AlertDialog(
            onDismissRequest = { showChapters = false },
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    if (isPt) "Capítulos (${chaptersList.size})" else "Chapters (${chaptersList.size})",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                    items(chaptersList, key = { it.index }) { ch ->
                        val active = ch.index == chapterIndex
                        ListItem(
                            modifier = Modifier.clip(RoundedCornerShape(12.dp)).tvFocusHighlight(RoundedCornerShape(12.dp)).clickable {
                                chapterIndex = ch.index
                                showChapters = false
                            },
                            headlineContent = { Text(ch.title, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal, color = if (active) IkariTeal else MaterialTheme.colorScheme.onSurface) },
                            leadingContent = { Text("${ch.index + 1}", fontWeight = FontWeight.Bold, color = if (active) IkariTeal else MaterialTheme.colorScheme.onSurfaceVariant) },
                            trailingContent = { if (active) Icon(Icons.Rounded.Check, null, tint = IkariTeal) }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showChapters = false }) { Text(if (isPt) "Fechar" else "Close") }
            }
        )
    }

    // Theme & Font Settings Dialog
    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            shape = RoundedCornerShape(16.dp),
            title = { Text(if (isPt) "Aparência da Leitura" else "Reading Appearance", fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReaderTheme.entries.forEach { t ->
                            FilterChip(
                                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
                                selected = readerTheme == t,
                                onClick = { readerTheme = t },
                                label = { Text(if (isPt) t.labelPt else t.labelEn) }
                            )
                        }
                    }
                    Text("${if (isPt) "Tamanho da fonte" else "Font size"}: ${fontSize.toInt()}sp", fontSize = 13.sp)
                    Slider(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp), focusScale = 1.03f), value = fontSize, onValueChange = { fontSize = it }, valueRange = 13f..28f)
                    Text("${if (isPt) "Espaçamento de linha" else "Line spacing"}: ${"%.2f".format(lineHeightMult)}x", fontSize = 13.sp)
                    Slider(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp), focusScale = 1.03f), value = lineHeightMult, onValueChange = { lineHeightMult = it; prefs.epubLineHeight = it }, valueRange = 1.3f..2.0f)
                    Text("${if (isPt) "Margem horizontal" else "Side margin"}: ${marginDp}dp", fontSize = 13.sp)
                    Slider(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp), focusScale = 1.03f), value = marginDp.toFloat(), onValueChange = { val m = it.toInt(); marginDp = m; prefs.epubMarginDp = m }, valueRange = 12f..44f)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)), selected = !justifyText, onClick = { justifyText = false; prefs.epubJustify = false }, label = { Text(if (isPt) "Esquerda" else "Left") })
                        FilterChip(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)), selected = justifyText, onClick = { justifyText = true; prefs.epubJustify = true }, label = { Text(if (isPt) "Justificado" else "Justified") })
                    }
                }
            },
            confirmButton = {
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showSettings = false }) { Text(if (isPt) "Fechar" else "Close") }
            }
        )
    }

    // Annotations list Dialog
    if (showAnnotations) {
        AlertDialog(
            onDismissRequest = { showAnnotations = false },
            shape = RoundedCornerShape(16.dp),
            title = {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isPt) "Grifos & Anotações (${annotations.size})" else "Highlights & Notes (${annotations.size})", fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    if (annotations.isNotEmpty()) {
                        TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                            val md = store.exportMarkdown(book?.title ?: file.nameWithoutExtension, annotations, isPt)
                            FormatUtils.copyToClipboard(context, "Annotations", md, if (isPt) "Anotações copiadas em Markdown!" else "Notes copied as Markdown!")
                        }) { Text(if (isPt) "Exportar MD" else "Export MD") }
                    }
                }
            },
            text = {
                if (annotations.isEmpty()) {
                    Text(
                        if (isPt) "Nenhum grifo ainda. Toque em qualquer parágrafo do livro para grifar e anotar."
                        else "No highlights yet. Tap any paragraph in the book to highlight and note.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(annotations, key = { it.id }) { a ->
                            Card(
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().tvFocusHighlight(RoundedCornerShape(12.dp)).clickable {
                                    chapterIndex = a.locationIndex.coerceIn(0, (book?.chapters?.lastIndex ?: 0).coerceAtLeast(0))
                                    showAnnotations = false
                                }
                            ) {
                                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                                    Box(modifier = Modifier.width(4.dp).height(44.dp).clip(RoundedCornerShape(2.dp)).background(Color(a.colorHex)))
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(a.locationLabel, fontSize = 11.sp, color = IkariTeal, fontWeight = FontWeight.Bold)
                                        if (a.quote.isNotBlank()) Text(a.quote, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        if (a.note.isNotBlank()) Text("📝 ${a.note}", fontSize = 12.sp, color = Color(a.colorHex))
                                    }
                                    IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { editingAnnotation = a }) {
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
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showAnnotations = false }) { Text(if (isPt) "Fechar" else "Close") }
            }
        )
    }

    editingAnnotation?.let { target ->
        var qText by remember(target.id) { mutableStateOf(target.quote) }
        var nText by remember(target.id) { mutableStateOf(target.note) }
        var cHex by remember(target.id) { mutableLongStateOf(target.colorHex) }
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { editingAnnotation = null },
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
                    editingAnnotation = null
                }) { Text(if (isPt) "Salvar" else "Save") }
            },
            dismissButton = { TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { editingAnnotation = null }) { Text(if (isPt) "Cancelar" else "Cancel") } }
        )
    }
}