package com.videoflow.pro.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.videoflow.pro.Graph
import com.videoflow.pro.R
import com.videoflow.pro.core.Choice
import com.videoflow.pro.core.Formats
import com.videoflow.pro.core.LinkResult
import com.videoflow.pro.core.Links
import com.videoflow.pro.core.Progress
import com.videoflow.pro.data.DlState
import com.videoflow.pro.data.DownloadItem
import com.videoflow.pro.engine.VideoInfo
import com.videoflow.pro.core.Platform
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(vm: MainViewModel, onSettings: () -> Unit, onOpenDownloads: () -> Unit, onAccounts: () -> Unit) {
    val st by vm.state.collectAsState()
    val items by vm.downloads.collectAsState()
    val ctx = LocalContext.current
    val active = items.filter { it.state.isActive }

    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Logo()
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onSettings, modifier = Modifier.testTag("homeSettings")) {
                Icon(Icons.Filled.Settings, stringResource(R.string.nav_settings))
            }
        }
        Centered(640.dp) {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(28.dp))
                OutlinedTextField(
                    value = st.input, onValueChange = vm::setInput,
                    modifier = Modifier.fillMaxWidth().testTag("urlField"),
                    placeholder = { Text(stringResource(R.string.paste_hint)) },
                    leadingIcon = { Icon(VfIcons.Link, null) },
                    trailingIcon = if (st.input.isNotEmpty()) ({ IconButton(onClick = { vm.setInput("") }) { Icon(VfIcons.Close, stringResource(R.string.clear)) } }) else null,
                    singleLine = true, shape = RoundedCornerShape(20.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { vm.submit() }),
                    colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = MaterialTheme.colorScheme.surface, focusedContainerColor = MaterialTheme.colorScheme.surface),
                )
                Spacer(Modifier.height(12.dp))
                FilledTonalButton(
                    onClick = {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val t = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()
                        if (!t.isNullOrBlank()) {
                            vm.setInput(t.trim())
                            if (Links.parse(t) is LinkResult.Ok) vm.submit(t.trim())
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("pasteBtn"), shape = RoundedCornerShape(18.dp),
                ) {
                    Icon(VfIcons.Paste, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.paste_clipboard))
                }
                Spacer(Modifier.height(16.dp))
                GradientButton(
                    text = if (st.busy) stringResource(R.string.getting_details) else stringResource(R.string.download),
                    onClick = { vm.submit() }, loading = st.busy, enabled = st.input.isNotBlank(), icon = VfIcons.Download,
                    modifier = Modifier.fillMaxWidth().testTag("downloadBtn"),
                )
                if (st.busy) TextButton(onClick = vm::cancelAnalyze, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text(stringResource(R.string.cancel)) }

                AnimatedVisibility(st.error != null, enter = fadeIn() + slideInVertically(), exit = fadeOut()) {
                    st.error?.let { e -> ErrorCard(e, vm, onAccounts) }
                }
                Spacer(Modifier.height(24.dp))
                AnimatedVisibility(active.isNotEmpty(), enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically()) {
                    active.firstOrNull()?.let { ActiveCard(it, active.size - 1, vm, onOpenDownloads) }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (st.sheet && st.info != null) ChoiceSheet(st.info!!, st.detailsLoading, vm)
    st.duplicate?.let { (info, choice) ->
        AlertDialog(
            onDismissRequest = vm::dismissDuplicate,
            title = { Text(stringResource(R.string.dup_title)) },
            text = { Text(stringResource(R.string.dup_text)) },
            confirmButton = { TextButton(onClick = { vm.start(info, choice, force = true) }, modifier = Modifier.testTag("dupYes")) { Text(stringResource(R.string.download_again)) } },
            dismissButton = { TextButton(onClick = vm::dismissDuplicate) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun ErrorCard(e: HomeError, vm: MainViewModel, onAccounts: () -> Unit) {
    val msg = when {
        e.linkReason != null -> stringResource(when (e.linkReason) {
            LinkResult.Reason.EMPTY -> R.string.l_empty
            LinkResult.Reason.TOO_LONG -> R.string.l_too_long
            LinkResult.Reason.SCHEME -> R.string.l_scheme
            LinkResult.Reason.CREDENTIALS -> R.string.l_credentials
            LinkResult.Reason.LOCAL_ADDRESS -> R.string.l_local
            else -> R.string.l_not_link
        })
        e.kind == com.videoflow.pro.core.ErrorKind.BOT_CHECK && Graph.policy.autoCellFallback -> stringResource(R.string.e_bot_mobile)
        e.kind != null -> errorText(e.kind, e.platform)
        else -> ""
    }
    Card(
        Modifier.fillMaxWidth().padding(top = 16.dp).testTag("errorCard"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(msg, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyLarge)
            var showDetail by remember(e) { mutableStateOf(e.kind == com.videoflow.pro.core.ErrorKind.UNKNOWN) }
            if (showDetail && e.detail.isNotBlank())
                Text(e.detail, color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp).testTag("errorDetail"))
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val canLogin = (e.kind == com.videoflow.pro.core.ErrorKind.LOGIN_REQUIRED || e.kind == com.videoflow.pro.core.ErrorKind.AGE_RESTRICTED ||
                    e.kind == com.videoflow.pro.core.ErrorKind.PRIVATE) && e.platform?.loginSite == true
                if (canLogin) TextButton(onClick = onAccounts) { Text(stringResource(R.string.sign_in)) }
                if (e.kind == com.videoflow.pro.core.ErrorKind.BOT_CHECK && e.url != null && !Graph.policy.autoCellFallback)
                    TextButton(onClick = { vm.queueWithoutInfo(e.url, overMobile = true) }, modifier = Modifier.testTag("errorMobile")) { Text(stringResource(R.string.use_mobile_data)) }
                if (e.kind == com.videoflow.pro.core.ErrorKind.NO_ALLOWED_NETWORK && e.url != null)
                    TextButton(onClick = { vm.queueWithoutInfo(e.url) }, modifier = Modifier.testTag("queueOffline")) { Text(stringResource(R.string.queue_for_later)) }
                if (e.kind != null && e.kind.let { it.retryable || com.videoflow.pro.engine.Engine.isMethodProblem(it) })
                    TextButton(onClick = { vm.submit() }, modifier = Modifier.testTag("errorRetry")) { Text(stringResource(R.string.retry)) }
                if (!showDetail && e.detail.isNotBlank())
                    TextButton(onClick = { showDetail = true }) { Text(stringResource(R.string.details)) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = vm::dismissError) { Text(stringResource(R.string.ok)) }
            }
        }
    }
}

@Composable
fun ActiveCard(item: DownloadItem, more: Int, vm: MainViewModel, onOpen: () -> Unit) {
    Card(
        onClick = onOpen, modifier = Modifier.fillMaxWidth().testTag("activeCard"), shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(2.dp),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumb(item.thumbPath, Platform.of(item.platform), Modifier.size(64.dp), audio = item.format == "mp3" || item.format == "m4a")
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                Text(statusLine(item), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Spacer(Modifier.height(6.dp))
                ProgressBar(item)
                if (more > 0) Text(stringResource(R.string.more_fmt, more), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
            }
            IconButton(onClick = { vm.pause(item.id) }) { Icon(VfIcons.Pause, stringResource(R.string.pause)) }
        }
    }
}

@Composable
fun ProgressBar(item: DownloadItem) {
    val waiting = item.state == DlState.QUEUED || item.state == DlState.WAITING_NETWORK || item.state == DlState.PROCESSING ||
        (item.state == DlState.DOWNLOADING && item.progress <= 0f)
    if (waiting && item.state != DlState.PAUSED) LinearProgressIndicator(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)))
    else LinearProgressIndicator(progress = { item.progress }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)))
}

@Composable
fun statusLine(item: DownloadItem): String {
    val live by com.videoflow.pro.work.DownloadLog.live.collectAsState()
    val step = live[item.id]
    val base = statusLine0(item)
    // At 0 % show what is happening (connecting, trying another method…) instead of a bare "0%".
    return when {
        item.state == DlState.DOWNLOADING && item.progress <= 0f && step != null -> base + " · " + stepText(step)
        item.state == DlState.PROCESSING && step != null -> processingText(step)
        else -> base
    }
}

/** The real step a download is at before bytes arrive (from VideoFlow's own notes and yt-dlp's output). */
@Composable
private fun stepText(line: String): String = when {
    line.startsWith("[VideoFlow] reading video info") -> stringResource(R.string.step_reading)
    line.startsWith("[VideoFlow] video info ready") -> stringResource(R.string.step_selecting)
    line.contains("failed") && line.startsWith("[VideoFlow]") -> stringResource(R.string.step_other_method)
    line.contains("Retrying") || line.contains("Got error") -> stringResource(R.string.step_retrying)
    line.startsWith("[VideoFlow] attempt") -> stringResource(R.string.step_connecting)
    line.contains("Downloading") && line.contains("format(s)") -> stringResource(R.string.step_selecting)
    line.contains("Destination") || line.startsWith("[info]") -> stringResource(R.string.step_starting)
    else -> stringResource(R.string.step_reading)
}

@Composable
private fun processingText(line: String): String = when {
    line.startsWith("[VideoFlow] saving") -> stringResource(R.string.step_saving)
    line.startsWith("[Merger]") || line.contains("Merging") -> stringResource(R.string.step_merging)
    else -> stringResource(R.string.st_processing)
}

@Composable
private fun statusLine0(item: DownloadItem): String = when (item.state) {
    DlState.QUEUED -> stringResource(R.string.st_queued)
    DlState.WAITING_NETWORK -> stringResource(R.string.st_waiting_network)
    DlState.PROCESSING -> stringResource(R.string.st_processing)
    DlState.PAUSED -> stringResource(R.string.st_paused) + " · " + (item.progress * 100).toInt() + "%"
    DlState.DOWNLOADING -> buildList {
        add("${(item.progress * 100).toInt()}%")
        if (item.totalBytes > 0) add(stringResource(R.string.of_fmt, Progress.humanBytes((item.totalBytes * item.progress).toLong()).ifEmpty { "0 B" }, Progress.humanBytes(item.totalBytes)))
        if (item.speedBps > 0) add(Progress.humanBytes(item.speedBps) + "/s")
        if (item.etaSec >= 0) add(stringResource(R.string.left_fmt, Progress.humanDuration(item.etaSec)))
    }.let { com.videoflow.pro.core.bidiJoin(it) }
    DlState.COMPLETED -> stringResource(R.string.st_completed)
    DlState.FAILED -> stringResource(R.string.st_failed)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun ChoiceSheet(info: VideoInfo, loading: Boolean, vm: MainViewModel) {
    val s by vm.settings.collectAsState()
    // Keyed on the link, so the choice survives when the full quality list replaces the quick preview.
    val start = remember(info.url) { vm.defaultChoice(s, info) }
    var format by remember(info.url) { mutableStateOf(start.format) }
    var quality by remember(info.url) { mutableStateOf(if (start.isAudio) "best" else start.quality) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = vm::dismissSheet, sheetState = sheetState) {
        Column(Modifier.semantics { testTagsAsResourceId = true }.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp).testTag("choiceSheet")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                var thumb by remember(info.thumbnail) { mutableStateOf<String?>(null) }
                androidx.compose.runtime.LaunchedEffect(info.thumbnail) { thumb = com.videoflow.pro.Graph.thumbs.fetch(info.thumbnail)?.absolutePath }
                Box(Modifier.width(132.dp).aspectRatio(16f / 9f)) { Thumb(thumb, info.platform, Modifier.fillMaxSize()) }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(info.title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PlatformChip(info.platform)
                        info.durationSec?.let { Text("  " + Progress.humanDuration(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
            Text(stringResource(R.string.format), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val fmts = if (info.hasVideo) Formats.ALL_FORMATS else Formats.AUDIO_FORMATS
                fmts.forEach { f ->
                    FilterChip(selected = format == f, onClick = { format = f }, label = { Text(f.uppercase() + if (f in Formats.AUDIO_FORMATS) " ♪" else "") }, modifier = Modifier.testTag("fmt_$f"))
                }
            }
            val audio = format in Formats.AUDIO_FORMATS
            if (!audio && (info.heights.isNotEmpty() || loading)) {
                Row(Modifier.padding(top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.quality), style = MaterialTheme.typography.labelLarge)
                    if (loading) {
                        Spacer(Modifier.width(10.dp))
                        androidx.compose.material3.CircularProgressIndicator(Modifier.size(14.dp).testTag("qualitiesLoading"), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.checking_qualities), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                // While the real list loads, the usual heights can already be picked (yt-dlp takes the closest one below).
                val heights = info.heights.ifEmpty { listOf(2160, 1080, 720, 480, 360) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = quality == "best", onClick = { quality = "best" }, label = { Text(stringResource(R.string.q_best) + if (info.heights.isNotEmpty()) " · " + Formats.heightLabel(info.heights.first()) else "") }, modifier = Modifier.testTag("q_best"))
                    heights.filter { it >= 144 }.distinctBy { Formats.heightLabel(it) }.take(8).forEach { h ->
                        FilterChip(selected = quality == h.toString(), onClick = { quality = h.toString() }, label = { Text(Formats.heightLabel(h)) }, modifier = Modifier.testTag("q_$h"))
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            GradientButton(
                stringResource(R.string.download), icon = VfIcons.Download,
                onClick = { scope.launch { sheetState.hide() }.invokeOnCompletion { vm.start(info, Choice(format, if (audio) "audio" else quality), force = false) } },
                modifier = Modifier.fillMaxWidth().testTag("sheetDownload"),
            )
        }
    }
}

