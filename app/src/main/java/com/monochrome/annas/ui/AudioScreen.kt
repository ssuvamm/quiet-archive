package com.monochrome.annas.ui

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
import com.monochrome.annas.AudioPlayerService
import com.monochrome.annas.data.AudioController
import com.monochrome.annas.data.LibraryItem
import com.monochrome.annas.data.addAudioBookmark
import com.monochrome.annas.data.getAudioBookmarks
import com.monochrome.annas.data.getAudioPosition
import com.monochrome.annas.data.removeAudioBookmark
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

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
    var speedOpen by remember { mutableStateOf(false) }
    var sleepOpen by remember { mutableStateOf(false) }
    var marksOpen by remember { mutableStateOf(false) }
    var bookmarks by remember(bookId) { mutableStateOf(context.getAudioBookmarks(bookId)) }
    var dragging by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(bookId, sourceUri) {
        val source = sourceUri ?: vm.audioLinks[bookId] ?: item.uri ?: item.localPath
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

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(MonoIcons.Back, contentDescription = "Back", tint = MaterialTheme.colorScheme.onSurface) }
            Spacer(Modifier.weight(1f))
            MonoLabel("NOW PLAYING")
            Spacer(Modifier.weight(1f))
            // Stop unloads the book (and its notification); BACK keeps it playing.
            TextButton(onClick = {
                AudioController.stop()
                AudioPlayerService.stop(context)
                onBack()
            }) { Text("STOP", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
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

            if (error != null) {
                ErrorBanner(error!!, onRetry = null, label = "CAN'T PLAY")
                Spacer(Modifier.height(12.dp))
            }

            val shown = dragging?.let { (it * duration).roundToInt() } ?: position
            Slider(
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
                SkipButton("−30") { AudioController.skip(-30_000) }
                SkipButton("−15") { AudioController.skip(-15_000) }
                Box(
                    Modifier.size(72.dp)
                        .background(MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.CircleShape)
                        .clickable(enabled = duration > 0) { AudioController.toggle() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (playing) MonoIcons.Pause else MonoIcons.Play,
                        contentDescription = if (playing) "Pause" else "Play",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(32.dp),
                    )
                }
                SkipButton("+15") { AudioController.skip(15_000) }
                SkipButton("+30") { AudioController.skip(30_000) }
            }

            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton("SPEED ${formatSpeedValue(speed)}", { speedOpen = true }, modifier = Modifier.weight(1f), selected = speed != 1f)
                GhostButton(
                    when {
                        sleepUntil == Long.MAX_VALUE -> "SLEEP · END"
                        sleepUntil > 0 -> "SLEEP · ${((sleepUntil - System.currentTimeMillis()) / 60000 + 1).coerceAtLeast(1)}M"
                        else -> "SLEEP TIMER"
                    },
                    { sleepOpen = true },
                    modifier = Modifier.weight(1f),
                    selected = sleepUntil > 0,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton("ADD BOOKMARK", {
                    context.addAudioBookmark(bookId, position.toLong(), formatTime(position))
                    bookmarks = context.getAudioBookmarks(bookId)
                    android.widget.Toast.makeText(context, "Bookmarked at ${formatTime(position)}", android.widget.Toast.LENGTH_SHORT).show()
                }, modifier = Modifier.weight(1f), enabled = duration > 0)
                GhostButton("BOOKMARKS (${bookmarks.size})", { marksOpen = true }, modifier = Modifier.weight(1f))
            }
            if (onRead != null) {
                Spacer(Modifier.height(8.dp))
                GhostButton("READ THE BOOK", onRead, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(14.dp))
            Text(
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
                Column {
                    SPEEDS.forEach { value ->
                        Text(
                            formatSpeedValue(value),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (value == speed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clickable {
                                AudioController.setSpeed(value)
                                speedOpen = false
                            },
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { speedOpen = false }) { Text("CLOSE") } },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    if (sleepOpen) {
        AlertDialog(
            onDismissRequest = { sleepOpen = false },
            title = { Text("Sleep timer", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column {
                    if (sleepUntil > 0) {
                        Text(
                            "Turn off sleep timer",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clickable {
                                AudioController.setSleepUntil(0)
                                sleepOpen = false
                            },
                        )
                    }
                    listOf(5, 10, 15, 30, 45, 60, 90).forEach { minutes ->
                        Text(
                            "$minutes minutes",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clickable {
                                AudioController.setSleepUntil(System.currentTimeMillis() + minutes * 60_000L)
                                sleepOpen = false
                            },
                        )
                    }
                    Text(
                        "At the end of the book",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clickable {
                            AudioController.setSleepUntil(Long.MAX_VALUE)
                            sleepOpen = false
                        },
                    )
                }
            },
            confirmButton = { TextButton(onClick = { sleepOpen = false }) { Text("CLOSE") } },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    if (marksOpen) {
        AlertDialog(
            onDismissRequest = { marksOpen = false },
            title = { Text("Bookmarks", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column {
                    if (bookmarks.isEmpty()) {
                        Text("No bookmarks yet. Tap ADD BOOKMARK while listening.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        bookmarks.toSortedMap().forEach { (pos, label) ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "$label  ·  ${formatTime(pos.toInt())}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f).clickable {
                                        AudioController.seek(pos.toInt())
                                        marksOpen = false
                                    },
                                )
                                TextButton(onClick = {
                                    context.removeAudioBookmark(bookId, pos)
                                    bookmarks = context.getAudioBookmarks(bookId)
                                }) { Text("REMOVE") }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { marksOpen = false }) { Text("CLOSE") } },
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
private fun SkipButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(56.dp).clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

private fun formatSpeedValue(v: Float): String =
    if (v == v.toInt().toFloat()) "${v.toInt()}×" else "${v}×"
