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
        // Keep the engine current (sites change often). Only over the allowed network, and never mid-download.
        Graph.scope.launch {
            delay(8_000)
            val busy = Graph.dao.all().any { it.state == DlState.DOWNLOADING || it.state == DlState.PROCESSING }
            if (!busy) try { Log.i("VFApp", "engine update: " + Graph.engine.update(force = false)) } catch (e: Exception) { Log.i("VFApp", "engine update skipped: ${e.message}") }
        }

        // "Background downloading" off → pause when the app leaves the screen, resume when it comes back.
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                Graph.scope.launch { if (!Graph.settings.get().background) Graph.repo.pauseAllForBackground() }
            }
            override fun onStart(owner: LifecycleOwner) {
                Graph.scope.launch { Graph.repo.resumeBackgroundPaused() }
            }
        })
    }
}
