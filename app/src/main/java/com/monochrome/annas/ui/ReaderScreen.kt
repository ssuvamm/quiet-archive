package com.monochrome.annas.ui

import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.stateDescription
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
    // Accent is the page's own ink, so the reader stays monochrome like the app.
    "night" -> ReaderColors(Color(0xFF121212), Color(0xFFD8D4CD), Color(0xFF9C978F), Color(0xFFF2EEE7))
    "sepia" -> ReaderColors(Color(0xFFF2E8D5), Color(0xFF3B3226), Color(0xFF6E624F), Color(0xFF1F1810))
    else -> ReaderColors(Color(0xFFFAF8F4), Color(0xFF1C1A17), Color(0xFF615D56), Color(0xFF000000))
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
    var chromeVisible by remember { mutableStateOf(true) }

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
            android.util.Log.w("Reader", "open failed", t)
            loadError = "This book could not be opened. The file may be damaged or in a format the reader doesn't support."
        }
    }

    LaunchedEffect(doc, chapter, style) {
        val d = doc ?: return@LaunchedEffect
        // A new chapter (or style) gets a fresh try: clear a previous chapter's error.
        loadError = null
        turning = true
        page = runCatching { d.chapterPage(chapter, style) }
            .onFailure { loadError = "This chapter could not be opened. It may be damaged in the file." }
            .getOrNull()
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
    // ...and once more on the way out, so the last scroll is never lost.
    DisposableEffect(item.id) {
        onDispose {
            if (doc != null) context.setReadingPosition(item.id, ReadingPosition(chapter, fraction))
        }
    }

    val colors = readerColors(theme)
    var showGestureHint by remember {
        mutableStateOf(!context.getSharedPreferences("annas", android.content.Context.MODE_PRIVATE).getBoolean("reader_hint_done", false))
    }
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
        SwipeWebView(
            context,
            { delta, toEnd -> goChapter(delta, toEnd) },
            { pageModeNow },
            { tapZonesNow },
            onCenterTap = { chromeVisible = !chromeVisible },
            onHighlight = { text -> pendingSelection = text.take(500); highlightNote = "" },
        ).apply {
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
        // The page restores its own place once layout (and images) are done:
        // a fixed delay raced the layout and could land at the top instead.
        webView.loadDataWithBaseURL(p.baseUrl, p.html + readerScript(fraction), "text/html", "utf-8", null)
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

    SystemBarIcons(lightBackground = theme != "night")
    var bottomBarPx by remember { mutableStateOf(0) }
    var topBarPx by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    // Things anchored near the edges move with the controls as they slide.
    val readAloudOffset by androidx.compose.animation.core.animateDpAsState(
        if (chromeVisible) with(density) { bottomBarPx.toDp() } else 0.dp,
        androidx.compose.animation.core.tween(if (chromeVisible) 160 else 120),
        label = "readAloudOffset",
    )
    val turnBarOffset by androidx.compose.animation.core.animateDpAsState(
        if (chromeVisible) with(density) { topBarPx.toDp() } else 0.dp,
        androidx.compose.animation.core.tween(if (chromeVisible) 160 else 120),
        label = "turnBarOffset",
    )
    // Error and loading text sits clear of the top bar, however tall large text makes it.
    val topClearance = maxOf(80.dp, with(density) { topBarPx.toDp() } + 16.dp)
    Box(Modifier.fillMaxSize().background(colors.background).systemBarsPadding()) {
        Box(Modifier.fillMaxSize()) {
            when {
                // Below the floating top bar, which stays up while there's no page to tap.
                loadError != null -> Column(Modifier.padding(start = 24.dp, end = 24.dp, top = topClearance)) {
                    OnSurface(colors.background, colors.foreground, colors.muted) {
                        ErrorBanner(loadError!!, onRetry = { doc = null; attempt++ })
                    }
                }
                doc == null -> Column(Modifier.padding(start = 24.dp, end = 24.dp, top = topClearance)) {
                    OnSurface(colors.background, colors.foreground, colors.muted) { ProgressLine() }
                    Spacer(Modifier.height(10.dp))
                    Text("Opening book…", color = colors.muted, style = MaterialTheme.typography.bodySmall)
                    PageSkeleton(colors.muted)
                }
                else -> AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
            }
            if (brightness < 0.99f) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = (1f - brightness).coerceIn(0f, 0.75f))))
            }
            if (turning && doc != null) Box(Modifier.align(Alignment.TopCenter).padding(top = turnBarOffset)) {
                OnSurface(colors.background, colors.foreground, colors.muted) { ProgressLine() }
            }
            if (showGestureHint && doc != null && loadError == null) {
                Column(
                    Modifier.align(Alignment.Center).fillMaxWidth()
                        .padding(12.dp)
                        // Taps on the card must not reach the page underneath.
                        .pointerInput(Unit) { awaitPointerEventScope { while (true) { awaitPointerEvent().changes.forEach { it.consume() } } } }
                        .background(colors.background.copy(alpha = 0.97f), androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
                        .border(1.dp, colors.muted.copy(alpha = 0.4f), androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
                        .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                ) {
                    Text("Reading tips", style = MaterialTheme.typography.titleSmall, color = colors.foreground)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        (if (tapZones) "Swipe, or tap the left or right edge, to turn pages. " else "Swipe left or right to turn pages. ") +
                            "Tap the middle to hide or show the controls. Long-press any text to highlight it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        SmallAction("GOT IT", color = colors.foreground) {
                            showGestureHint = false
                            context.getSharedPreferences("annas", android.content.Context.MODE_PRIVATE).edit().putBoolean("reader_hint_done", true).apply()
                        }
                    }
                }
            }
            // A quiet position line floats over the page bottom while the
            // controls are hidden: an overlay, so showing it never moves the text.
            QuietPosition(
                visible = !chromeVisible && !listening && !showGestureHint && doc != null,
                text = "${chapter + 1} / ${chapters.size.coerceAtLeast(1)}  ·  ${(fraction * 100).roundToInt()}%",
                background = colors.background,
                color = colors.muted,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
            if (listening) {
                Row(
                    Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = readAloudOffset)
                        .fillMaxWidth()
                        .background(colors.background.copy(alpha = 0.96f)).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Reading aloud · chapter ${chapter + 1}", style = MaterialTheme.typography.bodySmall, color = colors.foreground, modifier = Modifier.weight(1f))
                    ReaderAction("STOP", colors, active = true) { stopReading() }
                }
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            // With no page to tap, the way back must stay on screen.
            visible = chromeVisible || loadError != null || doc == null,
            modifier = Modifier.align(Alignment.TopCenter),
            // The controls float over the page (they never resize it), sliding in from the edge.
            enter = androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(160)) { -it } + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(160)),
            exit = androidx.compose.animation.slideOutVertically(androidx.compose.animation.core.tween(120)) { -it } + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)),
        ) {
        Column(Modifier.background(colors.background).onSizeChanged { topBarPx = it.height }) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { stopReading(); onBack() }) { Icon(MonoIcons.Back, contentDescription = "Back", tint = colors.foreground) }
            Row(
                Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClickLabel = "Open contents") { contentsOpen = true },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f, fill = false)) {
                    Text(item.title, style = MaterialTheme.typography.titleSmall, color = colors.foreground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Bookmarked chapters carry a small mark next to their name.
                        if (bookmarked) {
                            Icon(MonoIcons.Bookmark, contentDescription = "Bookmarked", tint = colors.accent, modifier = Modifier.size(11.dp))
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(chapterTitle, style = MaterialTheme.typography.labelSmall, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Icon(MonoIcons.ChevronDown, contentDescription = null, tint = colors.muted, modifier = Modifier.padding(start = 2.dp).size(16.dp))
            }
            IconButton(onClick = { settingsOpen = true }, modifier = Modifier.semantics { contentDescription = "Display settings" }) {
                Text("Aa", style = MaterialTheme.typography.titleMedium, color = colors.muted)
            }
            IconButton(onClick = { if (hasAudiobook) { stopReading(); onListen() } else listenChoice = true }) {
                Icon(MonoIcons.Headphones, contentDescription = if (hasAudiobook) "Listen to audiobook" else "Listen", tint = if (listening || hasAudiobook) colors.accent else colors.muted)
            }
            Box {
                IconButton(onClick = { menuOpen = true }) { Icon(MonoIcons.More, contentDescription = "More options", tint = colors.muted) }
                androidx.compose.material3.DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    MenuEntry(if (bookmarked) "Remove chapter bookmark" else "Bookmark this chapter") {
                        menuOpen = false
                        readerMarks = context.toggleReaderBookmark(item.id, chapter)
                        Toast.makeText(context, if (bookmarked) "Bookmark removed" else "Chapter bookmarked", Toast.LENGTH_SHORT).show()
                    }
                    MenuEntry("Contents, bookmarks & notes") { menuOpen = false; contentsOpen = true }
                    MenuEntry("Highlight selected text") { menuOpen = false; highlightSelection() }
                    MenuEntry(if (listening) "Stop reading aloud" else "Read aloud from here") {
                        menuOpen = false
                        if (listening) stopReading()
                        else if (!ttsReady) Toast.makeText(context, "Text-to-speech is not ready on this phone.", Toast.LENGTH_SHORT).show()
                        else { listening = true; speakChapter(chapter) }
                    }
                    if (!hasAudiobook && !vm.isAudiobookPending(item.id)) {
                        MenuEntry("Make audiobook") { menuOpen = false; vm.audiobookify(listOf(item)); Toast.makeText(context, "Making the audiobook — follow it in the Listen tab", Toast.LENGTH_SHORT).show() }
                    }
                    val latest = vm.library.value.firstOrNull { it.id == item.id } ?: item
                    MenuEntry(if (latest.read) "Mark as unread" else "Mark as finished") {
                        menuOpen = false
                        vm.toggleRead(latest)
                        Toast.makeText(context, if (latest.read) "Marked as unread" else "Marked as finished", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        Hairline(color = colors.muted.copy(alpha = 0.25f))
        }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = chromeVisible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(160)) { it } + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(160)),
            exit = androidx.compose.animation.slideOutVertically(androidx.compose.animation.core.tween(120)) { it } + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)),
        ) {
        Column(Modifier.background(colors.background).onSizeChanged { bottomBarPx = it.height }) {
        Hairline(color = colors.muted.copy(alpha = 0.25f))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ReaderAction("‹ PREV", colors, enabled = chapter > 0) { goChapter(-1, false) }
            val lastChapter = (chapters.size - 1).coerceAtLeast(0)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                MonoLabel("Chapter ${chapter + 1} of ${chapters.size.coerceAtLeast(1)}  ·  ${(fraction * 100).roundToInt()}%", color = colors.muted)
                if (chapters.size > 1) {
                    Slider(
                        modifier = Modifier.semantics {
                            contentDescription = "Chapter"
                            stateDescription = "Chapter ${chapter + 1} of ${chapters.size}"
                        },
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
                    MonoTextField(value = highlightNote, onValue = { highlightNote = it }, placeholder = "Add a note (optional)")
                }
            },
            confirmButton = {
                SmallAction("SAVE", onClick = {
                    context.addReaderHighlight(item.id, ReaderHighlight(chapter, selected, highlightNote.trim()))
                    highlights = context.getReaderHighlights(item.id)
                    pendingSelection = null
                    Toast.makeText(context, "Highlight saved — find it in Contents › Notes", Toast.LENGTH_SHORT).show()
                })
            },
            dismissButton = { SmallAction("CANCEL", color = MaterialTheme.colorScheme.onSurfaceVariant) { pendingSelection = null } },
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
                        if (pending) "Follow its progress in the Listen tab, under Being made."
                        else "Saves the whole book as an audio file you can play anywhere, with the screen off, a sleep timer and speed control.",
                        enabled = !pending,
                    ) {
                        listenChoice = false
                        vm.audiobookify(listOf(item))
                        Toast.makeText(context, "Making the audiobook — follow it in the Listen tab", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            confirmButton = { SmallAction("CLOSE") { listenChoice = false } },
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
                        GhostButton("A−", { fontSize = (fontSize - 2f).coerceAtLeast(13f); context.setReaderFontSize(fontSize) },
                            modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "Decrease text size" }, enabled = fontSize > 13f)
                        Text("${fontSize.toInt()}", style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.semantics { contentDescription = "Text size ${fontSize.toInt()}" })
                        GhostButton("A+", { fontSize = (fontSize + 2f).coerceAtMost(32f); context.setReaderFontSize(fontSize) },
                            modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "Increase text size" }, enabled = fontSize < 32f)
                    }
                    Spacer(Modifier.height(14.dp))
                    MonoLabel("PAGE")
                    Spacer(Modifier.height(6.dp))
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("paper" to "PAPER", "sepia" to "SEPIA", "night" to "NIGHT").forEach { (key, label) ->
                            FilterChip(label, theme == key) { theme = key; context.setReaderTheme(key) }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    MonoLabel("TYPEFACE")
                    Spacer(Modifier.height(6.dp))
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip("SERIF", fontFamily == "serif") { fontFamily = "serif"; context.setReaderFontFamily(fontFamily) }
                        FilterChip("SANS", fontFamily == "sans") { fontFamily = "sans"; context.setReaderFontFamily(fontFamily) }
                    }
                    Spacer(Modifier.height(14.dp))
                    MonoLabel("LINE SPACING")
                    Slider(modifier = Modifier.semantics { contentDescription = "Line spacing"; stateDescription = "%.1f times the text size".format(lineHeight) }, value = lineHeight, onValueChange = { lineHeight = it.coerceIn(1.2f, 2.2f); context.setReaderLineHeight(lineHeight) }, valueRange = 1.2f..2.2f)
                    MonoLabel("MARGINS")
                    Slider(modifier = Modifier.semantics { contentDescription = "Margins"; stateDescription = "$margin points" }, value = margin.toFloat(), onValueChange = { margin = it.roundToInt().coerceIn(0, 36); context.setReaderMargin(margin) }, valueRange = 0f..36f)
                    MonoLabel("BRIGHTNESS")
                    Slider(modifier = Modifier.semantics { contentDescription = "Brightness"; stateDescription = "${(brightness * 100).roundToInt()} percent" }, value = brightness, onValueChange = { brightness = it.coerceIn(0.25f, 1f); context.setReaderBrightness(brightness) }, valueRange = 0.25f..1f)
                    Spacer(Modifier.height(8.dp))
                    MonoLabel("SWIPING LEFT / RIGHT")
                    Spacer(Modifier.height(6.dp))
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip("TURNS PAGES", swipeMode == "pages") { swipeMode = "pages"; context.setReaderSwipeMode(swipeMode) }
                        FilterChip("CHANGES CHAPTER", swipeMode == "chapters") { swipeMode = "chapters"; context.setReaderSwipeMode(swipeMode) }
                    }
                    Spacer(Modifier.height(10.dp))
                    SwitchRow(
                        "Tap page edges to turn",
                        "Tap the left or right third of the page. Tapping the middle always hides or shows the controls.",
                        tapZones,
                    ) { tapZones = it; context.setReaderTapZones(it) }
                }
            },
            confirmButton = { SmallAction("DONE") { settingsOpen = false } },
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
                TabLabel("MARKS ${bookmarks.size}", tab == 1, Modifier.weight(1f)) { tab = 1 }
                TabLabel("NOTES ${highlights.size}", tab == 2, Modifier.weight(1f)) { tab = 2 }
            }
        },
        text = {
            // One scroll position per tab: switching tabs starts each at its own place.
            val chapterState = rememberLazyListState(initialFirstVisibleItemIndex = (current - 3).coerceAtLeast(0))
            val marksState = rememberLazyListState()
            val notesState = rememberLazyListState()
            val listState = when (tab) { 0 -> chapterState; 1 -> marksState; else -> notesState }
            LazyColumn(Modifier.height(420.dp), state = listState) {
                when (tab) {
                    0 -> itemsIndexed(chapters) { i, title ->
                        ContentsRow(
                            title = title,
                            detail = if (i in bookmarks) "Bookmarked" else null,
                            selected = i == current,
                            onClick = { onGo(i) },
                        )
                    }
                    1 -> {
                        val marks = bookmarks.sorted()
                        if (marks.isEmpty()) item { EmptyNote("No bookmarks yet. While reading, open ⋮ and tap Bookmark this chapter.") }
                        itemsIndexed(marks) { _, c ->
                            ContentsRow(
                                title = chapters.getOrNull(c) ?: "Chapter ${c + 1}",
                                detail = "Chapter ${c + 1}",
                                selected = c == current,
                                onClick = { onGo(c) },
                                onRemove = { onRemoveBookmark(c) },
                                removeLabel = "Remove bookmark",
                            )
                        }
                    }
                    else -> {
                        if (highlights.isEmpty()) item { EmptyNote("No highlights yet. Long-press some text, then choose Highlight.") }
                        itemsIndexed(highlights) { index, h ->
                            ContentsRow(
                                title = "“${h.text.take(140)}”",
                                detail = listOfNotNull("Chapter ${h.chapter + 1}", h.note.takeIf { it.isNotBlank() }).joinToString(" · "),
                                selected = false,
                                onClick = { onGo(h.chapter) },
                                onRemove = { onRemoveHighlight(index) },
                                removeLabel = "Delete highlight",
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { SmallAction("CLOSE", onClick = onDismiss) },
        containerColor = MaterialTheme.colorScheme.surface,
    )
}

@Composable
private fun ContentsRow(title: String, detail: String?, selected: Boolean, onClick: () -> Unit, onRemove: (() -> Unit)? = null, removeLabel: String = "Remove") {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onClick() }, verticalAlignment = Alignment.CenterVertically) {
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
                Icon(MonoIcons.Close, contentDescription = removeLabel, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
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
    Box(
        Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button) { onClick() }.padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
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
    private val onCenterTap: () -> Unit,
    private val onHighlight: (String) -> Unit,
) : WebView(context) {
    private var downX = 0f
    private var downY = 0f
    private var downAt = 0L

    /** Adds "Highlight" to the system text-selection toolbar. */
    override fun startActionMode(callback: android.view.ActionMode.Callback?, type: Int): android.view.ActionMode? {
        val original = callback ?: return super.startActionMode(callback, type)
        val wrapped = object : android.view.ActionMode.Callback2() {
            override fun onCreateActionMode(mode: android.view.ActionMode, menu: android.view.Menu): Boolean {
                val ok = original.onCreateActionMode(mode, menu)
                menu.add(android.view.Menu.NONE, HIGHLIGHT_ID, 0, "Highlight")
                return ok
            }
            override fun onPrepareActionMode(mode: android.view.ActionMode, menu: android.view.Menu) = original.onPrepareActionMode(mode, menu)
            override fun onActionItemClicked(mode: android.view.ActionMode, item: android.view.MenuItem): Boolean {
                if (item.itemId != HIGHLIGHT_ID) return original.onActionItemClicked(mode, item)
                evaluateJavascript("window.getSelection().toString()") { raw ->
                    val text = runCatching { org.json.JSONTokener(raw ?: "null").nextValue().toString() }.getOrNull().orEmpty()
                    if (text.isNotBlank() && text != "null") onHighlight(text)
                }
                mode.finish()
                return true
            }
            override fun onDestroyActionMode(mode: android.view.ActionMode) = original.onDestroyActionMode(mode)
            override fun onGetContentRect(mode: android.view.ActionMode, view: android.view.View, outRect: android.graphics.Rect) {
                if (original is android.view.ActionMode.Callback2) original.onGetContentRect(mode, view, outRect)
                else super.onGetContentRect(mode, view, outRect)
            }
        }
        return super.startActionMode(wrapped, type)
    }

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
                val swipe = 32f * resources.displayMetrics.density
                val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop.toFloat()
                if (kotlin.math.abs(dx) > swipe && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.5f) {
                    turn(if (dx < 0) 1 else -1)
                } else if (quick && kotlin.math.abs(dx) < slop && kotlin.math.abs(dy) < slop) {
                    val third = width / 3f
                    when {
                        tapZones() && event.x < third -> turn(-1)
                        tapZones() && event.x > third * 2 -> turn(1)
                        // Middle of the page shows or hides the reader controls.
                        event.x in third..(third * 2) -> onCenterTap()
                    }
                }
            }
        }
        return super.onTouchEvent(event)
    }
}

private const val HIGHLIGHT_ID = 0x51A7

/** "3 / 12 · 40%" over the bottom of the page, fading in and out without affecting layout. */
@Composable
private fun QuietPosition(visible: Boolean, text: String, background: Color, color: Color, modifier: Modifier = Modifier) {
    androidx.compose.animation.AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(150, delayMillis = 60)),
        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(80)),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth().background(background.copy(alpha = 0.92f)).padding(vertical = 6.dp),
        )
    }
}

/** Faint text lines while a book opens, so the page doesn't feel empty. */
@Composable
private fun PageSkeleton(color: Color) {
    val pulse by androidx.compose.animation.core.rememberInfiniteTransition(label = "page").animateFloat(
        initialValue = 0.16f,
        targetValue = 0.07f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(900),
            androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "pulse",
    )
    Column(Modifier.fillMaxWidth().padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(0.92f, 1f, 0.97f, 0.88f, 1f, 0.6f, 0f, 0.95f, 1f, 0.9f, 0.75f).forEach { w ->
            if (w == 0f) Spacer(Modifier.height(6.dp))
            else Box(Modifier.fillMaxWidth(w).height(10.dp).background(color.copy(alpha = pulse), androidx.compose.foundation.shape.RoundedCornerShape(5.dp)))
        }
    }
}

private fun readerScript(target: Float): String = """
<style>body{padding-top:64px !important;padding-bottom:120px !important;}</style>
<script>
(function(){
  var last = -1, ready = false, target = ${target.coerceIn(0f, 1f)};
  function report(){
    if (!ready) return;
    var h = document.documentElement;
    var max = h.scrollHeight - h.clientHeight;
    var f = max > 0 ? h.scrollTop / max : 0;
    if (Math.abs(f - last) > 0.004) { last = f; try { AndroidReader.onScroll(f); } catch (e) {} }
  }
  function restore(){
    var h = document.documentElement;
    var max = h.scrollHeight - h.clientHeight;
    if (max > 0 && target > 0) window.scrollTo(0, Math.round(max * target));
    ready = true;
    report();
  }
  window.addEventListener('scroll', report, {passive:true});
  if (document.readyState === 'complete') requestAnimationFrame(restore);
  else window.addEventListener('load', function(){ requestAnimationFrame(restore); });
})();
</script>
""".trimIndent()

// ------------------------------------------------------------------- PDF

@Composable
private fun PdfReaderScreen(item: LibraryItem, onBack: () -> Unit) {
    val context = LocalContext.current
    val saved = remember(item.id) { context.getReadingPosition(item.id) }
    var error by remember(item.id) { mutableStateOf<String?>(null) }
    var attempt by remember(item.id) { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    // Opening a large PDF touches the disk: do it off the main thread.
    var opened by remember(item.id, attempt) { mutableStateOf<Pair<android.os.ParcelFileDescriptor, PdfRenderer>?>(null) }
    LaunchedEffect(item.id, attempt) {
        error = null
        opened = withContext(Dispatchers.IO) {
            runCatching {
                val pfd = Reader.openPdf(context, item)
                try { pfd to PdfRenderer(pfd) } catch (t: Throwable) { runCatching { pfd.close() }; throw t }
            }.onFailure {
                android.util.Log.w("Reader", "pdf open failed", it)
                error = "This PDF could not be opened. The file may be damaged or password-protected."
            }.getOrNull()
        }
    }
    DisposableEffect(opened) {
        val current = opened
        onDispose {
            runCatching { current?.second?.close() }
            runCatching { current?.first?.close() }
        }
    }
    val renderer = opened?.second
    val pageCount = renderer?.pageCount ?: 0
    val listState = rememberLazyListState()
    val mutex = remember { Mutex() }
    val colors = readerColors("paper")

    LaunchedEffect(pageCount) {
        if (pageCount > 0) listState.scrollToItem(saved.chapter.coerceIn(0, pageCount - 1))
    }
    // Save the page on the way out too: the debounce below may not have run.
    DisposableEffect(item.id, pageCount) {
        onDispose {
            if (pageCount > 0) context.setReadingPosition(item.id, ReadingPosition(listState.firstVisibleItemIndex, 0f))
        }
    }
    LaunchedEffect(listState, pageCount) {
        if (pageCount == 0) return@LaunchedEffect
        snapshotFlowOfFirstPage(listState).collectLatest { page ->
            delay(700)
            context.setReadingPosition(item.id, ReadingPosition(page, 0f))
        }
    }

    SystemBarIcons(lightBackground = false)
    var pdfChrome by remember { mutableStateOf(true) }
    var pdfTopBarPx by remember { mutableStateOf(0) }
    val pdfTopClearance = maxOf(80.dp, with(LocalDensity.current) { pdfTopBarPx.toDp() } + 16.dp)
    // The bars' inset takes the toolbar colour so there's no seam above it.
    Box(Modifier.fillMaxSize().background(Color(0xFF1E1E1E)).systemBarsPadding().background(Color(0xFF2A2A2A))) {
        when {
            error != null -> Column(Modifier.padding(start = 24.dp, end = 24.dp, top = pdfTopClearance)) {
                OnSurface(Color(0xFF2A2A2A), Color(0xFFE6E3DE), Color(0xFF9C9890)) {
                    ErrorBanner(error!!, onRetry = { error = null; attempt++ })
                }
            }
            renderer == null || pageCount == 0 -> Column(Modifier.padding(start = 24.dp, end = 24.dp, top = pdfTopClearance)) {
                OnSurface(Color(0xFF2A2A2A), Color(0xFFE6E3DE), Color(0xFF9C9890)) { ProgressLine() }
                Spacer(Modifier.height(10.dp))
                Text("Opening PDF…", color = Color(0xFF9C9890), style = MaterialTheme.typography.bodySmall)
                PageSkeleton(Color(0xFF9C9890))
            }
            else -> {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val widthPx = with(LocalDensity.current) { maxWidth.toPx().toInt() }
                    // A tap on a page hides or shows the controls, like the book reader.
                    LazyColumn(
                        state = listState,
                        // Room above and below so the first and last pages clear the controls.
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 64.dp, bottom = 96.dp),
                        modifier = Modifier.fillMaxSize().clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                            onClickLabel = "Show or hide controls",
                        ) { pdfChrome = !pdfChrome },
                    ) {
                        items(pageCount) { index ->
                            PdfPage(renderer, index, widthPx, mutex)
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                    QuietPosition(
                        visible = !pdfChrome && pageCount > 0,
                        text = "${listState.firstVisibleItemIndex + 1} / $pageCount",
                        background = Color(0xFF2A2A2A),
                        color = Color(0xFF9C9890),
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = pageCount > 1 && pdfChrome,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    enter = androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(160)) { it } + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(160)),
                    exit = androidx.compose.animation.slideOutVertically(androidx.compose.animation.core.tween(120)) { it } + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)),
                ) {
                    var dragPage by remember { mutableStateOf<Float?>(null) }
                    Column(Modifier.fillMaxWidth().background(Color(0xFF1E1E1E)).padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Text(
                            "Page ${(dragPage?.roundToInt() ?: listState.firstVisibleItemIndex) + 1} of $pageCount",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFFC7C3BC),
                        )
                        Slider(
                            modifier = Modifier.semantics {
                                contentDescription = "Page"
                                stateDescription = "Page ${(dragPage?.roundToInt() ?: listState.firstVisibleItemIndex) + 1} of $pageCount"
                            },
                            value = dragPage ?: listState.firstVisibleItemIndex.toFloat(),
                            onValueChange = { dragPage = it },
                            onValueChangeFinished = {
                                val target = dragPage?.roundToInt() ?: 0
                                dragPage = null
                                scope.launch { listState.scrollToItem(target.coerceIn(0, pageCount - 1)) }
                            },
                            valueRange = 0f..(pageCount - 1).toFloat(),
                            colors = SliderDefaults.colors(thumbColor = Color(0xFFF2EEE7), activeTrackColor = Color(0xFFF2EEE7), inactiveTrackColor = Color(0xFF555555)),
                        )
                    }
                }
            }
        }

        // Controls float over the pages and slide in from the edges; the page list never resizes.
        androidx.compose.animation.AnimatedVisibility(
            visible = pdfChrome || error != null || pageCount == 0,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(160)) { -it } + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(160)),
            exit = androidx.compose.animation.slideOutVertically(androidx.compose.animation.core.tween(120)) { -it } + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)),
        ) {
        Row(
            Modifier.fillMaxWidth().onSizeChanged { pdfTopBarPx = it.height }.background(Color(0xFF1E1E1E)).padding(horizontal = 6.dp, vertical = 6.dp),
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
