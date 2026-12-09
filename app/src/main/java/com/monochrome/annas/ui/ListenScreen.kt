package com.monochrome.annas.ui

import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.monochrome.annas.data.LibraryItem
import com.monochrome.annas.data.Reader
import com.monochrome.annas.data.getAudioPosition

/**
 * Everything you can listen to: audiobooks made from your books and audio
 * files you downloaded, plus the queue of books being turned into audio.
 */
@Composable
fun ListenScreen(
    vm: AppViewModel,
    onListen: (LibraryItem) -> Unit,
    onFindBooks: () -> Unit,
    onOpenBook: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val library by vm.library.collectAsState()
    // Re-read saved listening places whenever the screen comes back or the
    // playing book changes, so "Resume at" and the order stay current.
    val nowPlaying by com.monochrome.annas.data.AudioController.nowPlaying.collectAsState()
    var resumeTick by remember { mutableStateOf(0) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) resumeTick++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val positions = remember(library, nowPlaying, resumeTick) { library.associate { it.id to context.getAudioPosition(it.id) } }
    val links = vm.audioLinks
    val listenable = library
        .filter { Reader.isAudio(it) || it.id in links }
        .sortedByDescending { (positions[it.id] ?: 0L) > 0 }
    val convertible = library.filter { Reader.canNarrate(it) && it.id !in links }
    var picker by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<LibraryItem?>(null) }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(18.dp))
        val canMake = convertible.any { !vm.isAudiobookPending(it.id) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Listen", style = MaterialTheme.typography.displayMedium)
                Text(
                    "Audiobooks made from your books, and audio files you downloaded.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // Once there is something to listen to, the list is the focus and
            // making another becomes a compact header action.
            if (listenable.isNotEmpty() && canMake) {
                Spacer(Modifier.width(8.dp))
                GhostButton("NEW", { picker = true }, icon = MonoIcons.Add)
            }
        }
        Spacer(Modifier.height(14.dp))
        val anyPendingTop = vm.audiobookCurrent != null || vm.audiobookQueue.isNotEmpty()
        // While the only convertible books are already being made, the
        // disabled button would just be noise above BEING MADE.
        if (listenable.isEmpty() && library.isNotEmpty() && (canMake || !anyPendingTop)) {
            PrimaryButton(
                "MAKE AN AUDIOBOOK",
                { picker = true },
                modifier = Modifier.fillMaxWidth(),
                enabled = canMake,
                icon = MonoIcons.Headphones,
            )
            val anyPending = vm.audiobookCurrent != null || vm.audiobookQueue.isNotEmpty()
            if (!canMake && !anyPending) {
                Spacer(Modifier.height(6.dp))
                MonoLabel("Download an EPUB, MOBI, FB2 or TXT book to make an audiobook", maxLines = 2)
            }
        }

        val pending = buildList {
            vm.audiobookCurrent?.let { id -> library.firstOrNull { it.id == id }?.let { add(it to true) } }
            vm.audiobookQueue.forEach { add(it to false) }
        }
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        androidx.compose.runtime.LaunchedEffect(vm.scrollToTop) { if (vm.scrollToTop > 0) listState.animateScrollToItem(0) }
        LazyColumn(Modifier.fillMaxSize(), state = listState) {
            if (pending.isNotEmpty()) {
                item { SectionHeader("BEING MADE") }
                items(pending, key = { "q-" + it.first.id }) { (item, current) ->
                    val url = item.bookUrl
                    Row(
                        Modifier.fillMaxWidth()
                            .then(if (url != null) Modifier.clickable(onClickLabel = "Open book details") { onOpenBook(url) } else Modifier)
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CoverImage(item.cover, 36.dp, 54.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            MonoLabel(if (current) vm.audiobookProgress.ifBlank { "Starting…" } else "Waiting in queue", maxLines = 2)
                            if (current) {
                                Spacer(Modifier.height(6.dp))
                                androidx.compose.material3.LinearProgressIndicator(
                                    progress = { vm.audiobookFraction },
                                    modifier = Modifier.fillMaxWidth().height(2.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                        }
                        if (current) SmallAction("STOP") { vm.cancelAudiobookify() }
                        else SmallAction("REMOVE") { vm.removeFromAudiobookQueue(item.id) }
                    }
                    Hairline()
                }
            }

            item { SectionHeader("YOUR AUDIOBOOKS") }
            if (listenable.isEmpty()) {
                item {
                    EmptyState(
                        "Nothing to listen to yet",
                        when {
                            library.isEmpty() -> "Download a book first, then come back here to turn it into an audiobook."
                            pending.isNotEmpty() -> "Your audiobook will appear here as soon as it's ready."
                            !canMake && pending.isEmpty() -> "Audiobooks are made from EPUB, MOBI, AZW3, FB2 or TXT books. Download one, then make it here."
                            else -> "Tap MAKE AN AUDIOBOOK to have this phone read one of your books aloud into an audio file."
                        },
                        action = if (library.isEmpty()) ({ PrimaryButton("FIND A BOOK", onFindBooks, icon = MonoIcons.Search) }) else null,
                    )
                }
            } else {
                items(listenable, key = { "a-" + it.id }) { item ->
                    AudiobookRow(
                        item = item,
                        resumeMs = positions[item.id] ?: 0L,
                        format = (if (Reader.isAudio(item)) item.format else links[item.id]?.substringAfterLast('.', ""))
                            ?.takeIf { it.length in 2..4 }?.uppercase(),
                        generated = !Reader.isAudio(item),
                        onPlay = { onListen(item) },
                        onDelete = { toDelete = item },
                    )
                    Hairline()
                }
            }
            item { Spacer(Modifier.height(28.dp)) }
        }
    }

    if (picker) {
        AudiobookPicker(
            books = convertible.filter { !vm.isAudiobookPending(it.id) },
            onDismiss = { picker = false },
            onStart = { chosen ->
                picker = false
                vm.audiobookify(chosen)
            },
        )
    }

    toDelete?.let { item ->
        val generated = !Reader.isAudio(item)
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(if (generated) "Delete this audiobook?" else "Delete this audio file?", style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    if (generated) "The audio file is removed. The book stays in your library, so you can make it again."
                    else "The file is removed from your phone and your library.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                SmallAction("DELETE", onClick = {
                    if (generated) vm.deleteAudiobook(item) else vm.deleteItem(item)
                    toDelete = null
                })
            },
            dismissButton = { SmallAction("CANCEL", color = MaterialTheme.colorScheme.onSurfaceVariant, onClick = { toDelete = null }) },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }
}

@Composable
private fun AudiobookRow(item: LibraryItem, resumeMs: Long, format: String?, generated: Boolean, onPlay: () -> Unit, onDelete: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable { onPlay() }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        CoverImage(item.cover, 44.dp, 66.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.authors.isNotEmpty()) {
                Text(item.authors.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(4.dp))
            // Only the resume point is emphasised; the description stays muted.
            MonoLabel(listOfNotNull(if (generated) "Made from your book" else "Audio file", format).joinToString("  ·  "))
            if (resumeMs > 0) MonoLabel("Resume at ${formatClock(resumeMs)}", color = MaterialTheme.colorScheme.primary)
        }
        IconButton(onClick = onPlay) { Icon(MonoIcons.Play, contentDescription = "Play ${item.title}", tint = MaterialTheme.colorScheme.onSurface) }
        Box {
            IconButton(onClick = { menuOpen = true }) { Icon(MonoIcons.More, contentDescription = "More options for ${item.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                MenuEntry(if (generated) "Delete audiobook" else "Delete audio file") { menuOpen = false; onDelete() }
            }
        }
    }
}

/** Choose which books to convert; they are made one after another. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun AudiobookPicker(books: List<LibraryItem>, onDismiss: () -> Unit, onStart: (List<LibraryItem>) -> Unit) {
    val chosen = remember { mutableStateListOf<String>() }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text("Make audiobooks", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                "Pick books to convert. Each is read aloud by the voice chosen in Settings and saved next to the book. It runs in the background — long books take a while.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            if (books.isEmpty()) {
                Text("No books left to convert.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 16.dp))
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MonoLabel("${chosen.size} of ${books.size} selected", modifier = Modifier.weight(1f))
                    if (chosen.size < books.size) SmallAction("SELECT ALL") { chosen.clear(); chosen.addAll(books.map { it.id }) }
                    else SmallAction("CLEAR") { chosen.clear() }
                }
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(books, key = { it.id }) { book ->
                        val checked = book.id in chosen
                        Row(
                            Modifier.fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .toggleable(value = checked, role = androidx.compose.ui.semantics.Role.Checkbox) { on -> if (on) chosen.add(book.id) else chosen.remove(book.id) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = null,
                                colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary, checkmarkColor = MaterialTheme.colorScheme.onPrimary),
                            )
                            Spacer(Modifier.width(12.dp))
                            CoverImage(book.cover, 30.dp, 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(book.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                MonoLabel("${book.format.ifBlank { Reader.extensionOf(book) }.uppercase()} · ${formatBytes(book.size)}")
                            }
                        }
                        Hairline()
                    }
                }
            }
            Hairline()
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton(if (books.isEmpty()) "CLOSE" else "CANCEL", onDismiss, modifier = Modifier.weight(1f))
                if (books.isNotEmpty()) PrimaryButton(
                    if (chosen.isEmpty()) "START" else "START ${chosen.size}",
                    { onStart(books.filter { it.id in chosen }) },
                    modifier = Modifier.weight(1f),
                    enabled = chosen.isNotEmpty(),
                )
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

fun formatClock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%d:%02d", m, s)
}
