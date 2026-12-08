package com.monochrome.annas.ui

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
) {
    val context = LocalContext.current
    val library by vm.library.collectAsState()
    val links = vm.audioLinks
    val listenable = library
        .filter { Reader.isAudio(it) || it.id in links }
        .sortedByDescending { context.getAudioPosition(it.id) > 0 }
    val convertible = library.filter { !Reader.isAudio(it) && Reader.isReadable(it) && it.id !in links }
    var picker by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<LibraryItem?>(null) }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(18.dp))
        Text("Listen", style = MaterialTheme.typography.displayMedium)
        Text(
            "Audiobooks made from your books, and audio files you downloaded.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        PrimaryButton(
            "MAKE AN AUDIOBOOK",
            { picker = true },
            modifier = Modifier.fillMaxWidth(),
            enabled = convertible.any { !vm.isAudiobookPending(it.id) },
            icon = MonoIcons.Headphones,
        )
        if (convertible.isEmpty() && library.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            MonoLabel("Every readable book already has an audiobook")
        }

        LazyColumn(Modifier.fillMaxSize()) {
            val pending = buildList {
                vm.audiobookCurrent?.let { id -> library.firstOrNull { it.id == id }?.let { add(it to true) } }
                vm.audiobookQueue.forEach { add(it to false) }
            }
            if (pending.isNotEmpty()) {
                item { SectionHeader("BEING MADE") }
                items(pending, key = { "q-" + it.first.id }) { (item, current) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        CoverImage(item.cover, 36.dp, 54.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            MonoLabel(if (current) vm.audiobookProgress.ifBlank { "Starting…" } else "Waiting in queue")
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
                        if (library.isEmpty()) "Download a book first, then come back here to turn it into an audiobook."
                        else "Tap MAKE AN AUDIOBOOK to have this phone read one of your books aloud into an audio file.",
                        action = if (library.isEmpty()) ({ GhostButton("FIND A BOOK", onFindBooks) }) else null,
                    )
                }
            } else {
                items(listenable, key = { "a-" + it.id }) { item ->
                    AudiobookRow(
                        item = item,
                        resumeMs = context.getAudioPosition(item.id),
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
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (generated) vm.deleteAudiobook(item) else vm.deleteItem(item)
                    toDelete = null
                }) { Text("DELETE", style = MaterialTheme.typography.labelLarge) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("CANCEL", style = MaterialTheme.typography.labelLarge) } },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }
}

@Composable
private fun AudiobookRow(item: LibraryItem, resumeMs: Long, generated: Boolean, onPlay: () -> Unit, onDelete: () -> Unit) {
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
            MonoLabel(
                listOfNotNull(
                    if (generated) "Made from your book" else "Audio file",
                    if (resumeMs > 0) "Resume at ${formatClock(resumeMs)}" else null,
                ).joinToString("  ·  "),
                color = if (resumeMs > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onPlay) { Icon(MonoIcons.Play, contentDescription = "Play", tint = MaterialTheme.colorScheme.onSurface) }
        Box {
            IconButton(onClick = { menuOpen = true }) { Icon(MonoIcons.More, contentDescription = "More", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                MenuEntry(if (generated) "Delete audiobook" else "Delete audio file") { menuOpen = false; onDelete() }
            }
        }
    }
}

/** Choose which books to convert; they are made one after another. */
@Composable
private fun AudiobookPicker(books: List<LibraryItem>, onDismiss: () -> Unit, onStart: (List<LibraryItem>) -> Unit) {
    val chosen = remember { mutableStateListOf<String>() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Make audiobooks", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                Text(
                    "Pick the books to convert. Each is read aloud by the voice engine chosen in Settings and saved next to the book. This runs in the background and can take a while for long books.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                if (books.isEmpty()) {
                    Text("No books left to convert.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SmallAction("SELECT ALL") { chosen.clear(); chosen.addAll(books.map { it.id }) }
                        SmallAction("CLEAR") { chosen.clear() }
                    }
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(books, key = { it.id }) { book ->
                            val checked = book.id in chosen
                            Row(
                                Modifier.fillMaxWidth().clickable { if (checked) chosen.remove(book.id) else chosen.add(book.id) }.padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { if (it) chosen.add(book.id) else chosen.remove(book.id) },
                                    colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(book.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    MonoLabel("${book.format.uppercase()} · ${formatBytes(book.size)}")
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onStart(books.filter { it.id in chosen }) },
                enabled = chosen.isNotEmpty(),
            ) { Text(if (chosen.isEmpty()) "START" else "START (${chosen.size})", style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL", style = MaterialTheme.typography.labelLarge) } },
        containerColor = MaterialTheme.colorScheme.surface,
    )
}

fun formatClock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%d:%02d", m, s)
}
