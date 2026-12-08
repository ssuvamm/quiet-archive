package com.monochrome.annas.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.monochrome.annas.data.Book
import com.monochrome.annas.data.DownloadProgress
import com.monochrome.annas.data.LibraryItem
import com.monochrome.annas.data.*
import com.monochrome.annas.data.Repo
import com.monochrome.annas.data.SearchResult
import com.monochrome.annas.data.parseBook
import com.monochrome.annas.data.parseLibrary
import com.monochrome.annas.data.parseOk
import com.monochrome.annas.data.parseSearchResults
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "AnnasVM"

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val context = app.applicationContext

    /** Site is demanding a manual human check — surfaced in-app to solve. */
    var verificationRequired by mutableStateOf(false)
        private set

    init {
        // Solve any site bot-check once in the background and hand the
        // session cookies to the native core, so plain HTTP (downloads,
        // covers) works afterwards too.
        viewModelScope.launch {
            kotlinx.coroutines.delay(2500)
            WebFetch.warmup(context.getBaseUrl())
        }
        // The search fetcher surfaces its WebView when the site demands a
        // manual human check; mirror that state for the UI banner. (This
        // property is declared before init on purpose: viewModelScope is
        // Main.immediate, so the collector's first assignment runs inline,
        // during this initializer.)
        viewModelScope.launch {
            WebFetch.verification.collect { verificationRequired = it }
        }
    }

    var searchQuery by mutableStateOf("")
    var searchExt by mutableStateOf("any")
    var searchLang by mutableStateOf("any")
    var searchSort by mutableStateOf("relevance")

    var searchHistory by mutableStateOf(context.getSearchHistory())
        private set
    var pinnedSearches by mutableStateOf(context.getPinnedSearches())
        private set

    private fun refreshHistory() {
        val pins = context.getPinnedSearches()
        pinnedSearches = pins
        val all = context.getSearchHistory()
        searchHistory = all.sortedByDescending { q -> pins.any { it.equals(q, true) } }
    }

    /** True once a search ran, so an empty result says "no results" instead of showing history. */
    var hasSearched by mutableStateOf(false)
        private set
    var searchLoading by mutableStateOf(false)
    var searchError by mutableStateOf<String?>(null)
    var searchResults by mutableStateOf<List<SearchResult>>(emptyList())
    var searchHasMore by mutableStateOf(false)
    var searchExhausted by mutableStateOf(false)
    var searchTook by mutableStateOf(0L)
    var searchPage by mutableStateOf(1)

    var bookLoading by mutableStateOf(false)
    var bookError by mutableStateOf<String?>(null)
    var book by mutableStateOf<Book?>(null)
    var bookUrl by mutableStateOf<String?>(null)

    private val _library = MutableStateFlow<List<LibraryItem>>(emptyList())
    val library = _library.asStateFlow()
    var libraryLoading by mutableStateOf(false)

    /**
     * Bookmarked ids as observable state. Reading SharedPreferences straight
     * from a composable never triggers recomposition, which is why the SAVE
     * button used to keep its old label; every screen now reads this instead.
     */
    var savedIds by mutableStateOf(context.getSavedBooks().toSet())
        private set

    private fun searchUrl(page: Int): String {
        val base = context.getBaseUrl().trimEnd('/')
        val sb = StringBuilder(base).append("/search?q=")
            .append(java.net.URLEncoder.encode(searchQuery.trim(), "UTF-8"))
        if (searchExt.isNotBlank() && !searchExt.equals("any", true)) {
            sb.append("&ext=").append(java.net.URLEncoder.encode(searchExt, "UTF-8"))
        }
        if (searchLang.isNotBlank() && !searchLang.equals("any", true)) {
            sb.append("&lang=").append(java.net.URLEncoder.encode(searchLang, "UTF-8"))
        }
        if (searchSort.isNotBlank() && !searchSort.equals("relevance", true)) {
            sb.append("&sort=").append(java.net.URLEncoder.encode(searchSort, "UTF-8"))
        }
        if (page > 1) sb.append("&page=").append(page)
        return sb.toString()
    }

    // Errors worth retrying through the WebView path: browser checks and
    // transient site trouble (5xx, timeouts) rather than hard failures.
    private fun isDdg(error: String?): Boolean =
        error != null && (error.contains("ddg_challenge")
            || error.contains("403")
            || error.contains("protection")
            || error.contains("HTTP 5")
            || error.contains("timed out")
            || error.contains("timeout"))

    // Turn technical errors into something a reader can act on.
    fun friendlyError(error: String?): String {
        val e = error.orEmpty()
        if (e.isBlank()) return "Something went wrong."
        val lower = e.lowercase()
        return when {
            lower.contains("ddg_challenge") || lower.contains("browser check") ->
                "The site wants to check your browser first. Give it a moment, then try again."
            lower.contains("http 5") ->
                "The site is having trouble right now. Try again in a moment."
            lower.contains("timeout") || lower.contains("timed out") ->
                "The site took too long to answer. Check your connection and try again."
            lower.contains("403") ->
                "The site blocked this request. Sign in from Settings, then try again."
            else -> e
        }
    }

    private fun searchCacheKey(): String = listOf(
        searchQuery.trim().lowercase(), searchExt, searchLang, searchSort, searchPage.toString(),
    ).joinToString("|").hashCode().toString()

    private fun cachedSearch(): org.json.JSONObject? {
        val file = java.io.File(context.cacheDir, "search/${searchCacheKey()}.json")
        if (!file.isFile || System.currentTimeMillis() - file.lastModified() > 30 * 60_000L) return null
        return try { org.json.JSONObject(file.readText()) } catch (_: Exception) { null }
    }

    private fun saveSearchCache(json: org.json.JSONObject) {
        try {
            val dir = java.io.File(context.cacheDir, "search").apply { mkdirs() }
            dir.listFiles()?.filter {
                System.currentTimeMillis() - it.lastModified() > 24 * 60 * 60_000L
            }?.forEach { it.delete() }
            java.io.File(dir, "${searchCacheKey()}.json").writeText(json.toString())
        } catch (_: Exception) {}
    }

    /** The query the current results belong to. */
    var lastQuery by mutableStateOf("")

    fun search(reset: Boolean = true) {
        if (searchQuery.isBlank()) return
        hasSearched = true
        lastQuery = searchQuery.trim()
        if (reset) {
            context.addSearchHistory(searchQuery.trim())
            refreshHistory()
        }
        searchError = null
        if (reset) { searchPage = 1; searchResults = emptyList(); searchExhausted = false }
        // Instant results from a recent search, refreshed at most every 30 min.
        cachedSearch()?.let { cached ->
            val hits = parseSearchResults(cached.optJSONArray("results")?.toString() ?: "[]")
            if (hits.isNotEmpty()) {
                searchResults = if (reset) hits else (searchResults + hits).distinctBy { it.id }
                searchHasMore = cached.optBoolean("has_more", false)
                searchExhausted = hits.isEmpty() && !searchHasMore
                searchTook = cached.optLong("took_ms", 0)
                searchLoading = false
                return
            }
        }
        searchLoading = true
        searchError = null
        viewModelScope.launch {
            try {
                // Generous budget: if the site escalates to its manual check,
                // the user solves it in-app (surfaced WebView) and that needs
                // minutes, not seconds.
                kotlinx.coroutines.withTimeout(600_000L) {
                var obj: org.json.JSONObject? = null
                var fastError: String? = null
                // Fast path: native HTTP client. The site fingerprint-checks
                // plain HTTP clients, so anything short of real results has to
                // fall through to the browser session below — including an
                // "ok" page with no cards, which is what an interstitial
                // parses to.
                try {
                    val raw = Repo.search(searchQuery, searchPage, searchExt, searchLang, searchSort)
                    val o = org.json.JSONObject(raw)
                    if (o.optBoolean("ok", false)) obj = o else fastError = o.optString("error")
                    android.util.Log.d(TAG, "search: fast p=$searchPage ok=${o.optBoolean("ok")} err=${o.optString("error").take(80)}")
                } catch (e: Exception) { android.util.Log.w(TAG, "search: fast path threw", e) }
                var webError: String? = null
                if (obj == null || (obj?.optJSONArray("results")?.length() ?: 0) == 0) {
                    // Slow path: WebView bridge (passes the site's browser check).
                    try {
                        var html = WebFetch.fetch(searchUrl(searchPage))
                        var raw = Repo.parseSearchHtml(html, searchQuery, searchPage)
                        var o = org.json.JSONObject(raw)
                        // The site occasionally serves a header-only shell with
                        // no result cards (backend reloading). One retry, like
                        // a browser reload would do.
                        if (o.optBoolean("ok", false) && o.optJSONArray("results")?.length() == 0) {
                            android.util.Log.d(TAG, "search: empty page shell — retrying once")
                            html = WebFetch.fetch(searchUrl(searchPage))
                            raw = Repo.parseSearchHtml(html, searchQuery, searchPage)
                            o = org.json.JSONObject(raw)
                        }
                        android.util.Log.d(TAG, "search: webview p=$searchPage ok=${o.optBoolean("ok")} err=${o.optString("error").take(80)}")
                        if (o.optBoolean("ok", false)) {
                            // Never replace results with an empty page.
                            if (obj == null || (o.optJSONArray("results")?.length() ?: 0) > 0) obj = o
                        } else {
                            webError = o.optString("error")
                        }
                    } catch (e: Exception) {
                        android.util.Log.w(TAG, "search: webview path threw", e)
                        webError = e.message
                    }
                }
                if (obj != null) {
                    saveSearchCache(obj)
                    val results = parseSearchResults(obj.optJSONArray("results")?.toString() ?: "[]")
                    searchResults = if (reset) results else (searchResults + results).distinctBy { it.id }
                    searchHasMore = obj.optBoolean("has_more", false)
                    searchExhausted = results.isEmpty() && !searchHasMore
                    searchTook = obj.optLong("took_ms", 0)
                    android.util.Log.d(TAG, "search: done results=${results.size} hasMore=$searchHasMore")
                } else {
                    // Only now surface an error: the browser path had its turn.
                    searchError = friendlyError(webError ?: fastError ?: "Search failed")
                }
                // An exhausted transient page shouldn't skip a whole page on retry.
                if (!reset && searchError != null && searchPage > 1) searchPage--
                }
            } catch (e: Exception) {
                android.util.Log.w(TAG, "search: failed", e)
                searchError = friendlyError(e.message ?: "Search failed")
            } finally {
                searchLoading = false
            }
        }
    }

    /** Back to the recent-searches view. */
    fun clearResults() {
        hasSearched = false
        searchResults = emptyList()
        searchError = null
        searchHasMore = false
        searchExhausted = false
        searchPage = 1
    }

    fun clearSearchHistory() {
        context.clearSearchHistory()
        refreshHistory()
    }

    fun removeSearchHistory(query: String) {
        context.removeSearchHistory(query)
        refreshHistory()
    }

    fun toggleSearchPin(query: String) {
        context.toggleSearchPin(query)
        refreshHistory()
    }

    fun loadMore() {
        if (searchLoading || searchExhausted || !searchHasMore || searchResults.isEmpty()) return
        searchPage++
        search(false)
    }

    private val bookCache = mutableMapOf<String, Book>()

    fun openBook(url: String, preview: SearchResult?) {
        bookUrl = url
        bookError = null
        bookCache[url]?.let { cached ->
            book = cached
            bookLoading = false
            return
        }
        book = null
        bookLoading = true
        viewModelScope.launch {
            var loaded: Book? = null
            var error: String? = null
            try {
                // Fast path: native HTTP client (site JSON record).
                try {
                    val o = org.json.JSONObject(Repo.book(url))
                    if (o.optBoolean("ok", false)) loaded = parseBook(o.toString())
                    else if (!isDdg(o.optString("error"))) error = friendlyError(o.optString("error"))
                } catch (_: Exception) {}
                // Slow path: the browser session, which passes the site's check.
                if (loaded == null && error == null) {
                    try {
                        val o = org.json.JSONObject(Repo.parseBookHtml(WebFetch.fetch(url), url))
                        if (o.optBoolean("ok", false)) loaded = parseBook(o.toString())
                        else error = friendlyError(o.optString("error"))
                    } catch (e: Exception) {
                        error = friendlyError(e.message)
                    }
                }
            } catch (e: Exception) {
                error = friendlyError(e.message)
            }
            if (loaded != null) bookCache[url] = loaded
            // Only the page still on screen gets this result.
            if (bookUrl == url) {
                book = loaded
                bookError = if (loaded == null) error ?: "Could not load this book." else null
                bookLoading = false
            }
        }
    }

    fun refreshLibrary() {
        viewModelScope.launch {
            libraryLoading = true
            try {
                _library.value = parseLibrary(Repo.library())
            } catch (_: Exception) {}
            libraryLoading = false
            // A bookmark may have become a downloaded book — drop it from the
            // SAVED rows now that we know which ids are in the library.
            refreshSaved()
        }
    }

    fun toggleRead(item: LibraryItem) {
        viewModelScope.launch {
            Repo.setRead(item.id, !item.read)
            refreshLibrary()
        }
    }

    fun deleteItem(item: LibraryItem, onDone: () -> Unit = {}) {
        if (AudioController.nowPlaying.value == item.id) {
            AudioController.stop()
            com.monochrome.annas.AudioPlayerService.stop(context)
        }
        viewModelScope.launch {
            try {
                if (item.uri != null) {
                    val uri = android.net.Uri.parse(item.uri)
                    try { context.contentResolver.delete(uri, null, null) } catch (_: Exception) {}
                } else if (item.localPath != null) {
                    java.io.File(item.localPath).delete()
                }
            } catch (_: Exception) {}
            context.getAudiobookUri(item.id)?.let { link ->
                try {
                    context.contentResolver.delete(android.net.Uri.parse(link), null, null)
                } catch (_: Exception) {}
            }
            context.setAudiobookUri(item.id, null)
            removeFromAudiobookQueue(item.id)
            audioLinks = context.getAudiobookLinks()
            Repo.deleteItem(item.id)
            refreshLibrary()
            onDone()
        }
    }

    /** Remove a generated audiobook but keep the book itself. */
    fun deleteAudiobook(item: LibraryItem) {
        val link = context.getAudiobookUri(item.id) ?: return
        if (AudioController.nowPlaying.value == item.id) {
            AudioController.stop()
            com.monochrome.annas.AudioPlayerService.stop(context)
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { context.contentResolver.delete(android.net.Uri.parse(link), null, null) }
        }
        context.setAudiobookUri(item.id, null)
        context.setAudioPosition(item.id, 0)
        audioLinks = context.getAudiobookLinks()
    }

    fun startDownload(book: Book, link: com.monochrome.annas.data.LinkRow?, replace: Boolean = false) {
        // Try the tap target first, then the other slow servers, then any
        // direct link: a dead mirror no longer ends the download with a
        // one-line error, it moves on to the next one automatically.
        val candidates = buildList {
            link?.url?.takeIf { it.startsWith("http") }?.let { add(it) }
            book.downloads.filter { it.kind == "slow" }.forEach { if (it.url !in this) add(it.url) }
            book.downloads.forEach { if (it.url !in this) add(it.url) }
        }
        val url = candidates.firstOrNull() ?: return
        // The book's own metadata carries the real format (e.g. "MOBI");
        // slow links don't reveal an extension, so prefer it over the label.
        val metaFormat = book.metadata.firstOrNull { it.label.equals("Format", true) }
            ?.value?.trim(' ', '.')?.lowercase().orEmpty()
        // Only trust a label suffix that is a real book format — a mirror
        // label like "libgen.li" ends in a domain, not a file type.
        val linkExt = link?.label?.substringAfterLast('.', "")?.lowercase()
            ?.takeIf { it in BOOK_FORMATS }
        val format = metaFormat.takeIf { it.isNotBlank() } ?: linkExt.orEmpty()
        val req = com.monochrome.annas.data.DownloadRequest(
            id = book.id,
            title = book.title,
            authors = book.authors,
            format = format,
            url = url,
            cover = book.cover,
            bookUrl = book.sourceUrl,
            replace = replace,
        )
        com.monochrome.annas.data.Downloads.enqueue(context, req, candidates.drop(1))
    }

    var audioLinks by mutableStateOf(context.getAudiobookLinks())
        private set
    /** Title + chapter progress of the audiobook being made, or null when idle. */
    var audiobookStatus by mutableStateOf<String?>(null)
        private set
    var audiobookProgress by mutableStateOf("")
        private set
    /** Id of the book being converted right now. */
    var audiobookCurrent by mutableStateOf<String?>(null)
        private set
    /** Books waiting their turn (not including the current one). */
    var audiobookQueue by mutableStateOf<List<LibraryItem>>(emptyList())
        private set
    private var audiobookJob: Job? = null
    private var stopCollector: Job? = null

    fun refreshAudioLinks() {
        audioLinks = context.getAudiobookLinks()
        refreshSaved(force = true)
    }

    fun isAudiobookPending(id: String): Boolean =
        audiobookCurrent == id || audiobookQueue.any { it.id == id }

    /**
     * Queue books for conversion. Tapping while another book is converting
     * adds to the queue instead of silently doing nothing.
     */
    fun audiobookify(items: List<LibraryItem>) {
        val fresh = items.filter { Reader.canNarrate(it) && !isAudiobookPending(it.id) }
        if (fresh.isEmpty()) return
        audiobookQueue = audiobookQueue + fresh
        if (audiobookJob?.isActive == true) {
            android.widget.Toast.makeText(context, "Added to the audiobook queue", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        runAudiobookQueue()
    }

    fun removeFromAudiobookQueue(id: String) {
        audiobookQueue = audiobookQueue.filterNot { it.id == id }
    }

    private fun runAudiobookQueue() {
        val wakeLock = runCatching {
            (context.getSystemService(android.os.PowerManager::class.java))
                ?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "quietarchive:audiobook")
                ?.apply { acquire(6 * 60 * 60 * 1000L) }
        }.getOrNull()
        if (stopCollector?.isActive != true) {
            stopCollector = viewModelScope.launch {
                AudiobookExportController.stop.collect { cancelAudiobookify() }
            }
        }
        AudiobookExportController.update(true, "Preparing…", "")
        com.monochrome.annas.AudiobookExportService.start(context)
        audiobookJob = viewModelScope.launch {
            var completed = 0
            try {
                while (audiobookQueue.isNotEmpty()) {
                    val item = audiobookQueue.first()
                    audiobookQueue = audiobookQueue.drop(1)
                    audiobookCurrent = item.id
                    audiobookStatus = item.title
                    audiobookProgress = "Preparing…"
                    audiobookFraction = 0f
                    val waiting = if (audiobookQueue.isEmpty()) "" else " · ${audiobookQueue.size} queued"
                    AudiobookExportController.update(true, item.title, "Preparing…$waiting")
                    try {
                        val doc = Reader.open(context, item)
                        AudioExport.export(context, doc, item.title, item.id) { chapter, total ->
                            audiobookFraction = if (total > 0) (chapter - 1).toFloat() / total else 0f
                            audiobookProgress = "Chapter $chapter of $total"
                            val queued = if (audiobookQueue.isEmpty()) "" else " · ${audiobookQueue.size} queued"
                            AudiobookExportController.update(true, item.title, audiobookProgress + queued)
                        }
                        completed++
                        audioLinks = context.getAudiobookLinks()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.widget.Toast.makeText(
                            context,
                            "${item.title}: ${e.message ?: "Could not create the audiobook"}",
                            android.widget.Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            } finally {
                wakeLock?.let { runCatching { if (it.isHeld) it.release() } }
                audioLinks = context.getAudiobookLinks()
                // A STOP followed by a new request may already own the state.
                val me = coroutineContext[Job]
                if (audiobookJob == null || audiobookJob === me) {
                    audiobookStatus = null
                    audiobookProgress = ""
                    audiobookCurrent = null
                    AudiobookExportController.update(false)
                    audiobookJob = null
                }
                if (completed > 0) {
                    android.widget.Toast.makeText(
                        context,
                        "$completed audiobook${if (completed == 1) "" else "s"} ready in Listen",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    /** Stop the current conversion and drop everything queued. */
    fun cancelAudiobookify() {
        audiobookQueue = emptyList()
        AudioExport.cancel()
        audiobookJob?.cancel()
        audiobookJob = null
        audiobookStatus = null
        audiobookProgress = ""
        audiobookCurrent = null
        AudiobookExportController.update(false)
    }

    /** Which library sub-tab is showing; kept here so BACK doesn't reset it. */
    var libraryTab by mutableStateOf(0)

    /** 0..1 progress of the audiobook being made, for determinate bars. */
    var audiobookFraction by mutableStateOf(0f)
        private set

    /** Last download error the user dismissed (survives navigation). */
    var dismissedDownloadError by mutableStateOf<String?>(null)

    /** Bumped when the user re-taps the current tab; lists scroll to the top. */
    var scrollToTop by mutableStateOf(0)
        private set
    fun requestScrollToTop() { scrollToTop++ }

    // Bookmarks that are not downloaded. Seeded from on-device metadata so
    // the SAVED tab shows real rows on the first frame after launch.
    var savedBooks by mutableStateOf(context.getSavedBookCache())
    var savedLoading by mutableStateOf(false)
        private set
    private var savedRefreshJob: Job? = null

    private fun savedBookFrom(id: String, book: Book, url: String) = SavedBook(
        id = id,
        title = book.title,
        authors = book.authors,
        cover = book.cover,
        url = url,
        meta = listOfNotNull(
            book.metadata.firstOrNull { it.label.equals("Year", true) }?.value,
            book.metadata.firstOrNull { it.label.equals("Format", true) }?.value?.trim('.')?.uppercase(),
            book.metadata.firstOrNull { it.label.equals("Language", true) }?.value?.uppercase(),
            book.metadata.firstOrNull { it.label.equals("Size", true) }?.value?.uppercase(),
        ).joinToString(" · "),
    )

    /**
     * Publish cached metadata immediately, then refresh stale/missing entries
     * in the background. A launch with a warm cache does zero network work.
     */
    fun refreshSaved(force: Boolean = false) {
        val known = context.getSavedBookCache().associateBy { it.id }.toMutableMap()
        val downloadedIds = _library.value.map { it.id }.toSet()
        val ids = context.getSavedBooks().filter { it !in downloadedIds }

        // Never show an empty list while metadata is sitting on the device.
        savedBooks = ids.mapNotNull { known[it] }

        val cacheAge = context.getSavedCacheAgeMs()
        val upToDate = !force && cacheAge < 24 * 60 * 60 * 1000L && ids.all { it in known }
        if (upToDate || (savedRefreshJob?.isActive == true && !force)) return

        savedRefreshJob?.cancel()
        savedRefreshJob = viewModelScope.launch {
            savedLoading = true
            try {
                withContext(Dispatchers.IO) {
                    ids.forEach { id ->
                        if (!force && known.containsKey(id)) return@forEach
                        val url = "${context.getBaseUrl().trimEnd('/')}/md5/$id"
                        var book: Book? = null
                        // Fast path: the native HTTP client resolves most
                        // records in milliseconds; the browser session is the
                        // fallback when the site blocks it.
                        try {
                            val o = org.json.JSONObject(Repo.book(url))
                            if (o.optBoolean("ok", false)) book = parseBook(o.toString())
                        } catch (_: Exception) {}
                        if (book == null) {
                            try {
                                val html = WebFetch.fetch(url)
                                book = parseBook(Repo.parseBookHtml(html, url))
                            } catch (_: Exception) {}
                        }
                        val resolved = book
                        if (resolved != null) {
                            known[id] = savedBookFrom(id, resolved, url)
                        } else if (!known.containsKey(id)) {
                            // Keep a usable row even when the record is offline.
                            known[id] = SavedBook(id, "Saved book", emptyList(), null, url, "")
                        }
                        context.setSavedBookCache(known.values.toList())
                        savedBooks = context.getSavedBooks()
                            .filter { it !in downloadedIds }
                            .mapNotNull { known[it] }
                    }
                }
            } finally {
                savedLoading = false
            }
        }
    }

    /** Trim the saved list and its cache to the current bookmarks. */
    fun pruneSaved() {
        val ids = context.getSavedBooks().toSet()
        savedBooks = savedBooks.filter { it.id in ids }
        context.setSavedBookCache(context.getSavedBookCache().filter { it.id in ids })
    }

    fun saveBookmark(id: String, book: Book? = null): Boolean {
        val now = context.toggleSaved(id)
        savedIds = context.getSavedBooks().toSet()
        if (now) {
            if (book != null) {
                // The book page already has all the metadata: seed the cache
                // so the SAVED tab is correct instantly, with no fetch.
                val known = context.getSavedBookCache().associateBy { it.id }.toMutableMap()
                known[id] = savedBookFrom(id, book, "${context.getBaseUrl().trimEnd('/')}/md5/$id")
                context.setSavedBookCache(known.values.toList())
                savedBooks = context.getSavedBooks().mapNotNull { known[it] }
            }
            refreshSaved(force = book == null)
        } else {
            pruneSaved()
        }
        return now
    }
    fun isBookmarked(id: String): Boolean = id in savedIds
}

private val BOOK_FORMATS = setOf(
    "epub", "pdf", "mobi", "azw", "azw3", "fb2", "djvu", "cbz", "cbr", "txt", "rtf", "doc", "docx", "lit", "mp3", "m4a", "m4b", "zip", "rar",
)
