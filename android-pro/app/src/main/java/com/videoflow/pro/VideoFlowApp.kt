package com.videoflow.pro

import android.app.Application
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.videoflow.pro.data.DlState
import com.videoflow.pro.work.Notifications
import com.videoflow.pro.work.Slots
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class VideoFlowApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
        Notifications.createChannels(this)
        Graph.engine.start()

        // Apply connection and concurrency settings whenever they change.
        Graph.scope.launch {
            Graph.settings.flow.map { Triple(it.netMode, it.allowRoaming, it.maxConcurrent) }.distinctUntilChanged().collect { (mode, roaming, max) ->
                Graph.policy.configure(mode, roaming)
                Slots.setMax(max)
                Graph.repo.rescheduleWaiting()
            }
        }
        Graph.scope.launch {
            try { Graph.repo.reconcile() } catch (e: Exception) { Log.w("VFApp", "reconcile", e) }
        }
        // Load Python + yt-dlp once at start so the first "Download" is fast.
        Graph.scope.launch { Graph.engine.warmUp() }

        // "Background downloading" off → pause when the app leaves the screen, resume when it comes back.
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                Graph.scope.launch { if (!Graph.settings.get().background) Graph.repo.pauseAllForBackground() }
                // Keep the engine current (sites change often) – only while the app is in the background, so it
                // never delays a request, only over the allowed network, and never mid-download.
                Graph.scope.launch {
                    val busy = Graph.dao.all().any { it.state == DlState.DOWNLOADING || it.state == DlState.PROCESSING }
                    if (!busy) try { Log.i("VFApp", "engine update: " + Graph.engine.update(force = false)) } catch (e: Exception) { Log.i("VFApp", "engine update skipped: ${e.message}") }
                }
            }
            override fun onStart(owner: LifecycleOwner) {
                Graph.scope.launch { Graph.repo.resumeBackgroundPaused() }
            }
        })
    }
}
