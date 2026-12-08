package com.monochrome.annas.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.offset
import android.content.Intent
import android.content.Context
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.monochrome.annas.data.Book
import com.monochrome.annas.data.LinkRow
import com.monochrome.annas.data.SearchResult
import com.monochrome.annas.ui.AppViewModel
import com.monochrome.annas.util.openItem

@Composable
fun BookScreen(
    url: String,
    preview: SearchResult?,
    vm: AppViewModel,
    onBack: () -> Unit,
    onRead: (com.monochrome.annas.data.LibraryItem) -> Unit,
    onListen: (com.monochrome.annas.data.LibraryItem) -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(url) { vm.openBook(url, preview) }
    // Only show the book this screen is for — never the previous one while
    // the new page loads.
    val book = vm.book?.takeIf { vm.bookUrl == url }
    val loading = book == null && (vm.bookLoading || vm.bookUrl != url)
    val library by vm.library.collectAsState()
    val downloads by com.monochrome.annas.data.Downloads.tasks.collectAsState()
    val inLibrary = library.firstOrNull { it.id == book?.id }
    val task = book?.let { b -> downloads.firstOrNull { it.id == b.id } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(MonoIcons.Back, contentDescription = "Back", tint = MaterialTheme.colorScheme.onSurface) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { openInBrowser(context, url) }) { Icon(MonoIcons.Open, contentDescription = "Open on site", tint = MaterialTheme.colorScheme.onSurface) }
        }
        when {
            book != null -> BookContent(book, vm, context, inLibrary, task, onRead, onListen)
            loading -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                if (preview != null) {
                    Row(verticalAlignment = Alignment.Top) {
                        CoverImage(preview.cover, 112.dp, 168.dp)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(preview.title, style = MaterialTheme.typography.headlineMedium)
                            if (preview.authors.isNotEmpty()) Text(preview.authors.joinToString(", "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            // Same layout as the loaded header, filled with what the
                            // search already knew, so nothing jumps when details land.
                            Spacer(Modifier.height(8.dp))
                            RatingRow(preview.rating, preview.quality)
                            Spacer(Modifier.height(8.dp))
                            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                preview.format?.let { Tag(it.uppercase()) }
                                preview.language?.let { Tag(it) }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
                ProgressLine()
                Spacer(Modifier.height(8.dp))
                Text("Loading book details…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                BookSkeleton()
            }
            else -> Column(Modifier.fillMaxSize().padding(24.dp)) {
                ErrorBanner(vm.bookError ?: "Could not load this book.", onRetry = { vm.openBook(url, preview) })
            }
        }
    }
}

@Composable
private fun BookContent(
    book: Book,
    vm: AppViewModel,
    context: Context,
    inLibrary: com.monochrome.annas.data.LibraryItem?,
    task: com.monochrome.annas.data.DownloadProgress?,
    onRead: (com.monochrome.annas.data.LibraryItem) -> Unit,
    onListen: (com.monochrome.annas.data.LibraryItem) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var sourcesOpen by remember { mutableStateOf(false) }
    val active = task != null && task.state in setOf("queued", "downloading", "waiting", "saving")
    val failed = task?.state == "error" && !task.error.isNullOrBlank()
    val saved = book.id in vm.savedIds
    val bestLink = book.downloads.firstOrNull { it.kind == "slow" } ?: book.downloads.firstOrNull { it.kind != "external" }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            CoverImage(book.cover, 112.dp, 168.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(book.title, style = MaterialTheme.typography.headlineMedium)
                if (book.authors.isNotEmpty()) Text(book.authors.joinToString(", "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                RatingRow(book.rating, book.quality)
                Spacer(Modifier.height(8.dp))
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    book.metadata.firstOrNull { it.label.equals("Format", true) }?.value?.let { Tag(it.trim('.', ' ')) }
                    book.metadata.firstOrNull { it.label.equals("Language", true) }?.value?.let { Tag(it) }
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        when {
            inLibrary != null -> {
                // Downloaded: read it, and listen to it.
                val readable = com.monochrome.annas.data.Reader.isReadable(inLibrary) || com.monochrome.annas.data.Reader.isAudio(inLibrary)
                PrimaryButton(
                    if (com.monochrome.annas.data.Reader.isAudio(inLibrary)) "PLAY" else if (readable) "READ" else "OPEN WITH…",
                    { onRead(inLibrary) },
                    modifier = Modifier.fillMaxWidth(),
                    icon = if (com.monochrome.annas.data.Reader.isAudio(inLibrary)) MonoIcons.Play else MonoIcons.Book,
                )
                if (com.monochrome.annas.data.Reader.canNarrate(inLibrary) || book.id in vm.audioLinks) {
                    Spacer(Modifier.height(8.dp))
                    when {
                        book.id in vm.audioLinks -> GhostButton("LISTEN TO AUDIOBOOK", { onListen(inLibrary) }, modifier = Modifier.fillMaxWidth(), icon = MonoIcons.Headphones)
                        vm.isAudiobookPending(book.id) -> Column(
                            Modifier.fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outline, androidx.compose.foundation.shape.RoundedCornerShape(2.dp))
                                .padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        if (vm.audiobookCurrent == book.id) "Making audiobook" else "Audiobook queued",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        if (vm.audiobookCurrent == book.id) vm.audiobookProgress else "Starts after the current one",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (vm.audiobookCurrent == book.id) SmallAction("STOP") { vm.cancelAudiobookify() }
                                else SmallAction("REMOVE") { vm.removeFromAudiobookQueue(book.id) }
                            }
                            if (vm.audiobookCurrent == book.id) {
                                androidx.compose.material3.LinearProgressIndicator(
                                    progress = { vm.audiobookFraction },
                                    modifier = Modifier.fillMaxWidth().padding(end = 10.dp, top = 4.dp).height(2.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                        }
                        else -> GhostButton("MAKE AUDIOBOOK", { vm.audiobookify(listOf(inLibrary)) }, modifier = Modifier.fillMaxWidth(), icon = MonoIcons.Headphones)
                    }
                }
                Spacer(Modifier.height(6.dp))
                MonoLabel("In your library · ${formatBytes(inLibrary.size)}")
            }
            active -> {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        if (task?.state == "downloading" && task.total > 0) {
                            androidx.compose.material3.LinearProgressIndicator(
                                progress = { task.received.toFloat() / task.total },
                                modifier = Modifier.fillMaxWidth().height(2.dp),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.outlineVariant,
                            )
                        } else {
                            ProgressLine()
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(task?.let { downloadStateLabel(it) } ?: "", style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.width(10.dp))
                    GhostButton("CANCEL", { com.monochrome.annas.data.Downloads.cancel(context, book.id) })
                }
            }
            else -> {
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (book.downloads.isNotEmpty()) {
                        PrimaryButton(
                            if (failed) "TRY AGAIN" else "DOWNLOAD",
                            { vm.startDownload(book, bestLink) },
                            modifier = Modifier.weight(1f),
                            icon = MonoIcons.Download,
                        )
                    }
                    GhostButton(
                        if (saved) "SAVED" else "SAVE FOR LATER",
                        { vm.saveBookmark(book.id, book) },
                        modifier = if (book.downloads.isEmpty()) Modifier.fillMaxWidth() else Modifier.weight(1f),
                        selected = saved,
                        icon = if (saved) MonoIcons.Bookmark else MonoIcons.BookmarkOutline,
                    )
                }
                if (failed) {
                    Spacer(Modifier.height(8.dp))
                    Text(vm.friendlyError(task?.error), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(6.dp))
                MonoLabel(
                    if (saved) "In Library › Saved" else "Save keeps it in Library without downloading",
                    maxLines = 2,
                )
            }
        }

        if (book.description != null) {
            SectionHeader("DESCRIPTION")
            Text(book.description, style = MaterialTheme.typography.bodyMedium, maxLines = if (expanded) Int.MAX_VALUE else 6, overflow = TextOverflow.Ellipsis)
            if (book.description.length > 260) SmallAction(if (expanded) "SHOW LESS" else "SHOW MORE", modifier = Modifier.offset(x = (-10).dp)) { expanded = !expanded }
        }
        if (book.metadata.isNotEmpty()) {
            SectionHeader("DETAILS")
            book.metadata.forEach { m ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MonoLabel(m.label, modifier = Modifier.width(96.dp))
                    Text(m.value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                }
                Hairline()
            }
        }
        if (book.downloads.isNotEmpty()) {
            SectionHeader("DOWNLOAD SOURCES (${book.downloads.size})", trailing = {
                SmallAction(if (sourcesOpen) "HIDE" else "SHOW") { sourcesOpen = !sourcesOpen }
            })
            if (sourcesOpen) {
                Text(
                    "DOWNLOAD tries these for you, moving on if one fails. Pick one only if you want a specific source.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                book.downloads.forEach { link -> FileRow(link, book, vm) }
            }
        } else {
            SectionHeader("DOWNLOAD")
            Column(Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, androidx.compose.foundation.shape.RoundedCornerShape(2.dp)).padding(14.dp)) {
                Text("No direct download links on this page.", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text("The site lists this title through partner services. Open the page to request or read more.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                GhostButton("Open on site", { openInBrowser(context, book.sourceUrl) }, icon = MonoIcons.Open)
            }
        }
        if (book.requestCode != null) {
            SectionHeader("REQUEST CODE")
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(book.requestCode, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.weight(1f))
                GhostButton("Copy", { copyToClipboard(context, book.requestCode) })
            }
        }
        if (book.actions.isNotEmpty()) {
            SectionHeader("FROM THE SITE")
            book.actions.forEach { a ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { openInBrowser(context, a.url) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(a.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Icon(MonoIcons.Open, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
                Hairline()
            }
        }
        if (book.comments != null) {
            SectionHeader("COMMENTS")
            Text(book.comments, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun FileRow(link: LinkRow, book: Book, vm: AppViewModel) {
    val context = LocalContext.current
    val external = link.kind == "external"
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { if (external) openInBrowser(context, link.url) else vm.startDownload(book, link) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(link.label, style = MaterialTheme.typography.bodyMedium)
            MonoLabel(
                when (link.kind) {
                    "slow" -> "Free server"
                    "fast" -> "Members only"
                    "external" -> "Opens in browser"
                    else -> link.kind
                },
            )
        }
        Icon(
            if (external) MonoIcons.Open else MonoIcons.Download,
            contentDescription = if (external) "Open on site" else "Download",
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(18.dp),
        )
    }
    Hairline()
}

private fun openInBrowser(context: Context, url: String) {
    try {
        context.startActivity(Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
    } catch (_: Exception) {
        android.widget.Toast.makeText(context, "No app on this phone can open that link.", android.widget.Toast.LENGTH_SHORT).show()
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    cm.setPrimaryClip(android.content.ClipData.newPlainText("code", text))
    android.widget.Toast.makeText(context, "Copied", android.widget.Toast.LENGTH_SHORT).show()
}

/** Placeholder for the action buttons and description while details load. */
@Composable
private fun BookSkeleton() {
    val pulse by androidx.compose.animation.core.rememberInfiniteTransition(label = "book").animateFloat(
        initialValue = 1f,
        targetValue = 0.45f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(900),
            androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "pulse",
    )
    val block = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = pulse)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f).height(48.dp).background(block, androidx.compose.foundation.shape.RoundedCornerShape(2.dp)))
            Box(Modifier.weight(1f).height(48.dp).background(block, androidx.compose.foundation.shape.RoundedCornerShape(2.dp)))
        }
        Spacer(Modifier.height(8.dp))
        listOf(1f, 0.95f, 0.9f, 0.6f).forEach { w ->
            Box(Modifier.fillMaxWidth(w).height(12.dp).background(block, androidx.compose.foundation.shape.RoundedCornerShape(6.dp)))
        }
    }
}
