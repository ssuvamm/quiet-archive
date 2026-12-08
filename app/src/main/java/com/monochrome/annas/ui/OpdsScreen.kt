package com.monochrome.annas.ui

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.layout.heightIn
import android.util.Xml
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.monochrome.annas.data.WebFetch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader

/** One catalog entry: a book to download ([link]) or a section to browse ([nav]). */
data class OpdsEntry(val title: String, val author: String, val link: String, val nav: String = "")

/** Minimal OPDS/Atom feed browser for Calibre and similar catalogs. */
@Composable
fun OpdsScreen(feedUrl: String, onBack: () -> Unit, onOpen: (String) -> Unit, onBrowse: (String) -> Unit = {}) {
    var entries by remember { mutableStateOf<List<OpdsEntry>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }

    var attempt by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0) }
    LaunchedEffect(feedUrl, attempt) {
        error = null
        loading = true
        try {
            val xml = withContext(Dispatchers.IO) { WebFetch.fetch(feedUrl, 30_000L) }
            entries = parseOpds(xml, feedUrl)

        } catch (e: Exception) {
            android.util.Log.w("Opds", "load failed", e)
            error = "Couldn't open this catalog. Check the address and that the server is reachable from this phone."
        } finally {
            loading = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        // Same top-bar inset as the book page and the player.
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(MonoIcons.Back, contentDescription = "Back", tint = MaterialTheme.colorScheme.onSurface) }
            Column(Modifier.weight(1f)) {
                MonoLabel("OPDS CATALOG")
                Text(feedUrl, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        when {
            error != null -> ErrorBanner(error!!, onRetry = { attempt++ })
            loading -> LoadingRows("Opening catalog…")
            entries.isEmpty() -> EmptyState("Nothing here", "This catalog page has no books or sections.")
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(entries) { entry ->
                    val action: (() -> Unit)? = when {
                        entry.link.isNotBlank() -> ({ onOpen(entry.link) })
                        entry.nav.isNotBlank() -> ({ onBrowse(entry.nav) })
                        else -> null
                    }
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .then(if (action != null) Modifier.clickable { action() } else Modifier)
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (entry.author.isNotBlank()) MonoLabel(entry.author, maxLines = 2)
                        }
                        when {
                            // The file opens in another app (browser or reader), so say so.
                            entry.link.isNotBlank() -> Row(verticalAlignment = Alignment.CenterVertically) {
                                MonoLabel("OPEN")
                                Spacer(Modifier.width(6.dp))
                                Icon(MonoIcons.Open, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                            }
                            entry.nav.isNotBlank() -> Icon(MonoIcons.ChevronDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp).rotate(-90f))
                        }
                    }
                    Hairline()
                }
            }
        }
        }
    }
}

/** Catalog links are often relative ("/opds/books/1"); make them absolute. */
private fun resolve(base: String, href: String): String =
    if (href.isBlank()) "" else runCatching { java.net.URL(java.net.URL(base), href).toString() }.getOrDefault(href)

private fun parseOpds(xml: String, base: String): List<OpdsEntry> {
    val parser = Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
    parser.setInput(StringReader(xml))
    val out = mutableListOf<OpdsEntry>()
    var inEntry = false
    var inTitle = false
    var inAuthor = false
    var title = ""
    var author = ""
    var link = ""
    var nav = ""
    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
        when (event) {
            XmlPullParser.START_TAG -> when (parser.name.substringAfter(':').lowercase()) {
                "entry" -> { inEntry = true; title = ""; author = ""; link = ""; nav = "" }
                "title" -> if (inEntry) inTitle = true
                "author" -> if (inEntry) inAuthor = true
                "name" -> if (inEntry && inAuthor) inAuthor = true
                "link" -> if (inEntry) {
                    val rel = parser.getAttributeValue(null, "rel").orEmpty()
                    val type = parser.getAttributeValue(null, "type").orEmpty()
                    val href = resolve(base, parser.getAttributeValue(null, "href").orEmpty())
                    if (link.isBlank() && (rel.contains("acquisition") || href.contains("/download") || href.endsWith(".epub") || href.endsWith(".pdf"))) {
                        link = href
                    } else if (nav.isBlank() && (rel.contains("subsection") || type.contains("kind=navigation") || type.contains("kind=acquisition") || (rel.isBlank() || rel == "alternate") && type.contains("atom+xml"))) {
                        nav = href
                    }
                }
            }
            XmlPullParser.TEXT -> {
                val text = parser.text.orEmpty().trim()
                if (inEntry && text.isNotBlank()) {
                    if (inTitle) title += text
                    else if (inAuthor) author += text
                }
            }
            XmlPullParser.END_TAG -> when (parser.name.substringAfter(':').lowercase()) {
                "title" -> inTitle = false
                "author" -> inAuthor = false
                "entry" -> {
                    inEntry = false
                    if (title.isNotBlank()) out.add(OpdsEntry(title.trim(), author.trim(), link, nav))
                }
            }
        }
        event = parser.next()
    }
    return out
}
