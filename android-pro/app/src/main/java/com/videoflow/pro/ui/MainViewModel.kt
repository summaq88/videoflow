package com.videoflow.pro.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.videoflow.pro.Graph
import com.videoflow.pro.core.Choice
import com.videoflow.pro.core.ErrorKind
import com.videoflow.pro.core.Errors
import com.videoflow.pro.core.Formats
import com.videoflow.pro.core.LinkResult
import com.videoflow.pro.core.Links
import com.videoflow.pro.core.Platform
import com.videoflow.pro.data.AppSettings
import com.videoflow.pro.data.DownloadItem
import com.videoflow.pro.engine.EngineException
import com.videoflow.pro.engine.VideoInfo
import com.videoflow.pro.work.EnqueueResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeError(val kind: ErrorKind?, val linkReason: LinkResult.Reason?, val platform: Platform?, val detail: String = "", val url: String? = null)

data class HomeState(
    val input: String = "",
    val busy: Boolean = false,
    val info: VideoInfo? = null,
    val sheet: Boolean = false,
    val detailsLoading: Boolean = false,
    val error: HomeError? = null,
    val duplicate: Pair<VideoInfo, Choice>? = null,
)

sealed class UiEvent {
    data class Added(val title: String) : UiEvent()
    data class Message(val res: Int) : UiEvent()
    data object OpenDownloads : UiEvent()
}

class MainViewModel : ViewModel() {
    private val _state = MutableStateFlow(HomeState())
    val state: StateFlow<HomeState> = _state.asStateFlow()
    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()
    private var job: Job? = null

    val settings: StateFlow<AppSettings> = Graph.settings.flow.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val downloads: StateFlow<List<DownloadItem>> = Graph.repo.all.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val signedIn = Graph.accounts.signedIn

    fun setInput(s: String) { _state.value = _state.value.copy(input = s, error = null) }
    fun dismissError() { _state.value = _state.value.copy(error = null) }
    fun dismissSheet() { job?.cancel(); _state.value = _state.value.copy(sheet = false, detailsLoading = false, busy = false) }
    fun dismissDuplicate() { _state.value = _state.value.copy(duplicate = null) }

    /** Download button / shared link. */
    fun submit(text: String = _state.value.input, fromShare: Boolean = false) {
        if (_state.value.busy) return
        val parsed = Links.parse(text)
        if (parsed is LinkResult.Bad) {
            _state.value = _state.value.copy(input = text, error = HomeError(null, parsed.reason, null)); return
        }
        val ok = parsed as LinkResult.Ok
        _state.value = _state.value.copy(input = ok.url, busy = true, error = null, info = null, sheet = false)
        job = viewModelScope.launch {
            try {
                val s = Graph.settings.get()
                val url = Graph.repo.resolveShortLink(ok.url)
                val platform = Links.platformOf(java.net.URI(url).host ?: ok.host, java.net.URI(url).path ?: "")
                if (Graph.policy.awaitAllowed(3_000) == null) {
                    _state.value = _state.value.copy(busy = false, error = HomeError(ErrorKind.NO_ALLOWED_NETWORK, null, platform, url = url)); return@launch
                }
                // Analyzed recently → instant.
                Graph.engine.cached(url)?.let { info -> showOrStart(s, info, loading = false); return@launch }

                // Full analysis (qualities) runs in the background while the quick preview opens the sheet at once.
                val full = async { try { Result.success(Graph.engine.analyze(url, platform)) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { Result.failure(e) } }
                val q = Graph.preview.quick(url, platform)
                val quick = VideoInfo(
                    url = url, platform = platform, id = Graph.preview.youtubeId(url), title = q?.title ?: fallbackTitle(url),
                    uploader = q?.author, durationSec = null,
                    thumbnail = q?.thumbnail ?: Graph.preview.youtubeId(url)?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" },
                    heights = emptyList(), hasAudio = true, hasVideo = true, isLive = false, extractor = null, infoPath = null,
                    mode = if (platform == Platform.YOUTUBE) "asl@4" else "def@4", approxBytes = null,
                )
                if (!s.askBeforeDownload) {
                    // No questions asked: start right away; the download job does its own extraction.
                    full.cancel()
                    showOrStart(s, quick, loading = false)
                    return@launch
                }
                showOrStart(s, quick, loading = true)
                val r = full.await()
                if (_state.value.info?.url != url) return@launch
                r.onSuccess { info ->
                    if (info.isLive) _state.value = _state.value.copy(sheet = false, detailsLoading = false, info = null, error = HomeError(ErrorKind.LIVE, null, platform))
                    else _state.value = _state.value.copy(info = info, detailsLoading = false)
                }.onFailure { e ->
                    val out = (e as? EngineException)?.output ?: (e.message ?: "")
                    val kind = Errors.classify(out).let { if (it == ErrorKind.UNKNOWN && out.contains("engine:")) ErrorKind.ENGINE else it }
                    _state.value = _state.value.copy(sheet = false, detailsLoading = false, info = null, error = HomeError(kind, null, platform, Errors.detail(out), url = url))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: EngineException) {
                val kind = Errors.classify(e.output).let { if (it == ErrorKind.UNKNOWN && e.output.contains("engine:")) ErrorKind.ENGINE else it }
                _state.value = _state.value.copy(busy = false, error = HomeError(kind, null, ok.platform, Errors.detail(e.output)))
            } catch (e: Exception) {
                _state.value = _state.value.copy(busy = false, error = HomeError(ErrorKind.UNKNOWN, null, ok.platform, e.message ?: ""))
            }
        }
    }

    private fun fallbackTitle(url: String): String = try {
        val u = java.net.URI(url); (u.host ?: "").removePrefix("www.") + (u.path ?: "").take(40)
    } catch (_: Exception) { url }

    private fun showOrStart(s: AppSettings, info: VideoInfo, loading: Boolean) {
        if (s.askBeforeDownload) _state.value = _state.value.copy(busy = false, info = info, sheet = true, detailsLoading = loading)
        else { _state.value = _state.value.copy(busy = false, info = info); start(info, defaultChoice(s, info), force = false) }
    }

    fun cancelAnalyze() { job?.cancel(); _state.value = _state.value.copy(busy = false) }

    fun defaultChoice(s: AppSettings, info: VideoInfo): Choice {
        if (s.format in Formats.AUDIO_FORMATS) return Choice(s.format, "audio")
        if (s.quality == "audio" || !info.hasVideo) return Choice("mp3", "audio")
        // Qualities not known yet (quick preview): ask for the preferred height; yt-dlp takes the closest below it.
        return Choice(s.format, if (info.heights.isEmpty()) s.quality else Formats.resolveQuality(s.quality, info.heights))
    }

    fun start(info0: VideoInfo, choice: Choice, force: Boolean) {
        // Started from the quick preview: use the full analysis if it has finished meanwhile (saves one yt-dlp run).
        val info = if (info0.infoPath == null) Graph.engine.cached(info0.url) ?: info0 else info0
        viewModelScope.launch {
            when (val r = Graph.repo.enqueue(info.url, info.platform, choice, info, force)) {
                is EnqueueResult.Added -> {
                    _state.value = _state.value.copy(sheet = false, duplicate = null, input = "", info = null)
                    _events.emit(UiEvent.Added(r.item.title))
                }
                is EnqueueResult.AlreadyActive -> {
                    _state.value = _state.value.copy(sheet = false)
                    _events.emit(UiEvent.Message(com.videoflow.pro.R.string.already_downloading))
                }
                is EnqueueResult.AlreadyDone -> _state.value = _state.value.copy(sheet = false, duplicate = info to choice)
            }
        }
    }

    /** Offline / no allowed network: add the link to the queue; it starts when the connection returns. */
    fun queueWithoutInfo(url: String, overMobile: Boolean = false) {
        viewModelScope.launch {
            val p = Links.parse(url) as? LinkResult.Ok ?: return@launch
            val s = Graph.settings.get()
            val choice = if (s.quality == "audio" || s.format in Formats.AUDIO_FORMATS) Choice(if (s.format in Formats.AUDIO_FORMATS) s.format else "mp3", "audio") else Choice(s.format, s.quality)
            when (val r = Graph.repo.enqueue(p.url, p.platform, choice, null, force = overMobile, modeOverride = if (overMobile) "asl@4c" else null)) {
                is EnqueueResult.Added -> { _state.value = HomeState(); _events.emit(UiEvent.Added(r.item.title)) }
                else -> _events.emit(UiEvent.Message(com.videoflow.pro.R.string.already_downloading))
            }
        }
    }

    fun pause(id: String) = viewModelScope.launch { Graph.repo.pause(id) }
    fun resume(id: String) = viewModelScope.launch { Graph.repo.resume(id) }
    fun cancel(id: String) = viewModelScope.launch { Graph.repo.cancel(id) }
    fun retry(id: String) = viewModelScope.launch { Graph.repo.retry(id) }
    fun retryOverMobile(id: String) = viewModelScope.launch { Graph.repo.retryOverMobile(id) }
    fun remove(id: String, deleteFile: Boolean) = viewModelScope.launch { Graph.repo.remove(id, deleteFile) }
    fun rename(id: String, name: String, done: (Boolean) -> Unit) = viewModelScope.launch { done(Graph.repo.rename(id, name)) }
    fun updateSettings(f: (AppSettings) -> AppSettings) = viewModelScope.launch { Graph.settings.update(f) }
}
