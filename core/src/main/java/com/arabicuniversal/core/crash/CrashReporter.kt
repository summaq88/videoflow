package com.arabicuniversal.core.crash

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Crash-reporting seam. The default implementation keeps the last crash logs on-device
 * (files/crashes/) and logs non-fatals. Plug in Firebase Crashlytics or Sentry by implementing this
 * interface — see README "Crash reporting".
 */
interface CrashReporter {
    fun install(context: Context)
    fun recordNonFatal(tag: String, throwable: Throwable)
}

object LocalCrashReporter : CrashReporter {
    private const val MAX_FILES = 10

    override fun install(context: Context) {
        val dir = File(context.filesDir, "crashes").apply { mkdirs() }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                File(dir, "crash-$stamp.txt").writeText("Thread: ${thread.name}\n${Log.getStackTraceString(error)}")
                dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(MAX_FILES)?.forEach { it.delete() }
            }
            previous?.uncaughtException(thread, error)
        }
    }

    override fun recordNonFatal(tag: String, throwable: Throwable) {
        Log.w(tag, "Non-fatal", throwable)
    }
}
