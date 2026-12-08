package com.monochrome.annas.ui

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.selection.selectable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.viewmodel.compose.viewModel
import com.monochrome.annas.data.AudioController
import com.monochrome.annas.data.Downloads
import com.monochrome.annas.data.LibraryItem
import com.monochrome.annas.data.Reader
import com.monochrome.annas.data.SearchResult
import com.monochrome.annas.ui.theme.AnnasTheme
import kotlinx.coroutines.flow.collectLatest

/** The splash is a cold-start thing only; warm starts go straight to the library. */
private object SplashState { var shown = false }

sealed class Screen {
    // Top-level tabs.
    data object Library : Screen()
    data object Listen : Screen()
    data object Search : Screen()
    data object Settings : Screen()

    // Pushed screens.
    data class Book(val url: String, val preview: SearchResult?) : Screen()
    data class Opds(val url: String) : Screen()
    data class Reader(val item: LibraryItem) : Screen()
    data class Audio(val item: LibraryItem, val uri: String? = null) : Screen()

    /** Stable key for remembering each screen's scroll/tab state across BACK. */
    val key: String
        get() = when (this) {
            is Book -> "book:$url"
            is Opds -> "opds:$url"
            is Reader -> "reader:${item.id}"
            is Audio -> "audio:${item.id}"
            else -> this::class.simpleName.orEmpty()
        }

    val isTab: Boolean get() = this is Library || this is Listen || this is Search || this is Settings
}

@Composable
fun AppRoot(onboarding: Boolean, onOnboarded: () -> Unit) {
    val mode by com.monochrome.annas.data.ThemeController.mode.collectAsState()
    val dark = when (mode) {
        "light" -> false
        "dark" -> true
        else -> androidx.compose.foundation.isSystemInDarkTheme()
    }
    AnnasTheme(dark = dark) {
        if (onboarding) {
            OnboardingScreen(onFinish = onOnboarded)
        } else {
            var showSplash by remember { mutableStateOf(!SplashState.shown) }
            LaunchedEffect(Unit) {
                if (showSplash) {
                    kotlinx.coroutines.delay(900)
                    showSplash = false
                }
                SplashState.shown = true
            }
            androidx.compose.animation.Crossfade(targetState = showSplash, animationSpec = androidx.compose.animation.core.tween(350), label = "splash") { splash ->
                if (splash) Splash() else MainApp()
            }
        }
    }
}

@Composable
private fun Splash() {
    SystemBarIcons(lightBackground = false)
    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            LogoMark(size = 96.dp)
            Spacer(Modifier.height(20.dp))
            Text("Quiet Archive", style = MaterialTheme.typography.displayMedium, color = androidx.compose.ui.graphics.Color.White)
        }
    }
}

@Composable
fun MainApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val vm: AppViewModel = viewModel()
    // Real back stack: every push remembers where it came from, so BACK never
    // skips screens. Each screen's scroll/tab state is kept while it is on the
    // stack, so coming back lands exactly where you left.
    val stack = remember { androidx.compose.runtime.mutableStateListOf<Screen>(Screen.Library) }
    val screen = stack.last()
    val stateHolder = rememberSaveableStateHolder()
    // Plain (non-snapshot) flag read once by the next screen transition.
    val tabSwitchFlag = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val library by vm.library.collectAsState()
    val nowPlaying by AudioController.nowPlaying.collectAsState()

    fun pop() {
        val removed = stack.removeAt(stack.lastIndex)
        if (stack.none { it.key == removed.key }) stateHolder.removeState(removed.key)
    }

    fun back() {
        when {
            stack.size > 1 -> pop()
            // Other tabs step back to the library first, like most apps.
            screen != Screen.Library -> { stack.clear(); stack.add(Screen.Library) }
            // At the root, go to the background instead of closing.
            else -> (context as? android.app.Activity)?.moveTaskToBack(true)
        }
    }

    fun navigate(next: Screen) {
        val existing = stack.indexOfLast { it.key == next.key }
        when {
            existing == stack.lastIndex -> Unit
            // Going to a screen already in the stack (e.g. Reader ⇄ Player)
            // returns to it instead of piling up duplicates.
            existing >= 0 -> while (stack.size > existing + 1) pop()
            else -> stack.add(next)
        }
    }

    fun selectTab(tab: Screen) {
        tabSwitchFlag.set(true)
        stack.toList().filter { !it.isTab }.forEach { stateHolder.removeState(it.key) }
        stack.clear()
        stack.add(tab)
    }

    /** Opens whatever the item is: audio in the player, books in the reader. */
    fun openItem(item: LibraryItem) {
        when {
            Reader.isAudio(item) -> navigate(Screen.Audio(item))
            Reader.isReadable(item) -> navigate(Screen.Reader(item))
            else -> com.monochrome.annas.util.openItem(context, item)
        }
    }

    /** Plays a book's audiobook (or the audio file itself). */
    fun listen(item: LibraryItem) {
        when {
            Reader.isAudio(item) -> navigate(Screen.Audio(item))
            vm.audioLinks[item.id] != null -> navigate(Screen.Audio(item, vm.audioLinks[item.id]))
        }
    }

    BackHandler { back() }
    // While the site's check is on screen, Back closes it instead of moving
    // the app underneath.
    BackHandler(enabled = vm.verificationRequired) { com.monochrome.annas.data.WebFetch.cancelVerification() }

    LaunchedEffect(Unit) {
        vm.refreshLibrary()
        Downloads.ensurePoller(context)
        Downloads.saved.collectLatest { vm.refreshLibrary() }
    }

    val immersive = screen is Screen.Reader || screen is Screen.Audio
    val playingItem = nowPlaying?.let { id -> library.firstOrNull { it.id == id } }
    // Keeps the mini player's content while it animates out.
    var lastPlaying by remember { mutableStateOf<LibraryItem?>(null) }
    if (playingItem != null) lastPlaying = playingItem

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Reader and player paint their own background under the system bars.
        contentWindowInsets = if (immersive) androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0) else androidx.compose.material3.ScaffoldDefaults.contentWindowInsets,
        bottomBar = {
            if (!immersive) {
                Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).navigationBarsPadding()) {
                    ActivityStrip(vm, showAudiobook = stack.first() != Screen.Listen || stack.size > 1)
                    androidx.compose.animation.AnimatedVisibility(
                        visible = playingItem != null,
                        enter = androidx.compose.animation.expandVertically() + fadeIn(),
                        exit = androidx.compose.animation.shrinkVertically() + fadeOut(),
                    ) {
                        val item = playingItem ?: lastPlaying
                        if (item != null) MiniPlayer(item, onOpen = { navigate(Screen.Audio(item, AudioController.source)) })
                    }
                    Hairline()
                    BottomBar(current = stack.first(), onSelect = { target ->
                        if (stack.first() == target) {
                            // Tapping the current tab returns to its top.
                            when {
                                stack.size > 1 -> while (stack.size > 1) pop()
                                target == Screen.Library && vm.libraryTab != 0 -> vm.libraryTab = 0
                                else -> vm.requestScrollToTop()
                            }
                        } else {
                            selectTab(target)
                        }
                    })
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            AnimatedContent(
                targetState = screen,
                transitionSpec = {
                    // A tab switch (even from deep inside another tab) is a
                    // crossfade, never a sideways pop.
                    if (tabSwitchFlag.getAndSet(false) && targetState.isTab) {
                        return@AnimatedContent fadeIn(androidx.compose.animation.core.tween(180)) togetherWith fadeOut(androidx.compose.animation.core.tween(120))
                    }
                    val pushing = !targetState.isTab && (initialState.isTab || stack.size > 1 && stack.last() == targetState)
                    val popping = !initialState.isTab && stack.none { it.key == initialState.key }
                    when {
                        pushing && !popping -> (androidx.compose.animation.slideInHorizontally { it / 4 } + fadeIn()) togetherWith
                            (androidx.compose.animation.slideOutHorizontally { -it / 8 } + fadeOut())
                        popping -> (androidx.compose.animation.slideInHorizontally { -it / 8 } + fadeIn()) togetherWith
                            (androidx.compose.animation.slideOutHorizontally { it / 4 } + fadeOut())
                        else -> fadeIn(androidx.compose.animation.core.tween(180)) togetherWith fadeOut(androidx.compose.animation.core.tween(120))
                    }
                },
                label = "screen",
            ) { s ->
                stateHolder.SaveableStateProvider(s.key) {
                    when (s) {
                        is Screen.Library -> LibraryScreen(
                            vm = vm,
                            onOpen = { openItem(it) },
                            onOpenBook = { url -> navigate(Screen.Book(url, null)) },
                            onListen = { listen(it) },
                            onFindBooks = { selectTab(Screen.Search) },
                        )
                        is Screen.Listen -> ListenScreen(
                            vm = vm,
                            onListen = { listen(it) },
                            onFindBooks = { selectTab(Screen.Search) },
                            onOpenBook = { url -> navigate(Screen.Book(url, null)) },
                        )
                        is Screen.Search -> SearchScreen(
                            vm = vm,
                            onOpenBook = { url, preview -> navigate(Screen.Book(url, preview)) },
                        )
                        is Screen.Settings -> SettingsScreen(vm = vm, onOpenOpds = { url -> navigate(Screen.Opds(url)) })
                        is Screen.Book -> BookScreen(
                            url = s.url,
                            preview = s.preview,
                            vm = vm,
                            onBack = { back() },
                            onRead = { openItem(it) },
                            onListen = { listen(it) },
                        )
                        is Screen.Opds -> OpdsScreen(
                            feedUrl = s.url,
                            onBack = { back() },
                            onOpen = { url ->
                                try {
                                    context.startActivity(
                                        android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                } catch (_: Exception) {
                                    android.widget.Toast.makeText(context, "No app on this phone can open that link.", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            },
                            onBrowse = { url -> navigate(Screen.Opds(url)) },
                        )
                        is Screen.Reader -> ReaderScreen(
                            item = s.item,
                            vm = vm,
                            onListen = { listen(s.item) },
                            onBack = { back() },
                        )
                        is Screen.Audio -> AudioScreen(
                            item = s.item,
                            sourceUri = s.uri,
                            vm = vm,
                            onRead = if (!Reader.isAudio(s.item) && Reader.isReadable(s.item)) {
                                { navigate(Screen.Reader(s.item)) }
                            } else null,
                            onBack = { back() },
                        )
                    }
                }
            }
        }
    }
}

/**
 * One place for everything running in the background: the active download
 * (or the last failure) and audiobook creation. It sits above the tab bar so
 * it never covers the list you are looking at.
 */
@Composable
private fun ActivityStrip(vm: AppViewModel, showAudiobook: Boolean) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val downloads by Downloads.tasks.collectAsState()
    val activeStates = setOf("queued", "downloading", "waiting", "saving")
    val active = downloads.filter { it.state in activeStates }
    val failed = downloads
        .filter { it.state == "error" && !it.error.isNullOrBlank() }
        .maxByOrNull { it.createdAt }
    val current = active.firstOrNull { it.state == "downloading" } ?: active.firstOrNull()
    if (current != null) {
        StripRow(
            title = current.title + if (active.size > 1) "  (+${active.size - 1} more)" else "",
            detail = downloadStateLabel(current),
            progress = if (current.state == "downloading" && current.total > 0) current.received.toFloat() / current.total else null,
            action = "CANCEL",
            onAction = { Downloads.cancel(context, current.id) },
        )
    } else if (failed != null && vm.dismissedDownloadError != failed.id) {
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Download failed · ${failed.title}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    vm.friendlyError(failed.error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            SmallAction("TRY AGAIN") { Downloads.retry(context, failed.id) }
            IconButton(onClick = { vm.dismissedDownloadError = failed.id }) {
                Icon(MonoIcons.Close, contentDescription = "Dismiss", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
            }
        }
    }

    if (showAudiobook) vm.audiobookStatus?.let { title ->
        val queued = vm.audiobookQueue.size
        StripRow(
            title = "Making audiobook · $title",
            detail = vm.audiobookProgress + if (queued > 0) "  ·  $queued queued" else "",
            progress = vm.audiobookFraction.takeIf { it > 0f },
            action = "STOP",
            onAction = { vm.cancelAudiobookify() },
        )
    }
}

@Composable
private fun StripRow(title: String, detail: String, progress: Float?, action: String, onAction: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
        if (progress != null) {
            androidx.compose.material3.LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.outlineVariant,
            )
        } else {
            androidx.compose.material3.LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.outlineVariant,
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (detail.isNotBlank()) {
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            SmallAction(action, onClick = onAction)
        }
    }
}

/** Compact now-playing bar shown on every tab while an audiobook is loaded. */
@Composable
private fun MiniPlayer(item: LibraryItem, onOpen: () -> Unit) {
    val playing by AudioController.playing.collectAsState()
    val position by AudioController.position.collectAsState()
    val duration by AudioController.duration.collectAsState()
    LaunchedEffect(playing) {
        while (playing) {
            AudioController.poll()
            kotlinx.coroutines.delay(1000)
        }
    }
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).clickable { onOpen() }) {
        androidx.compose.material3.LinearProgressIndicator(
            progress = { if (duration > 0) position.toFloat() / duration else 0f },
            modifier = Modifier.fillMaxWidth().height(2.dp),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.outlineVariant,
        )
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverImage(item.cover, 32.dp, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                MonoLabel(if (playing) "Playing" else "Paused")
            }
            IconButton(
                onClick = { AudioController.skip(-15_000) },
                modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "Back 15 seconds" },
            ) { Text("−15", style = MaterialTheme.typography.labelLarge) }
            IconButton(onClick = { AudioController.toggle() }) {
                Icon(if (playing) MonoIcons.Pause else MonoIcons.Play, contentDescription = if (playing) "Pause" else "Play", tint = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
fun BottomBar(current: Screen, onSelect: (Screen) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BottomItem(MonoIcons.Library, "LIBRARY", current is Screen.Library, Modifier.weight(1f)) { onSelect(Screen.Library) }
        BottomItem(MonoIcons.Headphones, "LISTEN", current is Screen.Listen, Modifier.weight(1f)) { onSelect(Screen.Listen) }
        BottomItem(MonoIcons.Search, "SEARCH", current is Screen.Search, Modifier.weight(1f)) { onSelect(Screen.Search) }
        BottomItem(MonoIcons.Settings, "SETTINGS", current is Screen.Settings, Modifier.weight(1f)) { onSelect(Screen.Settings) }
    }
}

@Composable
fun BottomItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .selectable(selected = selected, role = androidx.compose.ui.semantics.Role.Tab, onClick = onClick)
            .padding(vertical = 6.dp),
    ) {
        // The label already names the tab; the icon stays silent for TalkBack.
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(3.dp))
        // Tab names never truncate: they may shrink a little at huge font sizes.
        FitText(label, style = MaterialTheme.typography.labelMedium, color = tint)
    }
}

fun downloadStateLabel(task: com.monochrome.annas.data.DownloadProgress): String = when (task.state) {
    "queued" -> "Starting…"
    "waiting" -> task.error ?: "Waiting for the site…"
    "saving" -> "Saving to your phone…"
    else -> {
        val percent = if (task.total > 0) task.received * 100 / task.total else 0
        val size = if (task.total > 0) "  ·  ${formatBytes(task.received)} of ${formatBytes(task.total)}" else ""
        "$percent%$size  ${formatSpeed(task.speed)}".trim()
    }
}
