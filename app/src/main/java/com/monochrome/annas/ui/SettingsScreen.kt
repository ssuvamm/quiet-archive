package com.monochrome.annas.ui

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.systemBarsPadding
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.monochrome.annas.data.*

/**
 * Donation details — the same configuration as the author's other apps
 * (OnePair, Prism TV). PayPal uses a standard checkout link (the PayPal
 * "Donate" flow is not available in every country) and UPI covers India.
 * Both rows can copy the address, so the ID is available even when no
 * browser or UPI app is installed.
 */
private const val DONATE_PAYPAL_EMAIL = "ssuvamm@gmail.com"
private const val DONATE_PAYPAL_URL =
    "https://www.paypal.com/cgi-bin/webscr?cmd=_xclick&business=ssuvamm%40gmail.com&item_name=Support+Quiet+Archive&currency_code=USD"
private const val DONATE_UPI_ID = "ssuvamm@oksbi"
private const val DONATE_UPI_URL =
    "upi://pay?pa=ssuvamm@oksbi&pn=Quiet%20Archive&tn=Support%20Quiet%20Archive&cu=INR"

@Composable
private fun DonateRow(title: String, id: String, url: String) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        MonoLabel(id, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.height(8.dp))
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton("PAY", onClick = {
                val opened = try {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    true
                } catch (_: Exception) { false }
                if (!opened) android.widget.Toast.makeText(context, "No app on this phone can open that link.", android.widget.Toast.LENGTH_SHORT).show()
            })
            GhostButton("COPY ID", onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText(title, id))
                android.widget.Toast.makeText(context, "Copied: $id", android.widget.Toast.LENGTH_SHORT).show()
            })
        }
    }
}

@Composable
fun SettingsScreen(vm: AppViewModel, onOpenOpds: (String) -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var theme by remember { mutableStateOf(context.getThemeMode()) }
    var baseUrl by remember { mutableStateOf(context.getBaseUrl()) }
    var folder by remember { mutableStateOf(context.getFolderUri()) }
    var showSignIn by remember { mutableStateOf(false) }
    var loginStatus by remember { mutableStateOf("") }
    var ttsEngine by remember { mutableStateOf(context.getTtsEngine()) }
    var enginePicker by remember { mutableStateOf(false) }
    var wifiOnly by remember { mutableStateOf(context.getWifiOnly()) }
    var audioFormat by remember { mutableStateOf(context.getAudioFormat()) }
    var backupStatus by remember { mutableStateOf("") }
    var opdsOpen by remember { mutableStateOf(false) }
    var opdsUrl by remember { mutableStateOf("") }
    var cacheInfo by remember { mutableStateOf("") }
    var crashOptIn by remember { mutableStateOf(context.getSharedPreferences("annas", Context.MODE_PRIVATE).getBoolean("crash_reporting", false)) }
    val backupExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                backupStatus = try {
                    val count = Backup.export(context, uri)
                    "Backup saved · $count books"
                } catch (e: Exception) { android.util.Log.w("Settings", "backup", e); "Backup failed. Pick a folder you can write to and try again." }
            }
        }
    }
    val backupImport = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                backupStatus = try {
                    val count = Backup.import(context, uri)
                    vm.refreshLibrary()
                    vm.refreshAudioLinks()
                    "Restored $count books"
                } catch (e: Exception) { android.util.Log.w("Settings", "restore", e); "Restore failed. Choose a Quiet Archive backup file (.json)." }
            }
        }
    }
    val ttsEngines = remember {
        val pm = context.packageManager
        val intent = Intent(android.speech.tts.TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE)
        pm.queryIntentServices(intent, 0).mapNotNull { info ->
            val label = try {
                info.serviceInfo.applicationInfo.loadLabel(pm).toString()
            } catch (_: Exception) {
                info.serviceInfo.packageName
            }
            info.serviceInfo.packageName to label
        }.distinctBy { it.first }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            } catch (_: Exception) {
                try { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            }
            context.setFolderUri(uri.toString())
            folder = uri.toString()
        }
    }
    fun cacheSize(): Long = listOf("covers", "search", "downloads", "tts", "reader")
        .sumOf { name -> context.cacheDir.resolve(name).walkTopDown().filter { it.isFile }.sumOf { it.length() } }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        // Show the account state straight away instead of an empty status.
        val cookie = runCatching { android.webkit.CookieManager.getInstance().getCookie(context.getBaseUrl()) }.getOrNull().orEmpty()
        loginStatus = if (cookie.contains("aa_account", ignoreCase = true) || cookie.contains("account", ignoreCase = true)) "Signed in" else "Not signed in"
        cacheInfo = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { formatBytes(cacheSize()) }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(18.dp))
        Text("Settings", style = MaterialTheme.typography.displayMedium)

        SectionHeader("APPEARANCE")
        SettingRow("Theme", "Light, dark, or match the phone") {
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("system" to "AUTO", "light" to "LIGHT", "dark" to "DARK").forEach { (key, label) ->
                    FilterChip(label, theme == key) { theme = key; context.setThemeMode(key); ThemeController.set(key) }
                }
            }
        }
        Hairline()

        SectionHeader("DOWNLOADS")
        SettingRow("Save books to", context.folderLabel(folder)) {
            GhostButton("CHANGE", { folderPicker.launch(null) })
        }
        if (folder != null) {
            SmallAction("USE THE DOWNLOAD FOLDER INSTEAD", modifier = Modifier.offset(x = (-10).dp)) { context.setFolderUri(null); folder = null }
        }
        Hairline()
        SwitchRow("Wi-Fi only", "Wait for Wi-Fi before downloading", wifiOnly) { wifiOnly = it; context.setWifiOnly(it) }
        Hairline()

        SectionHeader("LISTENING")
        SettingRow(
            "Voice",
            ttsEngines.firstOrNull { it.first == ttsEngine }?.second ?: "Phone default",
        ) { GhostButton("CHANGE", { enginePicker = true }) }
        Text(
            "Used for read-aloud and for making audiobooks. The phone's built-in voice is basic; free engines such as Piper or RHVoice sound far more natural. Install one, then pick it here.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton("GET PIPER", { openUrl(context, "https://play.google.com/store/search?q=piper%20tts&c=apps") })
            GhostButton("GET RHVOICE", { openUrl(context, "https://play.google.com/store/search?q=rhvoice&c=apps") })
        }
        Spacer(Modifier.height(8.dp))
        Hairline()
        SettingRow("Audiobook files", if (audioFormat == "m4a") "M4A — about 10× smaller" else "WAV — uncompressed, very large") {
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip("M4A", audioFormat == "m4a") { audioFormat = "m4a"; context.setAudioFormat("m4a") }
                FilterChip("WAV", audioFormat == "wav") { audioFormat = "wav"; context.setAudioFormat("wav") }
            }
        }
        Hairline()

        SectionHeader("ANNA'S ARCHIVE ACCOUNT")
        Text(
            "Optional. Members get fast downloads. Sign in on the site inside the app; Quiet Archive then uses that session.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        SettingRow("Account", loginStatus.ifBlank { "Checking…" }) {
            GhostButton(if (loginStatus.startsWith("Signed in") || loginStatus.startsWith("Session")) "MANAGE" else "SIGN IN", { showSignIn = true })
        }
        Hairline()

        SectionHeader("LIBRARY")
        SettingRow("Backup", "Bookmarks, reading places, audiobook links and settings. Book files stay on the phone.") {}
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton("SAVE BACKUP", { backupExport.launch("quiet-archive-backup.json") }, modifier = Modifier.weight(1f))
            GhostButton("RESTORE", { backupImport.launch(arrayOf("application/json", "*/*")) }, modifier = Modifier.weight(1f))
        }
        if (backupStatus.isNotBlank()) MonoLabel(backupStatus, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(8.dp))
        Hairline()
        SettingRow("Other catalogs", "Browse a Calibre or other OPDS catalog") {
            GhostButton("OPEN", { opdsOpen = true })
        }
        Hairline()

        SectionHeader("ADVANCED")
        Text("Site address", style = MaterialTheme.typography.titleSmall)
        Text("Change only if the default address stops working.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val focus = androidx.compose.ui.platform.LocalFocusManager.current
            val saveAddress = {
                focus.clearFocus()
                val v = baseUrl.trim().trimEnd('/').ifBlank { "https://annas-archive.gl" }.let { if (it.startsWith("http")) it else "https://$it" }
                baseUrl = v
                context.setBaseUrl(v)
                try { com.monochrome.annas.Native.setBaseUrl(v) } catch (_: Exception) {}
                scope.launch { runCatching { WebFetch.warmup(v) } }
                android.widget.Toast.makeText(context, "Site address saved", android.widget.Toast.LENGTH_SHORT).show()
            }
            MonoTextField(value = baseUrl, onValue = { baseUrl = it }, placeholder = "https://annas-archive.gl", modifier = Modifier.weight(1f), onDone = { saveAddress() })
            Spacer(Modifier.width(8.dp))
            GhostButton("SAVE", { saveAddress() })
        }
        if (baseUrl.trim().trimEnd('/') != "https://annas-archive.gl") {
            SmallAction("RESET TO DEFAULT", modifier = Modifier.offset(x = (-10).dp)) {
                baseUrl = "https://annas-archive.gl"
                context.setBaseUrl(baseUrl)
                try { com.monochrome.annas.Native.setBaseUrl(baseUrl) } catch (_: Exception) {}
                scope.launch { runCatching { WebFetch.warmup(baseUrl) } }
                android.widget.Toast.makeText(context, "Back to the default site address", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        Spacer(Modifier.height(12.dp))
        Hairline()
        SettingRow("Cached data", "Covers, recent results and temporary files · $cacheInfo") {
            GhostButton("CLEAR", {
                scope.launch {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        listOf("covers", "search", "tts").forEach { runCatching { context.cacheDir.resolve(it).deleteRecursively() } }
                    }
                    cacheInfo = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { formatBytes(cacheSize()) }
                    android.widget.Toast.makeText(context, "Cached data cleared", android.widget.Toast.LENGTH_SHORT).show()
                }
            })
        }
        Hairline()
        SwitchRow("Keep crash reports", "Stored on this phone only, so you can share one if something breaks", crashOptIn) {
            crashOptIn = it
            context.getSharedPreferences("annas", Context.MODE_PRIVATE).edit().putBoolean("crash_reporting", it).apply()
        }
        if (crashOptIn) SmallAction("SHARE LAST CRASH REPORT", modifier = Modifier.offset(x = (-10).dp)) { com.monochrome.annas.util.CrashLog.share(context) }
        Hairline()

        SectionHeader("SUPPORT")
        Text("Quiet Archive is free, ad-free and open source. If it makes your reading a little better, you can buy the developer a coffee.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        DonateRow("Pay with PayPal", DONATE_PAYPAL_EMAIL, DONATE_PAYPAL_URL)
        Spacer(Modifier.height(8.dp))
        Hairline()
        Spacer(Modifier.height(8.dp))
        DonateRow("Pay with UPI (India)", DONATE_UPI_ID, DONATE_UPI_URL)
        Hairline()

        SectionHeader("ABOUT")
        val version = remember {
            runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
        }
        Text("Quiet Archive $version", style = MaterialTheme.typography.titleSmall)
        Text("A quiet reader and listener for Anna's Archive.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
    }

    if (enginePicker) {
        AlertDialog(
            onDismissRequest = { enginePicker = false },
            title = { Text("Voice", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ChoiceItem("Phone default", ttsEngine == null) {
                        ttsEngine = null
                        context.setTtsEngine(null)
                        enginePicker = false
                    }
                    ttsEngines.forEach { (pkg, label) ->
                        ChoiceItem(label, pkg == ttsEngine) {
                            ttsEngine = pkg
                            context.setTtsEngine(pkg)
                            enginePicker = false
                        }
                    }
                    if (ttsEngines.size <= 1) {
                        Spacer(Modifier.height(6.dp))
                        Text("Only the phone's voice is installed. Install Piper or RHVoice for better voices, then come back.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = { SmallAction("CLOSE") { enginePicker = false } },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    if (showSignIn) {
        SignInDialog(baseUrl = context.getBaseUrl(), onDismiss = {
            showSignIn = false
            // Hand the fresh session cookies to the native core right away.
            scope.launch {
                loginStatus = try {
                    val cookie = android.webkit.CookieManager.getInstance().getCookie(context.getBaseUrl())
                    if (cookie.isNullOrBlank()) "Not signed in"
                    else {
                        Repo.setCookies(cookie)
                        "Signed in · downloads use your account"
                    }
                } catch (e: Exception) { "Couldn't check your sign-in. Try again later." }
            }
        })
    }

    if (opdsOpen) {
        AlertDialog(
            onDismissRequest = { opdsOpen = false },
            title = { Text("OPDS catalog", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column {
                    Text("Enter the full feed URL, e.g. http://192.168.1.10:8080/opds", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    MonoTextField(value = opdsUrl, onValue = { opdsUrl = it }, placeholder = "http://…/opds", onDone = {
                        if (opdsUrl.isNotBlank()) {
                            val url = opdsUrl.trim().let { if (it.startsWith("http")) it else "http://$it" }
                            opdsOpen = false
                            onOpenOpds(url)
                        }
                    })
                }
            },
            confirmButton = {
                SmallAction("OPEN", enabled = opdsUrl.isNotBlank()) {
                    val url = opdsUrl.trim().let { if (it.startsWith("http")) it else "http://$it" }
                    opdsOpen = false
                    onOpenOpds(url)
                }
            },
            dismissButton = { SmallAction("CANCEL", color = MaterialTheme.colorScheme.onSurfaceVariant) { opdsOpen = false } },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }
}

@Composable
private fun SignInDialog(baseUrl: String, onDismiss: () -> Unit) {
    val webUrl = baseUrl.trimEnd('/') + "/account"
    val activity = WebFetch.activityContext
    val scope = rememberCoroutineScope()
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Anna's Archive — sign in", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
                GhostButton("DONE", onClick = onDismiss)
            }
            var pageLoading by remember { mutableStateOf(true) }
            var webRef by remember { mutableStateOf<android.webkit.WebView?>(null) }
            var canGoBack by remember { mutableStateOf(false) }
            // Back steps through the site's pages before closing the dialog.
            androidx.activity.compose.BackHandler(enabled = canGoBack) { webRef?.goBack() }
            if (pageLoading) ProgressLine() else Hairline()
            if (activity == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    MonoLabel("Sign-in needs the app window. Try again from the main screen.")
                }
            } else {
                androidx.compose.ui.viewinterop.AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        val wv = android.webkit.WebView(ctx)
                        wv.settings.javaScriptEnabled = true
                        wv.settings.domStorageEnabled = true
                        android.webkit.CookieManager.getInstance().setAcceptCookie(true)
                        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
                        // Hand the session to the native core as soon as it
                        // changes, so a member session is live even if the
                        // user leaves the dialog with the back gesture.
                        webRef = wv
                        wv.webViewClient = object : android.webkit.WebViewClient() {
                            override fun onPageStarted(view: android.webkit.WebView, pageUrl: String?, favicon: android.graphics.Bitmap?) {
                                pageLoading = true
                                // History is known as soon as a page starts.
                                canGoBack = view.canGoBack()
                            }
                            override fun onPageFinished(view: android.webkit.WebView, pageUrl: String?) {
                                pageLoading = false
                                canGoBack = view.canGoBack()
                                scope.launch {
                                    val cookie = android.webkit.CookieManager.getInstance().getCookie(baseUrl)
                                    if (!cookie.isNullOrBlank()) runCatching { Repo.setCookies(cookie) }
                                }
                            }
                        }
                        wv
                    },
                ) { wv ->
                    if (wv.url == null) wv.loadUrl(webUrl)
                }
            }
        }
    }
}

@Composable
private fun SettingRow(title: String, detail: String, trailing: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(10.dp))
        trailing()
    }
}

private fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {
        android.widget.Toast.makeText(context, "No app on this phone can open that link.", android.widget.Toast.LENGTH_SHORT).show()
    }
}
