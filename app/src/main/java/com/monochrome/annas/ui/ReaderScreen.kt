package com.monochrome.annas.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.MotionEvent
import android.graphics.pdf.PdfRenderer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.monochrome.annas.data.LibraryItem
import com.monochrome.annas.data.ReadingPosition
import com.monochrome.annas.data.Reader
import com.monochrome.annas.data.ReaderDocument
import com.monochrome.annas.data.ReaderHighlight
import com.monochrome.annas.data.ReaderPage
import com.monochrome.annas.data.ReaderStyle
import com.monochrome.annas.data.addReaderHighlight
import com.monochrome.annas.data.getReaderBookmarks
import com.monochrome.annas.data.getReaderBrightness
import com.monochrome.annas.data.getReaderHighlights
import com.monochrome.annas.data.getReaderSwipeMode
import com.monochrome.annas.data.getReaderTapZones
import com.monochrome.annas.data.getReaderFontFamily
import com.monochrome.annas.data.getReaderFontSize
import com.monochrome.annas.data.getReaderLineHeight
import com.monochrome.annas.data.getReaderMargin
import com.monochrome.annas.data.getReaderTheme
import com.monochrome.annas.data.getReadingPosition
import com.monochrome.annas.data.getTtsEngine
import com.monochrome.annas.data.setReaderBrightness
import com.monochrome.annas.data.setReaderFontFamily
import com.monochrome.annas.data.setReaderFontSize
import com.monochrome.annas.data.setReaderLineHeight
import com.monochrome.annas.data.setReaderMargin
import com.monochrome.annas.data.setReaderSwipeMode
import com.monochrome.annas.data.setReaderTapZones
import com.monochrome.annas.data.setReaderTheme
import com.monochrome.annas.data.removeReaderHighlight
import com.monochrome.annas.data.setReadingPosition
import com.monochrome.annas.data.toggleReaderBookmark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Colours used by the reader chrome, matching the page theme passed to the WebView. */
private data class ReaderColors(val background: Color, val foreground: Color, val muted: Color, val accent: Color)

private fun readerColors(theme: String): ReaderColors = when (theme) {
    "night" -> ReaderColors(Color(0xFF121212), Color(0xFFD8D4CD), Color(0xFF8E8A82), Color(0xFF9AB8D8))
    "sepia" -> ReaderColors(Color(0xFFF2E8D5), Color(0xFF3B3226), Color(0xFF7C705C), Color(0xFF7A5A2E))
    else -> ReaderColors(Color(0xFFFAF8F4), Color(0xFF1C1A17), Color(0xFF6E6A63), Color(0xFF3F5F8A))
}

@Composable
fun ReaderScreen(item: LibraryItem, vm: AppViewModel, onListen: () -> Unit, onBack: () -> Unit) {
    if (Reader.isPdf(item)) PdfReaderScreen(item, onBack) else EbookReaderScreen(item, vm, onListen, onBack)
}

// ---------------------------------------------------------------- EPUB/TXT

@Composable
private fun EbookReaderScreen(item: LibraryItem, vm: AppViewModel, onListen: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var attempt by remember(item.id) { mutableStateOf(0) }
    var doc by remember(item.id) { mutableStateOf<ReaderDocument?>(null) }
    var loadError by remember(item.id) { mutableStateOf<String?>(null) }
    var chapter by remember(item.id) { mutableStateOf(context.getReadingPosition(item.id).chapter) }
    var fraction by remember(item.id) { mutableStateOf(context.getReadingPosition(item.id).fraction) }
    var page by remember { mutableStateOf<ReaderPage?>(null) }
    var turning by remember { mutableStateOf(true) }
    var fontSize by remember { mutableStateOf(context.getReaderFontSize()) }
    var theme by remember { mutableStateOf(context.getReaderTheme()) }
    var lineHeight by remember { mutableStateOf(context.getReaderLineHeight()) }
    var fontFamily by remember { mutableStateOf(context.getReaderFontFamily()) }
    var margin by remember { mutableStateOf(context.getReaderMargin()) }
    var brightness by remember { mutableStateOf(context.getReaderBrightness()) }
    var readerMarks by remember(item.id) { mutableStateOf(context.getReaderBookmarks(item.id)) }
    var highlights by remember(item.id) { mutableStateOf(context.getReaderHighlights(item.id)) }
    var swipeMode by remember { mutableStateOf(context.getReaderSwipeMode()) }
    var tapZones by remember { mutableStateOf(context.getReaderTapZones()) }
    var pendingSelection by remember { mutableStateOf<String?>(null) }
    var highlightNote by remember { mutableStateOf("") }
    var listenChoice by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val style = ReaderStyle(fontSize, theme, lineHeight, fontFamily, margin)
    var contentsOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }

    // ---- read aloud (live, with the chosen speech engine) ----
    var ttsReady by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    var speakOnLoad by remember { mutableStateOf(false) }
    val tts = remember {
        val init = TextToSpeech.OnInitListener { status -> ttsReady = status == TextToSpeech.SUCCESS }
        val chosen = context.getTtsEngine()
        if (chosen == null) TextToSpeech(context, init) else TextToSpeech(context, init, chosen)
    }
    val latestChapter by rememberUpdatedState(chapter)
    val latestListening by rememberUpdatedState(listening)
    val latestDoc by rememberUpdatedState(doc)

    fun speakChapter(index: Int) {
        val d = latestDoc ?: return
        scope.launch {
            val text = runCatching { d.chapterText(index) }.getOrNull().orEmpty()
            if (text.isBlank()) return@launch
            // Engines cap one utterance; queue the chapter in pieces.
            val pieces = text.chunked(3500)
            pieces.forEachIndexed { n, piece ->
                val mode = if (n == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                val id = if (n == pieces.lastIndex) "chapter-$index-end" else "chapter-$index-$n"
                tts.speak(piece, mode, null, id)
            }
        }
    }

    fun stopReading() {
        listening = false
        runCatching { tts.stop() }
    }

    DisposableEffect(tts) {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                if (utteranceId?.endsWith("-end") != true || !latestListening) return
                val total = latestDoc?.chapters?.size ?: 0
                val next = latestChapter + 1
                if (next < total) {
                    speakOnLoad = true
                    chapter = next
                    fraction = 0f
                } else {
                    listening = false
                }
            }

            @Deprecated("Older engines call the one-argument variant")
            override fun onError(utteranceId: String?) { listening = false }
        })
        onDispose {
            runCatching { tts.stop() }
            runCatching { tts.shutdown() }
        }
    }

    LaunchedEffect(item.id, attempt) {
        loadError = null
        try {
            val opened = Reader.open(context, item)
            doc = opened
            chapter = chapter.coerceIn(0, (opened.chapters.size - 1).coerceAtLeast(0))
        } catch (t: Throwable) {
            loadError = t.message ?: "Could not open this book."
        }
    }

    LaunchedEffect(doc, chapter, style) {
        val d = doc ?: return@LaunchedEffect
        turning = true
        page = runCatching { d.chapterPage(chapter, style) }.getOrNull()
        turning = false
        if (speakOnLoad && listening) {
            speakOnLoad = false
            speakChapter(chapter)
        }
    }

    // Persist the position shortly after scrolling stops.
    LaunchedEffect(chapter, fraction) {
        delay(700)
        context.setReadingPosition(item.id, ReadingPosition(chapter, fraction))
    }

    val colors = readerColors(theme)
    val bridge = remember(item.id) {
        ReaderBridge { f -> fraction = f }
    }
    val chapterCount by rememberUpdatedState(doc?.chapters?.size ?: 0)
    // toEnd: when paging backwards into the previous chapter, land on its end.
    val goChapter by rememberUpdatedState { delta: Int, toEnd: Boolean ->
        stopReading()
        val next = (chapter + delta).coerceIn(0, (chapterCount - 1).coerceAtLeast(0))
        if (next != chapter) {
            chapter = next
            fraction = if (toEnd) 1f else 0f
        }
    }
    val pageModeNow by rememberUpdatedState(swipeMode == "pages")
    val tapZonesNow by rememberUpdatedState(tapZones)
    val webView = remember {
        SwipeWebView(context, { delta, toEnd -> goChapter(delta, toEnd) }, { pageModeNow }, { tapZonesNow }).apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            settings.javaScriptEnabled = true
            settings.allowFileAccess = true
            settings.allowContentAccess = true
            settings.setSupportZoom(false)
            settings.builtInZoomControls = false
            settings.textZoom = 100
            addJavascriptInterface(bridge, "AndroidReader")
        }
    }
    DisposableEffect(webView) {
        onDispose {
            runCatching { webView.stopLoading() }
            runCatching { webView.destroy() }
        }
    }

    LaunchedEffect(page) {
        val p = page ?: return@LaunchedEffect
        val target = fraction
        webView.loadDataWithBaseURL(p.baseUrl, p.html + readerScript(), "text/html", "utf-8", null)
        webView.postDelayed({
            runCatching {
                webView.evaluateJavascript(
                    "window.scrollTo(0,(document.documentElement.scrollHeight-document.documentElement.clientHeight)*$target);",
                    null,
                )
            }
        }, 350)
    }

    val chapters = doc?.chapters.orEmpty()
    val chapterTitle = chapters.getOrNull(chapter)?.title ?: item.title
    val hasAudiobook = item.id in vm.audioLinks
    val bookmarked = chapter in readerMarks

    fun highlightSelection() {
        runCatching {
            webView.evaluateJavascript("window.getSelection().toString()") { raw ->
                val selected = runCatching {
                    org.json.JSONTokener(raw ?: "null").nextValue().toString()
                }.getOrNull().orEmpty()
                if (selected.isBlank() || selected == "null") {
                    Toast.makeText(context, "Long-press to select some text first", Toast.LENGTH_SHORT).show()
                } else {
                    pendingSelection = selected.take(500)
                    highlightNote = ""
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().background(colors.background)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { stopReading(); onBack() }) { Icon(MonoIcons.Back, contentDescription = "Back", tint = colors.foreground) }
            Column(Modifier.weight(1f).clickable { contentsOpen = true }) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, color = colors.foreground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    (if (bookmarked) "★ " else "") + chapterTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ReaderAction("CONTENTS", colors) { contentsOpen = true }
            ReaderAction("Aa", colors) { settingsOpen = true }
            IconButton(onClick = { if (hasAudiobook) { stopReading(); onListen() } else listenChoice = true }) {
                Icon(MonoIcons.Headphones, contentDescription = "Listen", tint = if (listening || hasAudiobook) colors.accent else colors.muted)
            }
            Box {
                IconButton(onClick = { menuOpen = true }) { Icon(MonoIcons.More, contentDescription = "More", tint = colors.muted) }
                androidx.compose.material3.DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    MenuEntry(if (bookmarked) "Remove chapter bookmark" else "Bookmark this chapter") {
                        menuOpen = false
                        readerMarks = context.toggleReaderBookmark(item.id, chapter)
                    }
                    MenuEntry("Highlight selected text") { menuOpen = false; highlightSelection() }
                    MenuEntry(if (listening) "Stop reading aloud" else "Read aloud from here") {
                        menuOpen = false
                        if (listening) stopReading()
                        else if (!ttsReady) Toast.makeText(context, "Text-to-speech is not ready on this phone.", Toast.LENGTH_SHORT).show()
                        else { listening = true; speakChapter(chapter) }
                    }
                    if (!hasAudiobook && !vm.isAudiobookPending(item.id)) {
                        MenuEntry("Make audiobook") { menuOpen = false; vm.audiobookify(listOf(item)) }
                    }
                    val latest = vm.library.value.firstOrNull { it.id == item.id } ?: item
                    MenuEntry(if (latest.read) "Mark as unread" else "Mark as finished") { menuOpen = false; vm.toggleRead(latest) }
                }
            }
        }
        Hairline(color = colors.muted.copy(alpha = 0.25f))

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                loadError != null -> Column(Modifier.padding(24.dp)) {
                    ErrorBanner(loadError!!, onRetry = { doc = null; attempt++ })
                }
                doc == null -> Column(Modifier.padding(24.dp)) {
                    ProgressLine()
                    Spacer(Modifier.height(10.dp))
                    Text("Opening book…", color = colors.muted, style = MaterialTheme.typography.bodySmall)
                }
                else -> AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
            }
            if (brightness < 0.99f) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = (1f - brightness).coerceIn(0f, 0.75f))))
            }
            if (turning && doc != null) ProgressLine(Modifier.align(Alignment.TopCenter))
            if (listening) {
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(colors.background.copy(alpha = 0.96f)).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Reading aloud · chapter ${chapter + 1}", style = MaterialTheme.typography.bodySmall, color = colors.foreground, modifier = Modifier.weight(1f))
                    ReaderAction("STOP", colors, active = true) { stopReading() }
                }
            }
        }

        Hairline(color = colors.muted.copy(alpha = 0.25f))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ReaderAction("‹ PREV", colors, enabled = chapter > 0) { goChapter(-1, false) }
            val lastChapter = (chapters.size - 1).coerceAtLeast(0)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                MonoLabel("Chapter ${chapter + 1} of ${chapters.size.coerceAtLeast(1)}", color = colors.muted)
                if (chapters.size > 1) {
                    Slider(
                        value = chapter.coerceAtMost(lastChapter).toFloat(),
                        onValueChange = { value ->
                            val next = value.roundToInt().coerceIn(0, lastChapter)
                            if (next != chapter) {
                                stopReading()
                                chapter = next
                                fraction = 0f
                            }
                        },
                        valueRange = 0f..lastChapter.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = colors.accent,
                            activeTrackColor = colors.accent,
                            inactiveTrackColor = colors.muted.copy(alpha = 0.4f),
                        ),
                    )
                }
            }
            ReaderAction("NEXT ›", colors, enabled = chapter < chapters.lastIndex) { goChapter(1, false) }
        }
    }

    pendingSelection?.let { selected ->
        AlertDialog(
            onDismissRequest = { pendingSelection = null },
            title = { Text("Save highlight", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column {
                    Text("“$selected”", style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(10.dp))
                    TextField(value = highlightNote, onValueChange = { highlightNote = it }, placeholder = { Text("Add a note (optional)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    context.addReaderHighlight(item.id, ReaderHighlight(chapter, selected, highlightNote.trim()))
                    highlights = context.getReaderHighlights(item.id)
                    pendingSelection = null
                    Toast.makeText(context, "Saved — find it under Contents", Toast.LENGTH_SHORT).show()
                }) { Text("SAVE", style = MaterialTheme.typography.labelLarge) }
            },
            dismissButton = { TextButton(onClick = { pendingSelection = null }) { Text("CANCEL", style = MaterialTheme.typography.labelLarge) } },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    if (listenChoice) {
        val pending = vm.isAudiobookPending(item.id)
        AlertDialog(
            onDismissRequest = { listenChoice = false },
            title = { Text("Listen to this book", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    ChoiceRow(
                        if (listening) "Stop reading aloud" else "Read aloud now",
                        "Starts right away from this chapter. Plays only while the book is open.",
                    ) {
                        listenChoice = false
                        if (listening) stopReading()
                        else if (!ttsReady) Toast.makeText(context, "Text-to-speech is not ready on this phone.", Toast.LENGTH_SHORT).show()
                        else { listening = true; speakChapter(chapter) }
                    }
                    ChoiceRow(
                        if (pending) "Audiobook is being made…" else "Make an audiobook",
                        if (pending) "Progress is shown at the bottom of the Library and Listen tabs."
                        else "Saves the whole book as an audio file you can play anywhere, with the screen off, a sleep timer and speed control.",
                        enabled = !pending,
                    ) {
                        listenChoice = false
                        vm.audiobookify(listOf(item))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { listenChoice = false }) { Text("CLOSE", style = MaterialTheme.typography.labelLarge) } },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    if (contentsOpen) {
        ContentsDialog(
            chapters = chapters.map { it.title },
            current = chapter,
            bookmarks = readerMarks,
            highlights = highlights,
            onGo = { i -> stopReading(); chapter = i; fraction = 0f; contentsOpen = false },
            onRemoveHighlight = { index ->
                context.removeReaderHighlight(item.id, index)
                highlights = context.getReaderHighlights(item.id)
            },
            onRemoveBookmark = { c -> readerMarks = context.toggleReaderBookmark(item.id, c) },
            onDismiss = { contentsOpen = false },
        )
    }

    if (settingsOpen) {
        AlertDialog(
            onDismissRequest = { settingsOpen = false },
            title = { Text("Display", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    MonoLabel("TEXT SIZE")
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GhostButton("A−", { fontSize = (fontSize - 2f).coerceAtLeast(13f); context.setReaderFontSize(fontSize) })
                        Text("${fontSize.toInt()}", style = MaterialTheme.typography.titleMedium)
                        GhostButton("A+", { fontSize = (fontSize + 2f).coerceAtMost(32f); context.setReaderFontSize(fontSize) })
                    }
                    Spacer(Modifier.height(14.dp))
                    MonoLabel("PAGE")
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("paper" to "PAPER", "sepia" to "SEPIA", "night" to "NIGHT").forEach { (key, label) ->
                            FilterChip(label, theme == key) { theme = key; context.setReaderTheme(key) }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    MonoLabel("TYPEFACE")
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip("SERIF", fontFamily == "serif") { fontFamily = "serif"; context.setReaderFontFamily(fontFamily) }
                        FilterChip("SANS", fontFamily == "sans") { fontFamily = "sans"; context.setReaderFontFamily(fontFamily) }
                    }
                    Spacer(Modifier.height(14.dp))
                    MonoLabel("LINE SPACING")
                    Slider(value = lineHeight, onValueChange = { lineHeight = it.coerceIn(1.2f, 2.2f); context.setReaderLineHeight(lineHeight) }, valueRange = 1.2f..2.2f)
                    MonoLabel("MARGINS")
                    Slider(value = margin.toFloat(), onValueChange = { margin = it.roundToInt().coerceIn(0, 36); context.setReaderMargin(margin) }, valueRange = 0f..36f)
                    MonoLabel("BRIGHTNESS")
                    Slider(value = brightness, onValueChange = { brightness = it.coerceIn(0.25f, 1f); context.setReaderBrightness(brightness) }, valueRange = 0.25f..1f)
                    Spacer(Modifier.height(8.dp))
                    MonoLabel("SWIPING LEFT / RIGHT")
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip("TURNS PAGES", swipeMode == "pages") { swipeMode = "pages"; context.setReaderSwipeMode(swipeMode) }
                        FilterChip("CHANGES CHAPTER", swipeMode == "chapters") { swipeMode = "chapters"; context.setReaderSwipeMode(swipeMode) }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Tap page edges to turn", style = MaterialTheme.typography.bodyMedium)
                            Text("Tap the left or right third of the page.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        androidx.compose.material3.Switch(checked = tapZones, onCheckedChange = { tapZones = it; context.setReaderTapZones(it) })
                    }
                }
            },
            confirmButton = { TextButton(onClick = { settingsOpen = false }) { Text("DONE", style = MaterialTheme.typography.labelLarge) } },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }
}

@Composable
private fun ChoiceRow(title: String, detail: String, enabled: Boolean = true, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, androidx.compose.foundation.shape.RoundedCornerShape(2.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Chapters, chapter bookmarks and highlights in one place. */
@Composable
private fun ContentsDialog(
    chapters: List<String>,
    current: Int,
    bookmarks: Set<Int>,
    highlights: List<ReaderHighlight>,
    onGo: (Int) -> Unit,
    onRemoveHighlight: (Int) -> Unit,
    onRemoveBookmark: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var tab by remember { mutableStateOf(0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(Modifier.fillMaxWidth()) {
                TabLabel("CHAPTERS", tab == 0, Modifier.weight(1f)) { tab = 0 }
                TabLabel("BOOKMARKS (${bookmarks.size})", tab == 1, Modifier.weight(1.3f)) { tab = 1 }
                TabLabel("NOTES (${highlights.size})", tab == 2, Modifier.weight(1f)) { tab = 2 }
            }
        },
        text = {
            val listState = rememberLazyListState(initialFirstVisibleItemIndex = if (tab == 0) (current - 3).coerceAtLeast(0) else 0)
            LazyColumn(Modifier.height(420.dp), state = listState) {
                when (tab) {
                    0 -> itemsIndexed(chapters) { i, title ->
                        ContentsRow(
                            title = (if (i in bookmarks) "★ " else "") + title,
                            detail = null,
                            selected = i == current,
                            onClick = { onGo(i) },
                        )
                    }
                    1 -> {
                        val marks = bookmarks.sorted()
                        if (marks.isEmpty()) item { EmptyNote("No bookmarks yet. Use ⋮ › Bookmark this chapter while reading.") }
                        itemsIndexed(marks) { _, c ->
                            ContentsRow(
                                title = chapters.getOrNull(c) ?: "Chapter ${c + 1}",
                                detail = "Chapter ${c + 1}",
                                selected = c == current,
                                onClick = { onGo(c) },
                                onRemove = { onRemoveBookmark(c) },
                            )
                        }
                    }
                    else -> {
                        if (highlights.isEmpty()) item { EmptyNote("No highlights yet. Long-press to select text, then ⋮ › Highlight selected text.") }
                        itemsIndexed(highlights) { index, h ->
                            ContentsRow(
                                title = "“${h.text.take(140)}”",
                                detail = listOfNotNull("Chapter ${h.chapter + 1}", h.note.takeIf { it.isNotBlank() }).joinToString(" · "),
                                selected = false,
                                onClick = { onGo(h.chapter) },
                                onRemove = { onRemoveHighlight(index) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("CLOSE", style = MaterialTheme.typography.labelLarge) } },
        containerColor = MaterialTheme.colorScheme.surface,
    )
}

@Composable
private fun ContentsRow(title: String, detail: String?, selected: Boolean, onClick: () -> Unit, onRemove: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().clickable { onClick() }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail != null) MonoLabel(detail)
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove) {
                Icon(MonoIcons.Close, contentDescription = "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
            }
        }
    }
    Hairline()
}

@Composable
private fun EmptyNote(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
}

@Composable
private fun ReaderAction(
    label: String,
    colors: ReaderColors,
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(Modifier.clickable(enabled = enabled) { onClick() }.padding(horizontal = 9.dp, vertical = 6.dp)) {
        val tint = when {
            !enabled -> colors.muted.copy(alpha = 0.4f)
            active -> colors.accent
            else -> colors.muted
        }
        MonoLabel(label, color = tint)
    }
}

/** Receives scroll progress from the page so reading position survives closing the app. */
private class ReaderBridge(private val onFraction: (Float) -> Unit) {
    @JavascriptInterface
    fun onScroll(fraction: Float) {
        if (fraction.isFinite()) onFraction(fraction.coerceIn(0f, 1f))
    }
}

/**
 * WebView that turns on a horizontal swipe (and optional edge taps) while
 * leaving vertical scrolling alone. In page mode a turn scrolls one screen;
 * at the end of a chapter it continues into the next one.
 */
private class SwipeWebView(
    context: android.content.Context,
    private val onChapter: (delta: Int, toEnd: Boolean) -> Unit,
    private val pageMode: () -> Boolean,
    private val tapZones: () -> Boolean,
) : WebView(context) {
    private var downX = 0f
    private var downY = 0f
    private var downAt = 0L

    private fun turn(direction: Int) {
        if (!pageMode()) {
            onChapter(direction, false)
            return
        }
        val js = """(function(d){var h=document.documentElement;var max=h.scrollHeight-h.clientHeight;
            if(d>0&&h.scrollTop>=max-4)return 'next';if(d<0&&h.scrollTop<=4)return 'prev';
            window.scrollBy(0,(window.innerHeight||600)*0.9*d);return 'ok';})($direction)"""
        runCatching {
            evaluateJavascript(js) { result ->
                when (result?.trim('"')) {
                    "next" -> onChapter(1, false)
                    "prev" -> onChapter(-1, true)
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                downAt = event.eventTime
            }
            MotionEvent.ACTION_UP -> {
                val dx = event.x - downX
                val dy = event.y - downY
                val quick = event.eventTime - downAt < 300
                if (kotlin.math.abs(dx) > 90 && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.5f) {
                    turn(if (dx < 0) 1 else -1)
                } else if (tapZones() && quick && kotlin.math.abs(dx) < 20 && kotlin.math.abs(dy) < 20) {
                    val third = width / 3f
                    when {
                        event.x < third -> turn(-1)
                        event.x > third * 2 -> turn(1)
                    }
                }
            }
        }
        return super.onTouchEvent(event)
    }
}

private fun readerScript(): String = """
<script>
(function(){
  var last = -1;
  function report(){
    var h = document.documentElement;
    var max = h.scrollHeight - h.clientHeight;
    var f = max > 0 ? h.scrollTop / max : 0;
    if (Math.abs(f - last) > 0.004) { last = f; try { AndroidReader.onScroll(f); } catch (e) {} }
  }
  window.addEventListener('scroll', report, {passive:true});
  setTimeout(report, 400);
})();
</script>
""".trimIndent()

// ------------------------------------------------------------------- PDF

@Composable
private fun PdfReaderScreen(item: LibraryItem, onBack: () -> Unit) {
    val context = LocalContext.current
    val saved = remember(item.id) { context.getReadingPosition(item.id) }
    var error by remember(item.id) { mutableStateOf<String?>(null) }
    val descriptor = remember(item.id) {
        runCatching { Reader.openPdf(context, item) }.onFailure { error = it.message }.getOrNull()
    }
    val renderer = remember(descriptor) {
        descriptor?.let { pfd -> runCatching { PdfRenderer(pfd) }.onFailure { error = it.message }.getOrNull() }
    }
    DisposableEffect(renderer, descriptor) {
        onDispose {
            runCatching { renderer?.close() }
            runCatching { descriptor?.close() }
        }
    }
    val pageCount = renderer?.pageCount ?: 0
    val listState = rememberLazyListState()
    val mutex = remember { Mutex() }
    val colors = readerColors("paper")

    LaunchedEffect(pageCount) {
        if (pageCount > 0) listState.scrollToItem(saved.chapter.coerceIn(0, pageCount - 1))
    }
    LaunchedEffect(listState, pageCount) {
        if (pageCount == 0) return@LaunchedEffect
        snapshotFlowOfFirstPage(listState).collectLatest { page ->
            delay(700)
            context.setReadingPosition(item.id, ReadingPosition(page, 0f))
        }
    }

    Column(Modifier.fillMaxSize().background(Color(0xFF2A2A2A))) {
        Row(
            Modifier.fillMaxWidth().background(Color(0xFF1E1E1E)).padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(MonoIcons.Back, contentDescription = "Back", tint = Color(0xFFE6E3DE))
            }
            Column(Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, color = Color(0xFFE6E3DE), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (pageCount > 0) "PDF · ${listState.firstVisibleItemIndex + 1} / $pageCount" else "PDF",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF9C9890),
                )
            }
        }
        when {
            error != null -> Column(Modifier.padding(24.dp)) {
                ErrorBanner(error!!, onRetry = null)
            }
            renderer == null || pageCount == 0 -> Column(Modifier.padding(24.dp)) {
                ProgressLine()
                Spacer(Modifier.height(10.dp))
                Text("Opening PDF…", color = Color(0xFF9C9890), style = MaterialTheme.typography.bodySmall)
            }
            else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                val widthPx = with(LocalDensity.current) { maxWidth.toPx().toInt() }
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    items(pageCount) { index ->
                        PdfPage(renderer, index, widthPx, mutex)
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPage(renderer: PdfRenderer, index: Int, widthPx: Int, mutex: Mutex) {
    val bitmap by produceState<Bitmap?>(null, index, widthPx) {
        value = withContext(Dispatchers.IO) {
            mutex.withLock {
                runCatching {
                    val page = renderer.openPage(index)
                    try {
                        val scale = widthPx.toFloat() / page.width
                        val height = (page.height * scale).toInt().coerceAtLeast(1)
                        val bmp = Bitmap.createBitmap(widthPx, height, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    } finally {
                        page.close()
                    }
                }.getOrNull()
            }
        }
    }
    val current = bitmap
    if (current != null) {
        Image(
            bitmap = current.asImageBitmap(),
            contentDescription = "Page ${index + 1}",
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
        )
    } else {
        Box(
            Modifier.fillMaxWidth().height(420.dp).padding(horizontal = 6.dp)
                .background(Color(0xFF3A3A3A)),
            contentAlignment = Alignment.Center,
        ) {
            MonoLabel("PAGE ${index + 1}", color = Color(0xFF9C9890))
        }
    }
}

private fun snapshotFlowOfFirstPage(state: androidx.compose.foundation.lazy.LazyListState) =
    androidx.compose.runtime.snapshotFlow { state.firstVisibleItemIndex }
