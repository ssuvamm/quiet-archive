package com.monochrome.annas.ui

import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.monochrome.annas.AudioPlayerService
import com.monochrome.annas.data.AudioController
import com.monochrome.annas.data.LibraryItem
import com.monochrome.annas.data.addAudioBookmark
import com.monochrome.annas.data.getAudioBookmarks
import com.monochrome.annas.data.getAudioPosition
import com.monochrome.annas.data.removeAudioBookmark
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Which timed sleep option is running, so its row can show the check. */
private object SleepChoice { var minutes = 0 }

private val SPEEDS = listOf(0.75f, 0.8f, 1.0f, 1.1f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f)

/** Full audiobook player. Playback lives in a service, so it keeps going after you leave. */
@Composable
fun AudioScreen(
    item: LibraryItem,
    sourceUri: String? = null,
    vm: AppViewModel,
    onRead: (() -> Unit)?,
    onBack: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val bookId = item.id
    val playing by AudioController.playing.collectAsState()
    val position by AudioController.position.collectAsState()
    val duration by AudioController.duration.collectAsState()
    val speed by AudioController.speed.collectAsState()
    val sleepUntil by AudioController.sleepUntil.collectAsState()
    val error by AudioController.error.collectAsState()
    // Re-reads the sleep countdown even while paused.
    var sleepTick by remember { mutableStateOf(0L) }
    LaunchedEffect(sleepUntil) {
        while (sleepUntil in 1 until Long.MAX_VALUE) { delay(15_000); sleepTick++ }
    }
    val sleepNow = remember(sleepTick, sleepUntil) { System.currentTimeMillis() }
    var speedOpen by remember { mutableStateOf(false) }
    var sleepOpen by remember { mutableStateOf(false) }
    var marksOpen by remember { mutableStateOf(false) }
    var bookmarks by remember(bookId) { mutableStateOf(context.getAudioBookmarks(bookId)) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    val source = sourceUri ?: vm.audioLinks[bookId] ?: item.uri ?: item.localPath
    // The explanatory footer is only shown the first few times.
    val showHint = remember {
        val prefs = context.getSharedPreferences("annas", android.content.Context.MODE_PRIVATE)
        val seen = prefs.getInt("player_hint_seen", 0)
        prefs.edit().putInt("player_hint_seen", seen + 1).apply()
        seen < 3
    }

    LaunchedEffect(bookId, sourceUri) {
        if (source.isNullOrBlank()) return@LaunchedEffect
        AudioController.start(context, source, bookId, item.title, context.getAudioPosition(bookId).toInt())
        AudioPlayerService.start(context)
    }

    // Keep the slider moving while the shared player runs.
    LaunchedEffect(Unit) {
        while (true) {
            AudioController.poll()
            delay(300)
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(MonoIcons.Back, contentDescription = "Back", tint = MaterialTheme.colorScheme.onSurface) }
            Spacer(Modifier.weight(1f))
            MonoLabel("NOW PLAYING")
            Spacer(Modifier.weight(1f))
            // Stopping unloads the book and its notification, so it lives in a
            // menu rather than next to BACK (which keeps playback going).
            Box {
                IconButton(onClick = { menuOpen = true }) { Icon(MonoIcons.More, contentDescription = "More options", tint = MaterialTheme.colorScheme.onSurface) }
                androidx.compose.material3.DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    MenuEntry("Stop and close player") {
                        menuOpen = false
                        AudioController.stop()
                        AudioPlayerService.stop(context)
                        onBack()
                    }
                }
            }
        }

        val scroll = rememberScrollState()
        // A divider appears under the top bar once content scrolls beneath it.
        if (scroll.value > 0) Hairline()
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(8.dp))
            CoverImage(item.cover, 168.dp, 240.dp)
            Spacer(Modifier.height(18.dp))
            Text(item.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            if (item.authors.isNotEmpty()) {
                Text(
                    item.authors.joinToString(", "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(18.dp))

            val problem = error ?: if (source.isNullOrBlank()) "The audio file for this book is missing. Make the audiobook again from the book page." else null
            if (problem != null) {
                ErrorBanner(
                    problem,
                    onRetry = if (source.isNullOrBlank()) null else ({
                        AudioController.stop()
                        AudioController.start(context, source, bookId, item.title, context.getAudioPosition(bookId).toInt())
                        AudioPlayerService.start(context)
                    }),
                    label = "CAN'T PLAY",
                )
                Spacer(Modifier.height(12.dp))
            }
            val loading = duration == 0 && problem == null
            if (loading) {
                MonoLabel("Opening audiobook…")
                Spacer(Modifier.height(4.dp))
            }

            val shown = dragging?.let { (it * duration).roundToInt() } ?: position
            Slider(
                modifier = Modifier.semantics {
                    contentDescription = "Playback position"
                    stateDescription = "${formatTime(shown)} of ${formatTime(duration)}"
                },
                value = if (duration > 0) (shown.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                onValueChange = { dragging = it },
                onValueChangeFinished = {
                    dragging?.let { AudioController.seek((it * duration).roundToInt()) }
                    dragging = null
                },
                enabled = duration > 0,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant,
                ),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MonoLabel(formatTime(shown))
                if (duration > 0) {
                    // Time left at the current speed, like other audiobook apps.
                    MonoLabel("${formatTime(((duration - shown) / speed).roundToInt())} left")
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val ready = duration > 0
                SkipButton("−30", "Back 30 seconds", ready) { AudioController.skip(-30_000) }
                SkipButton("−15", "Back 15 seconds", ready) { AudioController.skip(-15_000) }
                Box(
                    Modifier.size(72.dp)
                        .alpha(if (duration > 0 || loading) 1f else 0.4f)
                        .background(MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.CircleShape)
                        .clickable(enabled = duration > 0, role = androidx.compose.ui.semantics.Role.Button) { AudioController.toggle() }
                        .semantics(mergeDescendants = true) {
                            contentDescription = when {
                                loading -> "Opening audiobook"
                                playing -> "Pause"
                                else -> "Play"
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (loading) {
                        androidx.compose.material3.CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(28.dp),
                        )
                    } else Icon(
                        if (playing) MonoIcons.Pause else MonoIcons.Play,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(32.dp),
                    )
                }
                SkipButton("+15", "Forward 15 seconds", ready) { AudioController.skip(15_000) }
                SkipButton("+30", "Forward 30 seconds", ready) { AudioController.skip(30_000) }
            }

            Spacer(Modifier.height(20.dp))
            androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 2) {
                GhostButton("SPEED ${formatSpeedValue(speed)}", { speedOpen = true }, modifier = Modifier.weight(1f), selected = speed != 1f)
                GhostButton(
                    when {
                        sleepUntil == Long.MAX_VALUE -> "SLEEP · END"
                        sleepUntil > 0 -> "SLEEP · ${((sleepUntil - sleepNow) / 60000 + 1).coerceAtLeast(1)}M"
                        else -> "SLEEP TIMER"
                    },
                    { sleepOpen = true },
                    modifier = Modifier.weight(1f),
                    selected = sleepUntil > 0,
                )
            }
            Spacer(Modifier.height(8.dp))
            androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 2) {
                GhostButton("BOOKMARK", {
                    context.addAudioBookmark(bookId, position.toLong(), "Bookmark ${bookmarks.size + 1}")
                    bookmarks = context.getAudioBookmarks(bookId)
                    android.widget.Toast.makeText(context, "Bookmarked at ${formatTime(position)}", android.widget.Toast.LENGTH_SHORT).show()
                }, modifier = Modifier.weight(1f), enabled = duration > 0)
                GhostButton(if (bookmarks.isEmpty()) "MARKS" else "MARKS · ${bookmarks.size}", { marksOpen = true }, modifier = Modifier.weight(1f))
            }
            if (onRead != null) {
                Spacer(Modifier.height(8.dp))
                GhostButton("READ THE BOOK", onRead, modifier = Modifier.fillMaxWidth(), icon = MonoIcons.Book)
            }
            Spacer(Modifier.height(14.dp))
            if (showHint) Text(
                "Keeps playing when you leave this screen or lock the phone. Your place, speed and bookmarks are remembered.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (speedOpen) {
        AlertDialog(
            onDismissRequest = { speedOpen = false },
            title = { Text("Playback speed", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SPEEDS.forEach { value ->
                        ChoiceItem(formatSpeedValue(value) + if (value == 1f) "  (normal)" else "", value == speed) {
                            AudioController.setSpeed(value)
                            speedOpen = false
                        }
                    }
                }
            },
            confirmButton = { SmallAction("CLOSE") { speedOpen = false } },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    if (sleepOpen) {
        AlertDialog(
            onDismissRequest = { sleepOpen = false },
            title = { Text("Sleep timer", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ChoiceItem("Off", sleepUntil == 0L) { AudioController.setSleepUntil(0); sleepOpen = false }
                    listOf(5, 10, 15, 30, 45, 60, 90).forEach { minutes ->
                        ChoiceItem("$minutes minutes", sleepUntil in 1 until Long.MAX_VALUE && SleepChoice.minutes == minutes) {
                            SleepChoice.minutes = minutes
                            AudioController.setSleepUntil(System.currentTimeMillis() + minutes * 60_000L)
                            sleepOpen = false
                        }
                    }
                    ChoiceItem("At the end of the book", sleepUntil == Long.MAX_VALUE) {
                        AudioController.setSleepUntil(Long.MAX_VALUE)
                        sleepOpen = false
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Playback fades out gently over the last 15 seconds.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { SmallAction("CLOSE") { sleepOpen = false } },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    if (marksOpen) {
        AlertDialog(
            onDismissRequest = { marksOpen = false },
            title = { Text("Bookmarks", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (bookmarks.isEmpty()) {
                        Text("No bookmarks yet. Tap BOOKMARK while listening to mark a moment you want to come back to.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        bookmarks.toSortedMap().entries.forEachIndexed { index, (pos, label) ->
                            // Older bookmarks stored the time as their label.
                            val name = if (label.contains(':')) "Bookmark ${index + 1}" else label
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClickLabel = "Jump to $name") {
                                    AudioController.seek(pos.toInt())
                                    marksOpen = false
                                },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(name, style = MaterialTheme.typography.bodyMedium)
                                    MonoLabel(formatTime(pos.toInt()))
                                }
                                IconButton(onClick = {
                                    context.removeAudioBookmark(bookId, pos)
                                    bookmarks = context.getAudioBookmarks(bookId)
                                }) { Icon(MonoIcons.Close, contentDescription = "Delete $name", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp)) }
                            }
                            Hairline()
                        }
                    }
                }
            },
            confirmButton = { SmallAction("CLOSE") { marksOpen = false } },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }
}

private fun formatTime(ms: Int): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%d:%02d", m, s)
}

@Composable
private fun SkipButton(label: String, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(56.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

private fun formatSpeedValue(v: Float): String =
    if (v == v.toInt().toFloat()) "${v.toInt()}×" else "${v}×"
