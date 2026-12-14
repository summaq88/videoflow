package com.videoflow.pro.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.videoflow.pro.Graph
import com.videoflow.pro.MainActivity
import com.videoflow.pro.R
import com.videoflow.pro.core.Progress
import com.videoflow.pro.data.DlState
import com.videoflow.pro.data.DownloadItem
import kotlinx.coroutines.launch

object Notifications {
    const val CH_PROGRESS = "progress"
    const val CH_DONE = "done"
    const val CH_FAILED = "failed"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_PROGRESS, context.getString(R.string.ch_progress), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        nm.createNotificationChannel(NotificationChannel(CH_DONE, context.getString(R.string.ch_done), NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CH_FAILED, context.getString(R.string.ch_failed), NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun idFor(id: String) = 1000 + (id.hashCode() and 0x3fffffff)
    fun doneIdFor(id: String) = idFor(id) + 1

    private fun openApp(context: Context, id: String?, tab: String): PendingIntent {
        val i = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_TAB, tab)
            if (id != null) putExtra(MainActivity.EXTRA_ITEM, id)
        }
        return PendingIntent.getActivity(context, (id ?: tab).hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun action(context: Context, act: String, id: String): PendingIntent {
        val i = Intent(context, ActionReceiver::class.java).setAction(act).putExtra(MainActivity.EXTRA_ITEM, id)
        return PendingIntent.getBroadcast(context, (act + id).hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun progress(context: Context, item: DownloadItem): android.app.Notification {
        val pct = (item.progress * 100).toInt().coerceIn(0, 100)
        val text = when (item.state) {
            DlState.QUEUED -> context.getString(R.string.st_queued)
            DlState.WAITING_NETWORK -> context.getString(R.string.st_waiting_network)
            DlState.PROCESSING -> context.getString(R.string.st_processing)
            else -> buildList {
                add("$pct%")
                if (item.speedBps > 0) add(Progress.humanBytes(item.speedBps) + "/s")
                if (item.etaSec >= 0) add(context.getString(R.string.left_fmt, Progress.humanDuration(item.etaSec)))
            }.let { com.videoflow.pro.core.bidiJoin(it) }
        }
        val indeterminate = item.state != DlState.DOWNLOADING || item.progress <= 0f
        return NotificationCompat.Builder(context, CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(item.title)
            .setContentText(text)
            .setSubText(com.videoflow.pro.core.Platform.of(item.platform).label)
            .setProgress(100, pct, indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp(context, item.id, "downloads"))
            .addAction(0, context.getString(R.string.pause), action(context, ActionReceiver.PAUSE, item.id))
            .addAction(0, context.getString(R.string.cancel), action(context, ActionReceiver.CANCEL, item.id))
            .build()
    }

    private fun canPost(context: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun showProgress(context: Context, item: DownloadItem) {
        if (!canPost(context)) return
        try { NotificationManagerCompat.from(context).notify(idFor(item.id), progress(context, item)) } catch (_: SecurityException) { }
    }

    fun done(context: Context, item: DownloadItem) {
        if (!canPost(context)) return
        val n = NotificationCompat.Builder(context, CH_DONE)
            .setSmallIcon(R.drawable.ic_stat_done)
            .setContentTitle(context.getString(R.string.n_done))
            .setContentText(item.title)
            .setAutoCancel(true)
            .setContentIntent(openApp(context, item.id, "completed"))
            .build()
        try { NotificationManagerCompat.from(context).notify(doneIdFor(item.id), n) } catch (_: SecurityException) { }
    }

    fun failed(context: Context, item: DownloadItem, reason: String) {
        if (!canPost(context)) return
        val n = NotificationCompat.Builder(context, CH_FAILED)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(context.getString(R.string.n_failed))
            .setContentText(item.title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(item.title + "\n" + reason))
            .setAutoCancel(true)
            .setContentIntent(openApp(context, item.id, "failed"))
            .addAction(0, context.getString(R.string.retry), action(context, ActionReceiver.RETRY, item.id))
            .build()
        try { NotificationManagerCompat.from(context).notify(doneIdFor(item.id), n) } catch (_: SecurityException) { }
    }

    fun cancel(context: Context, id: String) {
        NotificationManagerCompat.from(context).cancel(idFor(id))
    }
}

/** Pause / Cancel / Retry buttons in notifications. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Graph.init(context)
        val id = intent.getStringExtra(MainActivity.EXTRA_ITEM) ?: return
        val pending = goAsync()
        Graph.scope.launch {
            try {
                when (intent.action) {
                    PAUSE -> Graph.repo.pause(id)
                    CANCEL -> Graph.repo.cancel(id)
                    RETRY -> { NotificationManagerCompat.from(context).cancel(Notifications.doneIdFor(id)); Graph.repo.retry(id) }
                    RESUME -> Graph.repo.resume(id)
                }
            } finally { pending.finish() }
        }
    }

    companion object {
        const val PAUSE = "com.videoflow.pro.PAUSE"
        const val CANCEL = "com.videoflow.pro.CANCEL"
        const val RETRY = "com.videoflow.pro.RETRY"
        const val RESUME = "com.videoflow.pro.RESUME"
    }
}
