package com.videoflow.pro.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import com.videoflow.pro.BuildConfig
import com.videoflow.pro.Graph
import com.videoflow.pro.R
import com.videoflow.pro.core.Formats
import com.videoflow.pro.core.Progress
import com.videoflow.pro.data.Accent
import com.videoflow.pro.data.DlState
import com.videoflow.pro.data.NetMode
import com.videoflow.pro.data.SaveLocation
import com.videoflow.pro.data.ThemeMode
import com.videoflow.pro.ui.theme.brandFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class Opt<T>(val value: T, val label: String)

@Composable
fun SettingsScreen(vm: MainViewModel, onAccounts: () -> Unit) {
    val s by vm.settings.collectAsState()
    val items by vm.downloads.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf<String?>(null) }
    var storageBytes by remember { mutableLongStateOf(0L) }
    var cacheBytes by remember { mutableLongStateOf(0L) }
    var engineVersion by remember { mutableStateOf("") }
    val engineStatus by Graph.engine.status.collectAsState()
    LaunchedEffect(items, dialog) {
        storageBytes = items.filter { it.state == DlState.COMPLETED }.sumOf { it.fileSize }
        cacheBytes = withContext(Dispatchers.IO) { dirSize(ctx.cacheDir) + (ctx.getExternalFilesDir(null)?.let { dirSize(File(it, "work")) } ?: 0) }
    }
    LaunchedEffect(engineStatus) { engineVersion = withContext(Dispatchers.IO) { Graph.engine.version() } }

    val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            vm.updateSettings { it.copy(location = SaveLocation.CUSTOM, customTreeUri = uri.toString()) }
        }
    }

    val qualityOpts = Formats.QUALITIES.map { Opt(it, if (it == "best") stringResource(R.string.q_best) else if (it == "audio") stringResource(R.string.q_audio) else Formats.label(it)) }
    val formatOpts = Formats.ALL_FORMATS.map { Opt(it, it.uppercase() + if (it in Formats.AUDIO_FORMATS) " (" + stringResource(R.string.q_audio) + ")" else "") }
    val netOpts = listOf(Opt(NetMode.WIFI_ONLY, stringResource(R.string.net_wifi)), Opt(NetMode.MOBILE_ONLY, stringResource(R.string.net_mobile)), Opt(NetMode.ANY, stringResource(R.string.net_both)))
    val themeOpts = listOf(Opt(ThemeMode.SYSTEM, stringResource(R.string.theme_system)), Opt(ThemeMode.LIGHT, stringResource(R.string.theme_light)), Opt(ThemeMode.DARK, stringResource(R.string.theme_dark)))
    val langNow = AppCompatDelegate.getApplicationLocales().toLanguageTags().substringBefore('-').ifEmpty { "system" }
    val langOpts = listOf(Opt("system", stringResource(R.string.theme_system)), Opt("en", "English"), Opt("ar", "العربية"))
    val locOpts = listOf(Opt(SaveLocation.DOWNLOADS, "Download/VideoFlow"), Opt(SaveLocation.MOVIES, "Movies/VideoFlow"), Opt(SaveLocation.CUSTOM, stringResource(R.string.loc_custom)))
    val speedOpts = listOf(0, 256, 512, 1024, 2048, 5120, 10240).map { Opt(it, if (it == 0) stringResource(R.string.unlimited) else if (it >= 1024) "${it / 1024} MB/s" else "$it KB/s") }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("settingsScroll")) {
        Text(stringResource(R.string.nav_settings), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 4.dp))
        Centered(760.dp) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Section(stringResource(R.string.sec_download)) {
                    Choice(stringResource(R.string.default_quality), qualityOpts.first { it.value == s.quality }.label) { dialog = "quality" }
                    Choice(stringResource(R.string.default_format), formatOpts.first { it.value == s.format }.label) { dialog = "format" }
                    Choice(stringResource(R.string.location), locOpts.first { it.value == s.location }.label + (if (s.location == SaveLocation.CUSTOM) " · " + (s.customTreeUri?.let { Uri.parse(it).lastPathSegment?.substringAfter(':') } ?: "") else "")) { dialog = "location" }
                    Choice(stringResource(R.string.max_downloads), s.maxConcurrent.toString()) { dialog = "max" }
                    Choice(stringResource(R.string.speed_limit), speedOpts.firstOrNull { it.value == s.speedLimitKb }?.label ?: "${s.speedLimitKb} KB/s") { dialog = "speed" }
                    Toggle(stringResource(R.string.auto_retry), s.autoRetry, "autoRetry") { v -> vm.updateSettings { it.copy(autoRetry = v) } }
                    Toggle(stringResource(R.string.ask_before), s.askBeforeDownload, "ask") { v -> vm.updateSettings { it.copy(askBeforeDownload = v) } }
                    Toggle(stringResource(R.string.skip_dupes), s.skipDuplicates, "skipDup") { v -> vm.updateSettings { it.copy(skipDuplicates = v) } }
                    Toggle(stringResource(R.string.subtitles), s.subtitles, "subs") { v -> vm.updateSettings { it.copy(subtitles = v) } }
                }
                Section(stringResource(R.string.sec_network)) {
                    netOpts.forEach { o ->
                        Row(
                            Modifier.fillMaxWidth().selectable(s.netMode == o.value, role = Role.RadioButton) { vm.updateSettings { it.copy(netMode = o.value) } }
                                .padding(horizontal = 16.dp, vertical = 10.dp).testTag("net_${o.value.name}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = s.netMode == o.value, onClick = null)
                            Spacer(Modifier.width(12.dp)); Text(o.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    Text(stringResource(when (s.netMode) { NetMode.WIFI_ONLY -> R.string.net_wifi_help; NetMode.MOBILE_ONLY -> R.string.net_mobile_help; NetMode.ANY -> R.string.net_both_help }),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp))
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    Toggle(stringResource(R.string.roaming), s.allowRoaming, "roaming") { v -> vm.updateSettings { it.copy(allowRoaming = v) } }
                    Toggle(stringResource(R.string.background), s.background, "background", sub = stringResource(R.string.background_help)) { v -> vm.updateSettings { it.copy(background = v) } }
                }
                Section(stringResource(R.string.sec_appearance)) {
                    Choice(stringResource(R.string.theme), themeOpts.first { it.value == s.theme }.label) { dialog = "theme" }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.accent), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Accent.entries.forEach { a ->
                            val sel = s.accent == a
                            androidx.compose.foundation.layout.Box(
                                Modifier.padding(start = 8.dp).size(34.dp).clip(CircleShape).background(Brush.linearGradient(brandFor(a).gradient))
                                    .then(if (sel) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                    .clickable { vm.updateSettings { it.copy(accent = a) } }.testTag("accent_${a.name}"),
                            )
                        }
                    }
                    Choice(stringResource(R.string.language), langOpts.first { it.value == langNow || (langNow != "en" && langNow != "ar" && it.value == "system") }.label) { dialog = "lang" }
                }
                Section(stringResource(R.string.sec_more)) {
                    Choice(stringResource(R.string.accounts), stringResource(R.string.accounts_sub), tag = "accounts") { onAccounts() }
                    Toggle(stringResource(R.string.notify_complete), s.notifyComplete, "nDone") { v -> vm.updateSettings { it.copy(notifyComplete = v) } }
                    Toggle(stringResource(R.string.notify_failed), s.notifyFailed, "nFail") { v -> vm.updateSettings { it.copy(notifyFailed = v) } }
                    Choice(stringResource(R.string.notification_settings), "") {
                        ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                    }
                    Choice(stringResource(R.string.storage), stringResource(R.string.storage_fmt, Progress.humanBytes(storageBytes).ifEmpty { "0 B" }, Progress.humanBytes(cacheBytes).ifEmpty { "0 B" })) { }
                    Choice(stringResource(R.string.clear_cache), "") { dialog = "cache" }
                    Choice(stringResource(R.string.clear_history), "") { dialog = "history" }
                    Choice(stringResource(R.string.update_engine), "yt-dlp " + engineVersion.removePrefix("yt-dlp").trim().ifEmpty { "…" }) {
                        scope.launch {
                            val msg = try { Graph.engine.update(force = true); ctx.getString(R.string.engine_updated) } catch (e: Exception) { ctx.getString(R.string.engine_update_failed) }
                            engineVersion = withContext(Dispatchers.IO) { Graph.engine.version() }
                            Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                    Choice(stringResource(R.string.diag_log), stringResource(R.string.diag_log_sub), tag = "diagLog") { dialog = "diag" }
                    Choice(stringResource(R.string.version), "VideoFlow Pro ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})") { }
                }
                Text(stringResource(R.string.privacy_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp, 4.dp, 8.dp, 28.dp))
            }
        }
    }

    when (dialog) {
        "quality" -> Pick(stringResource(R.string.default_quality), qualityOpts, s.quality, { dialog = null }) { v -> vm.updateSettings { it.copy(quality = v, format = if (v == "audio" && it.format !in Formats.AUDIO_FORMATS) "mp3" else if (v != "audio" && it.format in Formats.AUDIO_FORMATS) "mp4" else it.format) } }
        "format" -> Pick(stringResource(R.string.default_format), formatOpts, s.format, { dialog = null }) { v -> vm.updateSettings { it.copy(format = v, quality = if (v in Formats.AUDIO_FORMATS) "audio" else if (it.quality == "audio") "best" else it.quality) } }
        "location" -> Pick(stringResource(R.string.location), locOpts, s.location, { dialog = null }) { v ->
            if (v == SaveLocation.CUSTOM) treePicker.launch(null) else vm.updateSettings { it.copy(location = v) }
        }
        "max" -> Pick(stringResource(R.string.max_downloads), (1..5).map { Opt(it, it.toString()) }, s.maxConcurrent, { dialog = null }) { v -> vm.updateSettings { it.copy(maxConcurrent = v) } }
        "speed" -> Pick(stringResource(R.string.speed_limit), speedOpts, s.speedLimitKb, { dialog = null }) { v -> vm.updateSettings { it.copy(speedLimitKb = v) } }
        "theme" -> Pick(stringResource(R.string.theme), themeOpts, s.theme, { dialog = null }) { v -> vm.updateSettings { it.copy(theme = v) } }
        "lang" -> Pick(stringResource(R.string.language), langOpts, if (langNow == "en" || langNow == "ar") langNow else "system", { dialog = null }) { v ->
            AppCompatDelegate.setApplicationLocales(if (v == "system") LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(v))
        }
        "cache" -> Confirm(stringResource(R.string.clear_cache), stringResource(R.string.clear_cache_text), { dialog = null }) {
            scope.launch(Dispatchers.IO) {
                Graph.thumbs.clear()
                File(ctx.cacheDir, "info").deleteRecursively()
                File(ctx.cacheDir, "yt-dlp").deleteRecursively()
                val activeIds = Graph.dao.all().filter { it.state.isActive || it.state == DlState.PAUSED }.map { it.id }.toSet()
                ctx.getExternalFilesDir(null)?.let { File(it, "work").listFiles()?.filter { f -> f.name !in activeIds }?.forEach { f -> f.deleteRecursively() } }
                cacheBytes = dirSize(ctx.cacheDir)
            }
        }
        "history" -> Confirm(stringResource(R.string.clear_history), stringResource(R.string.clear_history_text), { dialog = null }) { scope.launch { Graph.repo.clearHistory() } }
        "diag" -> {
            var text by remember { mutableStateOf("") }
            androidx.compose.runtime.LaunchedEffect(Unit) { text = withContext(Dispatchers.IO) { com.videoflow.pro.work.DiagLog.read(ctx) } }
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text(stringResource(R.string.diag_log)) },
                text = {
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(text.takeLast(12_000), style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                            modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState(Int.MAX_VALUE)).testTag("diagText"))
                    }
                },
                confirmButton = { TextButton(onClick = {
                    ctx.getSystemService(android.content.ClipboardManager::class.java)
                        .setPrimaryClip(android.content.ClipData.newPlainText("VideoFlow diagnostic log", text))
                    Toast.makeText(ctx, ctx.getString(R.string.copied), Toast.LENGTH_SHORT).show()
                    dialog = null
                }, modifier = Modifier.testTag("diagCopy")) { Text(stringResource(R.string.copy)) } },
                dismissButton = {
                    Row {
                        TextButton(onClick = { com.videoflow.pro.work.DiagLog.clear(); dialog = null }) { Text(stringResource(R.string.clear)) }
                        TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.close)) }
                    }
                },
            )
        }
    }
}

private fun dirSize(f: File?): Long = f?.walkTopDown()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp))
    Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 6.dp)) { content() }
    }
}

@Composable
private fun Choice(title: String, value: String, tag: String? = null, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp).then(if (tag != null) Modifier.testTag(tag) else Modifier)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (value.isNotEmpty()) Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Toggle(title: String, value: Boolean, tag: String, sub: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(horizontal = 16.dp, vertical = 8.dp).testTag("sw_$tag"), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = value, onCheckedChange = onChange)
    }
}

@Composable
private fun <T> Pick(title: String, opts: List<Opt<T>>, current: T, onDismiss: () -> Unit, onPick: (T) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                opts.forEach { o ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).selectable(o.value == current, role = Role.RadioButton) { onPick(o.value); onDismiss() }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) { RadioButton(o.value == current, null); Spacer(Modifier.width(12.dp)); Text(o.label) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun Confirm(title: String, text: String, onDismiss: () -> Unit, onYes: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onClick = { onYes(); onDismiss() }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

