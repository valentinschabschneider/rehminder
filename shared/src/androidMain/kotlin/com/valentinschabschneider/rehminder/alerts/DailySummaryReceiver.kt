package com.valentinschabschneider.rehminder.alerts

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.valentinschabschneider.rehminder.DailySummaryAlarm
import com.valentinschabschneider.rehminder.domain.DailySummary
import com.valentinschabschneider.rehminder.domain.dailySummary
import com.valentinschabschneider.rehminder.domain.nextDailySummary
import com.valentinschabschneider.rehminder.shared.R
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import rehminder.shared.generated.resources.Res
import rehminder.shared.generated.resources.channel_daily_summary
import rehminder.shared.generated.resources.daily_summary_doable
import rehminder.shared.generated.resources.daily_summary_more_at_place
import rehminder.shared.generated.resources.daily_summary_only_places

private const val CHANNEL = "daily_summary"
private const val TAG = "daily_summary"
private const val SHOW = "rehminder.DAILY_SUMMARY"
private const val MAX_LINES = 6

/** Schedules the daily summary. Kept apart from the reminder alerts, which it never changes. */
class AndroidDailySummary(private val context: Context) : DailySummaryAlarm {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    override fun schedule(at: LocalTime?) {
        val intent = pending(context)
        if (at == null) return alarms.cancel(intent)
        val time = nextDailySummary(at, Clock.System.now(), TimeZone.currentSystemDefault())
        alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time.toEpochMilliseconds(), intent)
    }

    /** After a restart, an update or a change of the time zone, Android has forgotten the alarm. */
    fun reschedule() {
        val preferences = context.owner.container.preferences
        schedule(preferences.dailySummaryTime.takeIf { preferences.dailySummaryEnabled })
    }

    suspend fun show() {
        val now = Clock.System.now()
        val summary = context.owner.container.repository.reminders.first().dailySummary(now) ?: return
        val notifications = context.getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(Res.string.channel_daily_summary), NotificationManager.IMPORTANCE_LOW),
        )
        notifications.notify(TAG, 0, notification(summary))
    }

    private suspend fun notification(summary: DailySummary): android.app.Notification {
        val doable = summary.doable.size
        val places = summary.atPlace.size
        val title = when {
            doable > 0 -> getPluralString(Res.plurals.daily_summary_doable, doable, doable)
            else -> getPluralString(Res.plurals.daily_summary_only_places, places, places)
        }
        val titles = (summary.doable.ifEmpty { summary.atPlace }).map { it.displayTitle }
        val morePlaces = if (doable > 0 && places > 0) {
            getPluralString(Res.plurals.daily_summary_more_at_place, places, places)
        } else {
            null
        }
        val style = NotificationCompat.InboxStyle()
        titles.take(MAX_LINES).forEach { style.addLine(it) }
        morePlaces?.let { style.addLine(it) }
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(context.getColor(R.color.fawn))
            .setContentTitle(title)
            .setContentText(titles.joinToString(", "))
            .setStyle(style)
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .setSilent(true)
            .build()
    }

    private fun openApp(): PendingIntent {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    private companion object {
        fun pending(context: Context): PendingIntent {
            val intent = Intent(SHOW, null, context, DailySummaryReceiver::class.java)
            return PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}

/** Shows the daily summary and sets the alarm for the next day. */
class DailySummaryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        val summary = AndroidDailySummary(context.applicationContext)
        CoroutineScope(Dispatchers.Default).launch {
            try {
                if (intent.action == SHOW && context.owner.container.preferences.dailySummaryEnabled) summary.show()
            } finally {
                summary.reschedule()
                result.finish()
            }
        }
    }
}
