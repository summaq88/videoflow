package com.arabicuniversal.core.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.arabicuniversal.core.R
import com.arabicuniversal.core.domain.model.SportEvent

/** Schedules "match starting soon" notifications. Inexact alarms: no special permission needed. */
class ReminderScheduler(private val context: Context) {

    fun schedule(event: SportEvent, title: String, minutesBefore: Int = 10): Long? {
        val triggerAt = event.startMillis - minutesBefore * 60_000L
        if (triggerAt <= System.currentTimeMillis()) return null
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return null
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent(event.id, title))
        return triggerAt
    }

    fun cancel(eventId: String) {
        context.getSystemService(AlarmManager::class.java)?.cancel(pendingIntent(eventId, ""))
    }

    private fun pendingIntent(eventId: String, title: String): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java)
            .setAction(ACTION_REMIND)
            .setData(android.net.Uri.parse("aut://reminder/$eventId"))
            .putExtra(EXTRA_TITLE, title)
        return PendingIntent.getBroadcast(
            context, eventId.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val ACTION_REMIND = "com.arabicuniversal.action.REMIND"
        const val EXTRA_TITLE = "title"
        const val CHANNEL_ID = "match_reminders"
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val manager = NotificationManagerCompat.from(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(
                    ReminderScheduler.CHANNEL_ID,
                    context.getString(R.string.reminder_channel_name),
                    NotificationManager.IMPORTANCE_HIGH,
                ),
            )
        }
        if (!manager.areNotificationsEnabled()) return

        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: context.packageManager.getLeanbackLaunchIntentForPackage(context.packageName)
        val contentIntent = launch?.let {
            PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_tv)
            .setContentTitle(context.getString(R.string.reminder_title))
            .setContentText(intent.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty())
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()
        runCatching { manager.notify(intent.data.hashCode(), notification) }
    }
}
