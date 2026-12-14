package com.videoflow.pro

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.videoflow.pro.data.NetMode
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/** Puts the app in a known state before the shell-driven end-to-end run (real app process, no instrumentation). */
@RunWith(AndroidJUnit4::class)
class ShellPrep {
    @Test fun prepare() = runBlocking {
        T.baseline()
        T.settings { it.copy(askBeforeDownload = false, speedLimitKb = 300, netMode = NetMode.ANY, background = true, skipDuplicates = false, maxConcurrent = 2) }
        Graph.engine.awaitReady()
        Unit
    }
}
