package com.monochrome.annas.ui

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.monochrome.annas.data.LibraryItem
import com.monochrome.annas.data.Reader
import com.monochrome.annas.data.SavedBook
import com.monochrome.annas.data.getReadingPosition

private val SORTS = listOf("Recently added", "Oldest first", "Title", "Author", "Largest")
private val SORT_SHORT = listOf("NEWEST", "OLDEST", "TITLE", "AUTHOR", "LARGEST")

@Composable
fun LibraryScreen(
    vm: AppViewModel,
    onOpen: (LibraryItem) -> Unit,
    onOpenBook: (String) -> Unit,
    onListen: (LibraryItem) -> Unit,
    onFindBooks: () -> Unit,
) {
    val context = LocalContext.current
    val tab = vm.libraryTab // 0 downloaded, 1 saved
    // Each tab has its own filter text.
    var downloadedQuery by rememberSaveable { mutableStateOf("") }
    var savedQuery by rememberSaveable { mutableStateOf("") }
    val query = if (tab == 0) downloadedQuery else savedQuery
    fun setQuery(v: String) { if (tab == 0) downloadedQuery = v else savedQuery = v }
    var filter by rememberSaveable { mutableStateOf(0) } // 0 all 1 unread 2 read
    var sort by rememberSaveable { mutableStateOf(0) }
    var sortOpen by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<LibraryItem?>(null) }

    val items by vm.library.collectAsState()
    LaunchedEffect(Unit) {
        vm.refreshLibrary()
        vm.refreshSaved()
    }

    val q = query.trim().lowercase()
    fun matches(title: String, authors: List<String>) =
        q.isBlank() || title.lowercase().contains(q) || authors.joinToString(" ").lowercase().contains(q)

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(18.dp))
        Text("Library", style = MaterialTheme.typography.displayMedium)
        Text(
            "${items.size} downloaded · ${vm.savedBooks.size} saved for later",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth()) {
            TabLabel("DOWNLOADED (${items.size})", tab == 0, Modifier.weight(1f)) { vm.libraryTab = 0 }
            TabLabel("SAVED (${vm.savedBooks.size})", tab == 1, Modifier.weight(1f)) { vm.libraryTab = 1 }
        }
        Hairline()
        Spacer(Modifier.height(10.dp))
        // Each tab keeps its own scroll position.
        val downloadedState = androidx.compose.foundation.lazy.rememberLazyListState()
        val savedState = androidx.compose.foundation.lazy.rememberLazyListState()
        val listState = if (tab == 0) downloadedState else savedState
        LaunchedEffect(vm.scrollToTop) { if (vm.scrollToTop > 0) listState.animateScrollToItem(0) }
        val hasRows = if (tab == 0) items.isNotEmpty() else vm.savedBooks.isNotEmpty()
        if (hasRows) {
            SearchField(value = query, onValue = { setQuery(it) }, onSearch = {}, placeholder = "Filter by title or author…")
            Spacer(Modifier.height(8.dp))
        }

        if (tab == 0 && hasRows) {
            // Wraps onto two lines at large font sizes instead of squeezing.
            androidx.compose.foundation.layout.FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip("ALL", filter == 0) { filter = 0 }
                FilterChip("UNREAD", filter == 1) { filter = 1 }
                FilterChip("READ", filter == 2) { filter = 2 }
                // Takes the rest of the line and keeps sort at its right end,
                // whether it shares the chips' line or wraps onto its own.
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                Box {
                    Row(
                        Modifier.heightIn(min = 48.dp)
                            .semantics(mergeDescendants = true) {}
                            .clickable(onClickLabel = "Change sort order", role = androidx.compose.ui.semantics.Role.Button) { sortOpen = true }
                            .padding(start = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(MonoIcons.Sort, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(SORT_SHORT[sort], style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.semantics { contentDescription = "Sort: ${SORTS[sort]}" })
                    }
                    DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                        SORTS.forEachIndexed { i, s ->
                            DropdownMenuItem(
                                text = { Text(s, style = MaterialTheme.typography.bodyMedium) },
                                trailingIcon = if (i == sort) ({ Icon(MonoIcons.Check, contentDescription = "Selected", modifier = Modifier.size(16.dp)) }) else null,
                                onClick = { sort = i; sortOpen = false },
                            )
                        }
                    }
                }
                }
            }
            Spacer(Modifier.height(6.dp))
            val filtered = items
                .filter { matches(it.title, it.authors) }
                .filter { filter == 0 || (filter == 1 && !it.read) || (filter == 2 && it.read) }
                .let { list ->
                    when (sort) {
                        1 -> list.sortedBy { it.savedAt }
                        2 -> list.sortedBy { it.title.lowercase() }
                        3 -> list.sortedBy { it.authors.firstOrNull()?.lowercase() ?: "" }
                        4 -> list.sortedByDescending { it.size }
                        else -> list.sortedByDescending { it.savedAt }
                    }
                }
            when {
                filtered.isEmpty() -> EmptyState(
                    "No matches",
                    "Nothing in your library matches this filter.",
                    action = { GhostButton("CLEAR FILTERS", { setQuery(""); filter = 0 }) },
                )
                else -> LazyColumn(Modifier.fillMaxSize(), state = listState) {
                    items(filtered, key = { it.id }) { item ->
                        LibraryRow(
                            item = item,
                            progress = progressLabel(context, item),
                            hasAudio = item.id in vm.audioLinks,
                            makingAudio = vm.isAudiobookPending(item.id),
                            audioQueued = vm.isAudiobookPending(item.id) && vm.audiobookCurrent != item.id,
                            onCancelAudio = {
                                if (vm.audiobookCurrent == item.id) vm.cancelAudiobookify() else vm.removeFromAudiobookQueue(item.id)
                            },
                            onOpen = { onOpen(item) },
                            onListen = { onListen(item) },
                            onAudiobookify = { vm.audiobookify(listOf(item)) },
                            onDetails = item.bookUrl?.let { url -> { onOpenBook(url) } },
                            onToggleRead = { vm.toggleRead(item) },
                            onDelete = { toDelete = item },
                        )
                        Hairline()
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        } else if (tab == 0) {
            if (vm.libraryLoading) LoadingRows("Opening your library…")
            else EmptyState(
                "Nothing downloaded yet",
                "Search for a book and tap DOWNLOAD. Books you download appear here and can be read or turned into audiobooks.",
                action = { PrimaryButton("FIND A BOOK", onFindBooks, icon = MonoIcons.Search) },
            )
        } else {
            val saved = vm.savedBooks.filter { matches(it.title, it.authors) }
            when {
                vm.savedLoading && vm.savedBooks.isEmpty() -> LoadingRows("Loading saved books…")
                vm.savedBooks.isEmpty() -> EmptyState(
                    "Nothing saved for later",
                    "On a book page, tap SAVE FOR LATER to keep it here until you are ready to download it.",
                    action = { PrimaryButton("FIND A BOOK", onFindBooks, icon = MonoIcons.Search) },
                )
                saved.isEmpty() -> EmptyState(
                    "No matches",
                    "No saved book matches this filter.",
                    action = { GhostButton("CLEAR FILTER", { setQuery("") }) },
                )
                else -> LazyColumn(Modifier.fillMaxSize(), state = listState) {
                    items(saved, key = { it.id }) { s ->
                        SavedBookRow(s, onOpen = { onOpenBook(s.url) }, onRemove = { vm.saveBookmark(s.id) })
                        Hairline()
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }

    toDelete?.let { item ->
        val hasAudio = item.id in vm.audioLinks
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete “${item.title}”?", style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    "The file is removed from your phone" + if (hasAudio) ", together with its audiobook." else ".",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = { SmallAction("DELETE", onClick = { vm.deleteItem(item) { toDelete = null } }) },
            dismissButton = { SmallAction("CANCEL", color = MaterialTheme.colorScheme.onSurfaceVariant, onClick = { toDelete = null }) },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }
}

private fun progressLabel(context: android.content.Context, item: LibraryItem): String? {
    if (item.read) return "Finished"
    if (Reader.isAudio(item)) return null
    val pos = context.getReadingPosition(item.id)
    if (pos.chapter <= 0 && pos.fraction <= 0.01f) return null
    // PDFs store the page index where EPUBs store the chapter.
    return if (Reader.isPdf(item)) "Reading · page ${pos.chapter + 1}" else "Reading · chapter ${pos.chapter + 1}"
}

@Composable
private fun LibraryRow(
    item: LibraryItem,
    progress: String?,
    hasAudio: Boolean,
    makingAudio: Boolean,
    audioQueued: Boolean,
    onCancelAudio: () -> Unit,
    onOpen: () -> Unit,
    onListen: () -> Unit,
    onAudiobookify: () -> Unit,
    onDetails: (() -> Unit)?,
    onToggleRead: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val isAudio = Reader.isAudio(item)
    val readable = Reader.isReadable(item)
    Row(Modifier.fillMaxWidth().clickable { onOpen() }.padding(vertical = 12.dp), verticalAlignment = Alignment.Top) {
        CoverImage(item.cover, 48.dp, 72.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.authors.isNotEmpty()) {
                Text(item.authors.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Tag(item.format.ifBlank { Reader.extensionOf(item) }.uppercase())
                MonoLabel(formatBytes(item.size))
            }
            val status = when {
                makingAudio && audioQueued -> "Audiobook queued"
                makingAudio -> "Making audiobook…"
                else -> progress
            }
            if (status != null) {
                Spacer(Modifier.height(4.dp))
                MonoLabel(status, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (hasAudio) {
            IconButton(onClick = onListen) {
                Icon(MonoIcons.Headphones, contentDescription = "Listen to audiobook", tint = MaterialTheme.colorScheme.primary)
            }
        }
        Box {
            IconButton(onClick = { menuOpen = true }) { Icon(MonoIcons.More, contentDescription = "More options for ${item.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                MenuEntry(if (isAudio) "Play" else if (readable) "Read" else "Open with…") { menuOpen = false; onOpen() }
                if (hasAudio) MenuEntry("Listen to audiobook") { menuOpen = false; onListen() }
                if (Reader.canNarrate(item) && !hasAudio && !makingAudio) MenuEntry("Make audiobook") { menuOpen = false; onAudiobookify() }
                if (makingAudio) MenuEntry(if (audioQueued) "Remove from audiobook queue" else "Stop making audiobook") { menuOpen = false; onCancelAudio() }
                if (onDetails != null) MenuEntry("Book details") { menuOpen = false; onDetails() }
                MenuEntry(if (item.read) "Mark as unread" else "Mark as finished") { menuOpen = false; onToggleRead() }
                MenuEntry("Delete") { menuOpen = false; onDelete() }
            }
        }
    }
}

@Composable
fun MenuEntry(label: String, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(label, style = MaterialTheme.typography.bodyMedium) }, onClick = onClick)
}

@Composable
private fun SavedBookRow(s: SavedBook, onOpen: () -> Unit, onRemove: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable { onOpen() }.padding(vertical = 12.dp), verticalAlignment = Alignment.Top) {
        CoverImage(s.cover, 48.dp, 72.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(s.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (s.authors.isNotEmpty()) Text(s.authors.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (s.meta.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                MonoLabel(s.meta)
            }
            Spacer(Modifier.height(4.dp))
        }
        IconButton(onClick = onRemove) {
            Icon(MonoIcons.Bookmark, contentDescription = "Remove ${s.title} from saved", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
        Box {
            IconButton(onClick = { menuOpen = true }) { Icon(MonoIcons.More, contentDescription = "More options for ${s.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                MenuEntry("Open book page") { menuOpen = false; onOpen() }
                MenuEntry("Remove from saved") { menuOpen = false; onRemove() }
            }
        }
    }
}
