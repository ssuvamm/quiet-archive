package com.monochrome.annas.ui

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.monochrome.annas.data.SearchResult
import com.monochrome.annas.ui.AppViewModel

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(vm: AppViewModel, onOpenBook: (String, SearchResult?) -> Unit) {
    var filtersOpen by remember { mutableStateOf(false) }
    val activeFilters = listOf(vm.searchExt != "any", vm.searchLang != "any", vm.searchSort != "relevance").count { it }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    // Removing a filter refreshes the results shown — but never searches
    // for text the user is still typing and hasn't submitted.
    fun resultsMatchQuery() = vm.hasSearched && vm.searchQuery.trim() == vm.lastQuery
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    fun runSearch() { keyboard?.hide(); focus.clearFocus(); vm.search() }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(18.dp))
        Text("Search", style = MaterialTheme.typography.displayMedium)
        Text("Find books on Anna's Archive by title, author or ISBN.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            SearchField(
                value = vm.searchQuery,
                onValue = { vm.searchQuery = it },
                onSearch = { runSearch() },
                placeholder = "Title, author, ISBN…",
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            GhostButton(if (activeFilters > 0) "FILTERS · $activeFilters" else "FILTERS", { filtersOpen = true }, selected = activeFilters > 0)
        }
        if (activeFilters > 0) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (vm.searchExt != "any") ActiveFilter("Format: ${vm.searchExt.uppercase()}") { vm.searchExt = "any"; if (resultsMatchQuery()) runSearch() }
                if (vm.searchLang != "any") ActiveFilter("Language: ${vm.searchLang.uppercase()}") { vm.searchLang = "any"; if (resultsMatchQuery()) runSearch() }
                if (vm.searchSort != "relevance") ActiveFilter("Sort: ${vm.searchSort}") { vm.searchSort = "relevance"; if (resultsMatchQuery()) runSearch() }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (vm.verificationRequired) {
            ErrorBanner(
                "The site wants to confirm you're human. Complete the check shown on screen, then search continues by itself.",
                onRetry = null,
                label = "SITE CHECK",
            )
            Spacer(Modifier.height(8.dp))
        }
        vm.searchError?.let {
            ErrorBanner(it, onRetry = { runSearch() })
            Spacer(Modifier.height(8.dp))
        }
        when {
            vm.searchLoading && vm.searchResults.isEmpty() -> LoadingRows("Searching the archive…")
            vm.searchResults.isEmpty() && vm.hasSearched && vm.searchError == null -> EmptyState(
                "No results",
                if (activeFilters > 0) "Nothing matched “${vm.lastQuery}” with these filters. Try removing a filter."
                else "Nothing matched “${vm.lastQuery}”. Check the spelling, or try the author's name or an ISBN.",
                action = {
                    if (activeFilters > 0) PrimaryButton("CLEAR FILTERS", {
                        vm.searchExt = "any"; vm.searchLang = "any"; vm.searchSort = "relevance"; runSearch()
                    })
                    else GhostButton("RECENT SEARCHES", { vm.clearResults() })
                },
            )
            vm.searchResults.isEmpty() -> RecentSearches(vm, onPick = { vm.searchQuery = it; runSearch() })
            else -> {
                val listState = rememberLazyListState()
                androidx.compose.runtime.LaunchedEffect(vm.scrollToTop) { if (vm.scrollToTop > 0) listState.animateScrollToItem(0) }
                val shouldLoadMore by remember { derivedStateOf {
                    val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                    val total = listState.layoutInfo.totalItemsCount
                    lastVisible >= total - 3 && total > 0
                } }
                androidx.compose.runtime.LaunchedEffect(shouldLoadMore) {
                    if (shouldLoadMore) vm.loadMore()
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MonoLabel("${vm.searchResults.size}${if (vm.searchHasMore) "+" else ""} results", modifier = Modifier.weight(1f))
                    SmallAction("CLEAR") { vm.clearResults() }
                }
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    items(vm.searchResults, key = { it.id }) { r ->
                        SearchResultRow(r) { onOpenBook(r.url, r) }
                        Hairline()
                    }
                    if (vm.searchLoading) {
                        item { Column(Modifier.fillMaxWidth().padding(vertical = 16.dp)) { ProgressLine(); Spacer(Modifier.height(6.dp)); MonoLabel("Loading more…") } }
                    } else if (!vm.searchHasMore) {
                        item { MonoLabel("End of results", modifier = Modifier.padding(vertical = 18.dp)) }
                    }
                }
            }
        }
    }

    if (filtersOpen) {
        ModalBottomSheet(onDismissRequest = { filtersOpen = false }, containerColor = MaterialTheme.colorScheme.surface) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text("Filters", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                FilterGroup("FORMAT", vm.searchExt, listOf("any", "epub", "pdf", "mobi", "azw3", "fb2", "txt", "djvu")) { vm.searchExt = it }
                FilterGroup("LANGUAGE", vm.searchLang, listOf("any", "en", "es", "fr", "de", "it", "pt", "ru", "zh", "ja", "hi")) { vm.searchLang = it }
                FilterGroup("SORT", vm.searchSort, listOf("relevance", "newest", "oldest", "largest", "smallest")) { vm.searchSort = it }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("RESET", {
                        vm.searchExt = "any"; vm.searchLang = "any"; vm.searchSort = "relevance"
                    }, modifier = Modifier.weight(1f))
                    PrimaryButton("APPLY", {
                        filtersOpen = false
                        if (vm.searchQuery.isNotBlank()) runSearch()
                    }, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun FilterGroup(label: String, value: String, options: List<String>, onPick: (String) -> Unit) {
    MonoLabel(label, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { opt ->
            FilterChip(if (opt == "any") "ANY" else opt.uppercase(), value == opt) { onPick(opt) }
        }
    }
}

@Composable
private fun RecentSearches(vm: AppViewModel, onPick: (String) -> Unit) {
    if (vm.searchHistory.isEmpty()) {
        EmptyState("Search the archive", "Type a title, an author or an ISBN, then press search on the keyboard. Use FILTERS to narrow by format, language or order.")
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        MonoLabel("RECENT SEARCHES", modifier = Modifier.weight(1f))
        SmallAction("CLEAR ALL") { vm.clearSearchHistory() }
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(vm.searchHistory, key = { it }) { recent ->
            val pinned = vm.pinnedSearches.any { it.equals(recent, true) }
            Row(Modifier.fillMaxWidth().clickable { onPick(recent) }, verticalAlignment = Alignment.CenterVertically) {
                Icon(MonoIcons.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(12.dp))
                Text(recent, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
                IconButton(onClick = { vm.toggleSearchPin(recent) }) {
                    Icon(
                        if (pinned) MonoIcons.PinFilled else MonoIcons.Pin,
                        contentDescription = if (pinned) "Unpin “$recent”" else "Pin “$recent” to the top",
                        tint = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(onClick = { vm.removeSearchHistory(recent) }) {
                    Icon(MonoIcons.Close, contentDescription = "Remove “$recent”", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
            }
            Hairline()
        }
    }
}

@Composable
private fun SearchResultRow(r: SearchResult, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 12.dp), verticalAlignment = Alignment.Top) {
        CoverImage(r.cover, 54.dp, 80.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(r.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (r.authors.isNotEmpty()) {
                Text(r.authors.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(6.dp))
            // One compact metadata line: year, format, language, size.
            val meta = listOfNotNull(r.year, r.format?.uppercase(), r.language?.uppercase(), r.size?.uppercase())
                .joinToString(" · ")
            if (meta.isNotBlank()) MonoLabel(meta)
            if (r.publisher != null) Text(r.publisher, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (r.rating != null || r.quality != null) {
                Spacer(Modifier.height(6.dp))
                RatingRow(r.rating, r.quality)
            }
        }

    }
}

@Composable
private fun ActiveFilter(label: String, onRemove: () -> Unit) {
    Row(
        Modifier
            .heightIn(min = 48.dp)
            .border(1.dp, MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.RoundedCornerShape(2.dp))
            .clickable(onClickLabel = "Remove filter $label") { onRemove() }
            .padding(start = 10.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(6.dp))
        Icon(MonoIcons.Close, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
    }
}
