package com.videoflow.pro.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.videoflow.pro.Graph
import com.videoflow.pro.R
import com.videoflow.pro.core.ErrorKind
import com.videoflow.pro.core.Formats
import com.videoflow.pro.core.Platform
import com.videoflow.pro.core.Progress
import com.videoflow.pro.data.DlState
import com.videoflow.pro.data.DownloadItem

enum class DlTab(val res: Int) { ACTIVE(R.string.tab_active), COMPLETED(R.string.tab_completed), PAUSED(R.string.tab_paused), FAILED(R.string.tab_failed) }

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(vm: MainViewModel, initialTab: DlTab, onPlay: (DownloadItem) -> Unit) {
    val items by vm.downloads.collectAsState()
    var tab by rememberSaveable(initialTab) { mutableStateOf(initialTab) }
    val groups = mapOf(
        DlTab.ACTIVE to items.filter { it.state.isActive },
        DlTab.COMPLETED to items.filter { it.state == DlState.COMPLETED }.sortedByDescending { it.finishedAt },
        DlTab.PAUSED to items.filter { it.state == DlState.PAUSED },
        DlTab.FAILED to items.filter { it.state == DlState.FAILED },
    )
    Column(Modifier.fillMaxSize()) {
        Text(stringResource(R.string.nav_downloads), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp))
        PrimaryScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 12.dp) {
            DlTab.entries.forEach { t ->
                val n = groups[t]!!.size
                Tab(selected = tab == t, onClick = { tab = t }, modifier = Modifier.testTag("tab_${t.name}"), text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(t.res))
                        if (n > 0) { Spacer(Modifier.width(6.dp)); Badge(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) { Text("$n") } }
                    }
                })
            }
        }
        val list = groups[tab]!!
        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.empty_list), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Centered(900.dp) {
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.testTag("list_${tab.name}")) {
                    items(list, key = { it.id }) { DownloadCard(it, vm, onPlay) }
                }
            }
        }
    }
}

@Composable
fun DownloadCard(item: DownloadItem, vm: MainViewModel, onPlay: (DownloadItem) -> Unit) {
    val ctx = LocalContext.current
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var showLog by remember { mutableStateOf(false) }
    val platform = Platform.of(item.platform)
    val audio = item.format == "mp3" || item.format == "m4a"
    Card(
        Modifier.fillMaxWidth().animateContentSize().testTag("card_${item.id}"), shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(1.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(112.dp).aspectRatio(16f / 10f)) { Thumb(item.thumbPath, platform, Modifier.fillMaxSize(), audio) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.fileName?.takeIf { item.state == DlState.COMPLETED } ?: item.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    val meta = buildList {
                        val size = if (item.fileSize > 0) item.fileSize else item.totalBytes
                        if (size > 0) add(Progress.humanBytes(size))
                        if (audio) add(item.format.uppercase())
                        else {
                            add(if (item.height > 0) Formats.heightLabel(minOf(item.width.takeIf { it > 0 } ?: item.height, item.height)) else if (item.quality == "best") stringResource(R.string.q_best) else Formats.label(item.quality))
                            add(item.format.uppercase())
                        }
                        item.durationSec?.let { add(Progress.humanDuration(it)) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PlatformBadge(platform, 16.dp); Spacer(Modifier.width(6.dp))
                        Text(com.videoflow.pro.core.bidiJoin(meta), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
            // YouTube blocked the connection's address: offer mobile data (a different address), unless it was already used.
            val botBlock = item.state == DlState.FAILED && (item.error == ErrorKind.BOT_CHECK.name || item.error == ErrorKind.IP_BLOCKED.name || item.error == ErrorKind.FORBIDDEN_403.name) && platform == com.videoflow.pro.core.Platform.YOUTUBE
            val triedMobile = com.videoflow.pro.engine.Engine.isCell(com.videoflow.pro.engine.Engine.normalizeMode(item.infoMode)) || com.videoflow.pro.Graph.policy.autoCellFallback
            val offerMobile = botBlock && !triedMobile
            val blockedOnMobile = botBlock && item.error == ErrorKind.BOT_CHECK.name && triedMobile
            if (item.state != DlState.COMPLETED) {
                Spacer(Modifier.height(10.dp))
                if (item.state != DlState.FAILED) ProgressBar(item)
                Text(
                    if (item.state == DlState.FAILED) (if (blockedOnMobile) stringResource(R.string.e_bot_mobile) else errorText(ErrorKind.entries.firstOrNull { it.name == item.error } ?: ErrorKind.UNKNOWN, platform))
                    else statusLine(item),
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp),
                    color = if (item.state == DlState.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (offerMobile)
                    androidx.compose.material3.FilledTonalButton(onClick = { vm.retryOverMobile(item.id) }, modifier = Modifier.padding(top = 10.dp).fillMaxWidth().testTag("mobile_${item.id}")) {
                        Text(stringResource(R.string.use_mobile_data))
                    }
                if (item.state == DlState.FAILED && item.error == ErrorKind.UNKNOWN.name && !item.errorDetail.isNullOrBlank())
                    Text(item.errorDetail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3)
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                when (item.state) {
                    DlState.COMPLETED -> {
                        IconButton(onClick = { onPlay(item) }, modifier = Modifier.testTag("play_${item.id}")) { Icon(Icons.Filled.PlayArrow, stringResource(R.string.play)) }
                        IconButton(onClick = { share(ctx, item) }) { Icon(Icons.Filled.Share, stringResource(R.string.share)) }
                        IconButton(onClick = { renaming = true }) { Icon(Icons.Filled.Edit, stringResource(R.string.rename)) }
                        IconButton(onClick = { openFolder(ctx, item) }) { Icon(VfIcons.Folder, stringResource(R.string.open_location)) }
                        IconButton(onClick = { deleting = true }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete)) }
                    }
                    DlState.PAUSED -> {
                        TextButton(onClick = { vm.cancel(item.id) }) { Text(stringResource(R.string.cancel)) }
                        TextButton(onClick = { vm.resume(item.id) }, modifier = Modifier.testTag("resume_${item.id}")) { Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(stringResource(R.string.resume)) }
                    }
                    DlState.FAILED -> {
                        TextButton(onClick = { showLog = true }) { Text(stringResource(R.string.log)) }
                        TextButton(onClick = { vm.remove(item.id, false) }) { Text(stringResource(R.string.remove)) }
                        TextButton(onClick = { vm.retry(item.id) }) { Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(stringResource(R.string.retry)) }
                    }
                    else -> {
                        TextButton(onClick = { showLog = true }) { Text(stringResource(R.string.log)) }
                        TextButton(onClick = { vm.cancel(item.id) }, modifier = Modifier.testTag("cancel_${item.id}")) { Text(stringResource(R.string.cancel)) }
                        TextButton(onClick = { vm.pause(item.id) }, modifier = Modifier.testTag("pause_${item.id}")) { Icon(VfIcons.Pause, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(stringResource(R.string.pause)) }
                    }
                }
            }
        }
    }

    if (showLog) {
        val text = remember(showLog) { com.videoflow.pro.work.DownloadLog.read(ctx, item.id).ifBlank { "—" } }
        AlertDialog(
            onDismissRequest = { showLog = false },
            title = { Text(stringResource(R.string.log)) },
            text = {
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(text.takeLast(6000), style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                        modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()))
                }
            },
            confirmButton = { TextButton(onClick = {
                val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                cm.setPrimaryClip(android.content.ClipData.newPlainText("VideoFlow log", "VideoFlow ${com.videoflow.pro.BuildConfig.VERSION_NAME}\n${item.url}\n\n$text"))
                showLog = false
            }) { Text(stringResource(R.string.copy)) } },
            dismissButton = { TextButton(onClick = { showLog = false }) { Text(stringResource(R.string.close)) } },
        )
    }
    if (renaming) {
        var name by remember { mutableStateOf((item.fileName ?: item.title).substringBeforeLast('.')) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(stringResource(R.string.rename)) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    renaming = false
                    vm.rename(item.id, name.trim()) { ok -> if (!ok) Toast.makeText(ctx, R.string.rename_failed, Toast.LENGTH_SHORT).show() }
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (deleting) {
        var alsoFile by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.delete_title)) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(alsoFile, { alsoFile = it }); Text(stringResource(R.string.delete_file_too))
                }
            },
            confirmButton = { TextButton(onClick = { deleting = false; vm.remove(item.id, alsoFile) }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private fun share(ctx: android.content.Context, item: DownloadItem) {
    val uri = item.fileUri?.let { Uri.parse(it) } ?: return
    val i = Intent(Intent.ACTION_SEND).apply {
        type = item.mime ?: "video/*"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    ctx.startActivity(Intent.createChooser(i, null))
}

private fun openFolder(ctx: android.content.Context, item: DownloadItem) {
    try { ctx.startActivity(Graph.publisher.folderIntent(item.location)) }
    catch (e: ActivityNotFoundException) {
        try { ctx.startActivity(Graph.publisher.downloadsAppIntent()) }
        catch (e2: Exception) { Toast.makeText(ctx, (item.location ?: "Download/VideoFlow"), Toast.LENGTH_LONG).show() }
    } catch (e: SecurityException) {
        try { ctx.startActivity(Graph.publisher.downloadsAppIntent()) } catch (_: Exception) { }
    }
}
